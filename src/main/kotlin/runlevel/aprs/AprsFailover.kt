package runlevel.aprs

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException

internal enum class AprsServerRole { PRIMARY, BACKUP, CUSTOM }

internal data class AprsTarget(val host: String, val port: Int, val role: AprsServerRole) {
    val endpoint get() = "$host:$port"
}

/** Per receiver, owned by its single reconnect loop. No probes or background switches. */
internal class AprsFailover(config: AprsConfig) {
    private val automatic = config.host.equals(AprsConfig.DEFAULT_HOST, ignoreCase = true) &&
        config.port == AprsConfig.DEFAULT_PORT
    private val primary = AprsTarget(config.host, config.port,
        if (automatic) AprsServerRole.PRIMARY else AprsServerRole.CUSTOM)
    private val backup = AprsTarget("rotate.aprs2.net", AprsConfig.DEFAULT_PORT, AprsServerRole.BACKUP)
    private var failures = 0
    private val cursors = IntArray(2)
    var target = primary
        private set

    // Resolve every attempt. Rotate within the current answer even when the resolver caches it.
    fun address(resolve: (String, Int) -> List<InetSocketAddress>): InetSocketAddress {
        val addresses = resolve(target.host, target.port)
        if (addresses.isEmpty()) throw UnknownHostException()
        val index = if (target == backup) 1 else 0
        val selected = cursors[index] % addresses.size
        cursors[index] = (selected + 1) % addresses.size
        return addresses[selected]
    }

    fun afterDisconnect(connectedMillis: Long) {
        if (!automatic) return
        if (connectedMillis >= ReconnectBackoff.STABLE_CONNECTION_MILLIS) {
            failures = 0
            target = primary
        } else if (++failures >= 3) {
            failures = 0
            target = if (target == primary) backup else primary
        }
    }

    companion object {
        fun resolve(host: String, port: Int) =
            InetAddress.getAllByName(host).map { InetSocketAddress(it, port) }
    }
}
