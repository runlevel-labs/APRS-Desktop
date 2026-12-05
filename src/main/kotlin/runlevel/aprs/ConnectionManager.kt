package runlevel.aprs

import java.io.IOException
import java.util.UUID

internal data class MonitorStatus(
    val config: AprsConfig,
    val status: ConnectionStatus,
    val settingsWarning: String?,
    val diagnostics: AprsDiagnostics,
)

internal class ConnectionManager(
    defaults: AprsConfig,
    private val store: SettingsStore,
    private val packets: PacketStore,
    initialWarning: String? = null,
) : AutoCloseable {
    val stations = StationStore()
    val messages = MessageStore()
    val sessionId: String = UUID.randomUUID().toString()
    private var settingsWarning = initialWarning
    private var config = loadSettings(defaults)
    private var receiver: AprsReceiver? = null
    private var lastDiagnostics = AprsDiagnostics()
    private var closed = false

    private fun loadSettings(defaults: AprsConfig): AprsConfig {
        val startup = AprsConfig(
            watch = defaults.watch, filter = defaults.customFilter, host = defaults.host, port = defaults.port, area = defaults.area,
        )
        return try {
            store.load(startup)?.also { settingsWarning = null } ?: startup
        } catch (_: IOException) {
            settingsWarning = "Die gespeicherten Einstellungen konnten nicht gelesen oder bereinigt werden."
            startup
        } catch (_: IllegalArgumentException) {
            settingsWarning = "Die gespeicherten Einstellungen sind ungültig. Bitte den Empfang erneut einstellen."
            startup
        }
    }

    @Synchronized
    fun snapshot(): MonitorStatus {
        val (status, diagnostics) = receiver?.snapshot() ?: (ConnectionStatus(ConnectionState.DISCONNECTED) to lastDiagnostics)
        return MonitorStatus(config, status, settingsWarning, diagnostics)
    }

    @Synchronized
    fun connect(request: String) {
        check(!closed) { "$APP_NAME wird gerade beendet." }
        check(receiver == null) { "Bitte zuerst die laufende Verbindung trennen." }
        val next = parseConnectionSettings(request, config)
        require(next.callsign.isNotEmpty()) { "Bitte das eigene Rufzeichen eingeben." }
        store.save(next)
        messages.switchCallsign(next.callsign)
        receiver = AprsReceiver(next, packets, onPacket = { packet ->
            stations.accept(packet)?.let(messages::accept)
        }).also { it.start() }
        config = next
        settingsWarning = null
    }

    @Synchronized
    fun disconnect() {
        receiver?.let {
            it.close()
            lastDiagnostics = it.snapshot().second
        }
        receiver = null
    }

    @Synchronized
    fun resetFilters() {
        check(!closed) { "$APP_NAME wird gerade beendet." }
        if (config.watch.isEmpty() && config.customFilter.isEmpty()) return
        val regional = AprsConfig(callsign = config.callsign, host = config.host, port = config.port, area = config.area)
        store.save(regional)
        disconnect()
        config = regional
        lastDiagnostics = AprsDiagnostics()
        settingsWarning = null
    }

    @Synchronized
    override fun close() {
        closed = true
        disconnect()
    }
}
