package runlevel.aprs

import kotlinx.coroutines.flow.MutableStateFlow
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.FilterInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.time.Instant
import java.util.concurrent.TimeUnit

internal enum class OperatingMode { DISCONNECTED, SIGNING_IN, RX_ONLY, REJECTED }

internal enum class ConnectionState { DISABLED, DISCONNECTED, CONNECTING, CONNECTED, RETRYING, STOPPED }

internal data class ConnectionStatus(val state: ConnectionState, val detail: String? = null)

internal class AprsReceiver(
    private val config: AprsConfig,
    private val packets: PacketStore?,
    private val retryDelayMillis: Long = 5_000,
    private val loginTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 90_000,
    private val requireFilter: Boolean = false,
    private val operatingMode: MutableStateFlow<OperatingMode>? = null,
    private val resolve: (String, Int) -> List<InetSocketAddress> = AprsFailover.Companion::resolve,
    private val nanoTime: () -> Long = System::nanoTime,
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
        operatingMode?.value = OperatingMode.SIGNING_IN
        worker = Thread.ofPlatform().daemon().name("aprs-is-receiver").start { receiveLoop(login) }
    }

    override fun close() {
        synchronized(lifecycle) {
            if (closed) return
            closed = true
            operatingMode?.value = OperatingMode.DISCONNECTED
            status = ConnectionStatus(ConnectionState.STOPPED)
            diagnostics = diagnostics.copy(tcpConnected = false, target = null)
            activeSocket?.let { runCatching { it.close() } }
            worker?.interrupt()
        }
    }

    private fun receiveLoop(login: String) {
        val backoff = ReconnectBackoff(initialMillis = retryDelayMillis)
        val routes = AprsFailover(config)
        var reconnecting = false
        while (!closed) {
            val target = routes.target
            var connectedAt: Long? = null
            synchronized(lifecycle) {
                if (closed) return
                status = ConnectionStatus(ConnectionState.CONNECTING)
                operatingMode?.value = OperatingMode.SIGNING_IN
                diagnostics = AprsDiagnostics(
                    target = target,
                    lastError = diagnostics.lastError,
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
                        receive(socket, routes.address(resolve), login) { connectedAt = nanoTime() }
                    } finally {
                        synchronized(lifecycle) {
                            activeSocket = null
                        }
                    }
                }
            } catch (failure: IOException) {
                val connectedMillis = connectedAt?.let { TimeUnit.NANOSECONDS.toMillis(nanoTime() - it) } ?: 0L
                routes.afterDisconnect(connectedMillis)
                val detail = when (failure) {
                    is SocketTimeoutException -> "Der APRS-IS-Server antwortet momentan nicht."
                    is java.net.UnknownHostException, is java.net.ConnectException ->
                        "Der APRS-IS-Server ist momentan nicht erreichbar. Bitte die Internetverbindung prüfen."
                    is AprsProtocolException -> failure.message
                    else -> "Die Verbindung zum APRS-IS-Server wurde unterbrochen."
                }
                synchronized(lifecycle) {
                    if (closed) return
                    val rejected = failure is AprsProtocolException
                    val cause = when {
                        failure is java.net.UnknownHostException -> AprsFailure.DNS
                        !diagnostics.tcpConnected -> AprsFailure.CONNECT
                        rejected -> AprsFailure.LOGIN
                        failure !is SocketTimeoutException -> AprsFailure.INTERRUPTED
                        connectedAt == null -> AprsFailure.LOGIN_TIMEOUT
                        else -> AprsFailure.READ_TIMEOUT
                    }
                    operatingMode?.value = if (rejected) OperatingMode.REJECTED else OperatingMode.DISCONNECTED
                    diagnostics = diagnostics.copy(
                        target = routes.target,
                        lastError = AprsConnectionError(target.endpoint, cause),
                        tcpConnected = false,
                        loginState = if (rejected) AprsLoginState.REJECTED else AprsLoginState.NOT_SENT,
                    )
                    status = ConnectionStatus(ConnectionState.RETRYING, detail)
                }
                reconnecting = true
                try {
                    if (!closed) Thread.sleep(backoff.nextDelay(connectedMillis))
                } catch (_: InterruptedException) {
                    return
                }
            }
        }
    }

    private fun receive(socket: Socket, address: InetSocketAddress, login: String, onConnected: () -> Unit) {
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
        if (closed) return
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(loginTimeoutMillis.toLong())
        // The only write per connection is the fixed receive-only login, including any filter.
        socket.getOutputStream().write((login + "\r\n").toByteArray(Charsets.US_ASCII))
        synchronized(lifecycle) {
            if (closed) return
            diagnostics = diagnostics.copy(
                loginState = AprsLoginState.SENT,
                loginLine = login + "\r\n",
                requestedFilter = config.filter.ifEmpty { null },
                filterState = if (config.filter.isEmpty()) AprsFilterState.DEFAULT else AprsFilterState.REQUESTED,
            )
        }

        readLoginResponse(socket, input, deadline)
        synchronized(lifecycle) {
            if (closed) return
            socket.soTimeout = readTimeoutMillis
            onConnected()
            status = ConnectionStatus(ConnectionState.CONNECTED)
            operatingMode?.value = OperatingMode.RX_ONLY
        }
        while (!closed) {
            val line = input.read() ?: throw EOFException("APRS-IS hat die Verbindung beendet.")
            if (line.startsWith('#')) {
                if (LOGIN_PREFIX.containsMatchIn(line)) throw AprsProtocolException()
                record { withServerResponse(line) }
            } else if (line.isNotBlank()) synchronized(lifecycle) {
                if (closed) return
                diagnostics = diagnostics.copy(
                    receivedPackets = diagnostics.receivedPackets + 1,
                    currentConnectionPackets = diagnostics.currentConnectionPackets + 1,
                )
                if (!requireFilter || diagnostics.filterState != AprsFilterState.REJECTED) {
                    onPacket(packets?.add(line) ?: ReceivedPacket(Instant.now(), line))
                }
            }
        }
    }

    private fun readLoginResponse(socket: Socket, input: AprsLines, deadline: Long) {
        while (true) {
            val line = readHandshakeLine(socket, input, deadline)

            if (line.startsWith('#')) record { withServerResponse(line) }
            if (!LOGIN_PREFIX.containsMatchIn(line)) continue
            val response = LOGIN_RESPONSE.matchEntire(line)
            val sameCallsign = response?.groupValues?.get(1)?.removeSuffix("-0").equals(config.callsign, ignoreCase = true)
            val receiveOnly = response?.groupValues?.get(2).equals("unverified", ignoreCase = true)
            if (!sameCallsign || !receiveOnly) throw AprsProtocolException()
            record {
                copy(loginState = AprsLoginState.RECEIVE_ONLY, loginResponse = line,
                    serverName = response?.groupValues?.get(3))
            }
            return
        }
    }

    private fun readHandshakeLine(socket: Socket, input: AprsLines, deadline: Long): String {
        return input.read {
            val remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
            if (remaining <= 0) throw SocketTimeoutException()
            if (socket.soTimeout != remaining.toInt()) socket.soTimeout = remaining.toInt()
        } ?: throw EOFException("APRS-IS hat die Verbindung beim Login beendet.")
    }

    private fun record(update: AprsDiagnostics.() -> AprsDiagnostics) = synchronized(lifecycle) {
        if (!closed) diagnostics = diagnostics.update()
    }

    companion object {
        private val LOGIN_PREFIX = Regex("""^#[ \t]*logresp\b""", RegexOption.IGNORE_CASE)
        private val LOGIN_RESPONSE = Regex(
            """^#[ \t]*logresp[ \t]+([A-Z0-9-]{1,9})[ \t]+(verified|unverified)[ \t]*,[ \t]*server[ \t]+([A-Z0-9-]{1,16})(?:[ \t]+UDP)?(?:[ \t]*,[ \t]*adjunct(?:[ \t]+"filter [ -!#-~]*")?(?:[ \t]+filter [ -~]+ active\.?)?)?[ \t]*$""",
            RegexOption.IGNORE_CASE,
        )
    }
}

private class AprsProtocolException : IOException("Der APRS-IS-Server hat die Anmeldung nicht eindeutig bestätigt.")

private class AprsLines(private val input: BufferedInputStream) {
    private val buffer = ByteArray(511)

    fun read(beforeByte: (() -> Unit)? = null): String? {
        var size = 0
        while (true) {
            beforeByte?.invoke()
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
