package runlevel.aprs

import java.io.BufferedInputStream
import java.io.EOFException
import java.io.FilterInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

internal enum class ConnectionState { DISABLED, DISCONNECTED, CONNECTING, CONNECTED, RETRYING, STOPPED }

internal data class ConnectionStatus(val state: ConnectionState, val detail: String? = null)

internal class AprsReceiver(
    private val config: AprsConfig,
    private val packets: PacketStore,
    private val retryDelayMillis: Long = 5_000,
    private val loginTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 90_000,
    private val onPacket: (ReceivedPacket) -> Unit = {},
) : AutoCloseable {
    private val lifecycle = Any()
    private var worker: Thread? = null
    private var activeSocket: Socket? = null
    private var diagnostics = AprsDiagnostics()

    @Volatile
    private var closed = false

    @Volatile
    var status = ConnectionStatus(
        if (config.loginLine == null) ConnectionState.DISABLED else ConnectionState.CONNECTING,
    )
        private set

    fun snapshot() = synchronized(lifecycle) { status to diagnostics }

    fun start() = synchronized(lifecycle) {
        check(!closed && worker == null) { "Der APRS-Empfänger kann nur einmal gestartet werden." }
        val login = config.loginLine ?: return@synchronized
        worker = Thread.ofPlatform().daemon().name("aprs-is-receiver").start { receiveLoop(login) }
    }

    override fun close() {
        synchronized(lifecycle) {
            if (closed) return
            closed = true
            status = ConnectionStatus(ConnectionState.STOPPED)
            diagnostics = diagnostics.copy(tcpConnected = false)
            activeSocket?.let { runCatching { it.close() } }
            worker?.interrupt()
        }
    }

    private fun receiveLoop(login: String) {
        val backoff = ReconnectBackoff(initialMillis = retryDelayMillis)
        var reconnecting = false
        while (!closed) {
            var connectedAt: Long? = null
            synchronized(lifecycle) {
                if (closed) return
                status = ConnectionStatus(ConnectionState.CONNECTING)
                diagnostics = AprsDiagnostics(
                    receivedBytes = diagnostics.receivedBytes,
                    receivedPackets = diagnostics.receivedPackets,
                    lastServerResponse = diagnostics.lastServerResponse,
                    reconnectAttempts = diagnostics.reconnectAttempts + if (reconnecting) 1 else 0,
                )
            }
            try {
                Socket().use { socket ->
                    synchronized(lifecycle) {
                        if (closed) return
                        activeSocket = socket
                    }
                    try {
                        receive(socket, login) { connectedAt = System.nanoTime() }
                    } finally {
                        synchronized(lifecycle) { activeSocket = null }
                    }
                }
            } catch (failure: IOException) {
                val detail = when (failure) {
                    is SocketTimeoutException -> "Der APRS-IS-Server antwortet momentan nicht."
                    is java.net.UnknownHostException, is java.net.ConnectException ->
                        "Der APRS-IS-Server ist momentan nicht erreichbar. Bitte die Internetverbindung prüfen."
                    is AprsProtocolException -> failure.message
                    else -> "Die Verbindung zum APRS-IS-Server wurde unterbrochen."
                }
                synchronized(lifecycle) {
                    if (closed) return
                    diagnostics = diagnostics.copy(tcpConnected = false)
                    status = ConnectionStatus(ConnectionState.RETRYING, detail)
                }
            }
            reconnecting = true
            try {
                val connectedMillis = connectedAt?.let { TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - it) } ?: 0L
                if (!closed) Thread.sleep(backoff.nextDelay(connectedMillis))
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    private fun receive(socket: Socket, login: String, onConnected: () -> Unit) {
        val address = InetSocketAddress(config.host, config.port)
        if (closed) return
        socket.connect(address, 10_000)
        val peer = socket.inetAddress.hostAddress.let { if (':' in it) "[$it]" else it }
        record { copy(tcpConnected = true, remoteEndpoint = "$peer:${socket.port}") }
        val stream = object : FilterInputStream(socket.getInputStream()) {
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
                super.read(bytes, offset, length).also { size ->
                    if (size > 0) record { copy(receivedBytes = receivedBytes + size) }
                }
        }
        val input = AprsLines(BufferedInputStream(stream))

        // This is the only outbound APRS-IS write. The login always uses pass -1.
        val wireLogin = "$login\r\n"
        socket.getOutputStream().apply {
            write(wireLogin.toByteArray(Charsets.US_ASCII))
            flush()
        }
        record {
            copy(
                loginState = AprsLoginState.SENT,
                loginLine = wireLogin,
                requestedFilter = config.filter.ifEmpty { null },
                filterState = if (config.filter.isEmpty()) AprsFilterState.DEFAULT else AprsFilterState.REQUESTED,
            )
        }

        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(loginTimeoutMillis.toLong())
        while (true) {
            val remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
            if (remaining <= 0) throw SocketTimeoutException()
            socket.soTimeout = remaining.toInt()
            val line = input.read() ?: throw EOFException("APRS-IS hat die Verbindung beim Login beendet.")
            if (line.startsWith('#')) record { withServerResponse(line) }
            val response = LOGIN_RESPONSE.find(line) ?: continue
            val accepted = response.groupValues[1].equals(config.callsign, ignoreCase = true) &&
                response.groupValues[2].equals("unverified", ignoreCase = true)
            record {
                copy(
                    loginState = if (accepted) AprsLoginState.RECEIVE_ONLY else AprsLoginState.REJECTED,
                    loginResponse = line,
                    serverName = LOGIN_SERVER.find(line)?.groupValues?.get(1),
                )
            }
            if (!accepted) {
                throw AprsProtocolException("Der APRS-IS-Server hat die Anmeldung nicht bestätigt. Bitte das Rufzeichen prüfen.")
            }
            break
        }

        socket.soTimeout = readTimeoutMillis
        onConnected()
        synchronized(lifecycle) {
            if (closed) return
            status = ConnectionStatus(ConnectionState.CONNECTED)
        }
        while (!closed) {
            val line = input.read() ?: throw EOFException("APRS-IS hat die Verbindung beendet.")
            if (line.startsWith('#')) {
                record { withServerResponse(line) }
            } else if (line.isNotBlank()) synchronized(lifecycle) {
                if (closed) return
                diagnostics = diagnostics.copy(
                    receivedPackets = diagnostics.receivedPackets + 1,
                    currentConnectionPackets = diagnostics.currentConnectionPackets + 1,
                )
                onPacket(packets.add(line))
            }
        }
    }

    private fun record(update: AprsDiagnostics.() -> AprsDiagnostics) = synchronized(lifecycle) {
        if (!closed) diagnostics = diagnostics.update()
    }

    companion object {
        private val LOGIN_RESPONSE = Regex("""^#\s*logresp\s+(\S+)\s+([a-z]+)\b""", RegexOption.IGNORE_CASE)
        private val LOGIN_SERVER = Regex(""",\s*server\s+([^,\s]+)""", RegexOption.IGNORE_CASE)
    }
}

private class AprsProtocolException(message: String) : IOException(message)

private class AprsLines(private val input: BufferedInputStream) {
    private val buffer = ByteArray(511)

    fun read(): String? {
        var size = 0
        while (true) {
            when (val octet = input.read()) {
                -1 -> return null
                '\n'.code -> {
                    val length = if (size > 0 && buffer[size - 1] == '\r'.code.toByte()) size - 1 else size
                    return String(buffer, 0, length, Charsets.ISO_8859_1)
                }
                else -> {
                    if (size == buffer.size) throw IOException("APRS-IS-Zeile überschreitet 512 Bytes.")
                    buffer[size++] = octet.toByte()
                }
            }
        }
    }
}
