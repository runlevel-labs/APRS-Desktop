package runlevel.aprs

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import runlevel.aprs.decoder.AprsDecoder
import java.io.IOException
import java.util.UUID

internal data class MonitorStatus(
    val config: AprsConfig,
    val status: ConnectionStatus,
    val settingsWarning: String?,
    val diagnostics: AprsDiagnostics,
    val worldwideMessages: WorldwideMessagesStatus,
    val ownStation: OwnStation?,
    val operatingMode: OperatingMode,
)

internal data class WorldwideMessagesStatus(
    val enabled: Boolean,
    val state: ConnectionState,
    val filterRejected: Boolean = false,
)

internal class ConnectionManager(
    defaults: AprsConfig,
    private val store: SettingsStore,
    private val packets: PacketStore,
    initialWarning: String? = null,
) : AutoCloseable {
    val stations = StationStore()
    private val sondes = SondeStore(CoroutineScope(Dispatchers.Default))
    val messages = MessageStore()
    val sessionId: String = UUID.randomUUID().toString()
    private val mutableOperatingMode = MutableStateFlow(OperatingMode.DISCONNECTED)
    val operatingMode = mutableOperatingMode.asStateFlow()
    private var settingsWarning = initialWarning
    private var config = loadSettings(defaults)
    private var ownStation = store.loadOwnStation()
    private var receiver: AprsReceiver? = null
    private var worldwideReceiver: AprsReceiver? = null
    private var worldwideEnabled = false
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
        val (worldwideStatus, worldwideDiagnostics) = worldwideReceiver?.snapshot()
            ?: (ConnectionStatus(if (worldwideEnabled) ConnectionState.DISCONNECTED else ConnectionState.DISABLED) to null)
        return MonitorStatus(config, status, settingsWarning, diagnostics, WorldwideMessagesStatus(
            worldwideEnabled, worldwideStatus.state, worldwideDiagnostics?.filterState == AprsFilterState.REJECTED,
        ), ownStation, operatingMode.value)

    }

    @Synchronized
    fun sondeData(withMap: Boolean, historyId: Long?) =
        sondeSnapshot(sondes.tracks.value, withMap, historyId)

    @Synchronized
    fun connect(request: String) {
        check(!closed) { "$APP_NAME wird gerade beendet." }
        check(receiver == null) { "Bitte zuerst die laufende Verbindung trennen." }
        val next = parseConnectionSettings(request, config)
        require(next.callsign.isNotEmpty()) { "Bitte das eigene Rufzeichen eingeben." }
        store.save(next, ownStation)
        messages.switchCallsign(next.callsign)
        receiver = startRegionalReceiver(next)
        config = next
        settingsWarning = null
        startWorldwideReceiver()
    }

    @Synchronized
    fun saveOwnStation(value: OwnStation?) {
        check(!closed) { "$APP_NAME wird gerade beendet." }
        store.save(config, value)
        ownStation = value
    }

    private fun startRegionalReceiver(next: AprsConfig) =
        AprsReceiver(next, packets, operatingMode = mutableOperatingMode, onPacket = { packet ->
            val decoded = stations.accept(packet) ?: return@AprsReceiver
            messages.accept(decoded, receivedTick = packet.receivedTick)
            // Only the regional receiver supplies telemetry. Never use merged station records.
            if (decoded.namedReport?.active == false ||
                (decoded.position?.symbol == 'O' && decoded.position?.symbolTable == '/')) {
                sondes.acceptAprs(packet.raw, packet.receivedAt)
            }
        }).also { it.start() }

    fun clearMessages(through: Long) {
        messages.clear(through)
    }

    @Synchronized
    fun setWorldwideMessages(enabled: Boolean) {
        check(!closed) { "$APP_NAME wird gerade beendet." }
        if (worldwideEnabled == enabled) return
        worldwideEnabled = enabled
        if (enabled) startWorldwideReceiver() else stopWorldwideReceiver()
    }

    private fun startWorldwideReceiver() {
        if (!worldwideEnabled || receiver == null) return
        // A separate receive-only stream keeps associated positions out of the regional map and packet buffer.
        val worldwide = AprsConfig(callsign = config.callsign, filter = "t/m", host = config.host, port = config.port)
        worldwideReceiver = AprsReceiver(worldwide, packets = null, requireFilter = true, onPacket = { packet ->
            AprsDecoder.decode(packet.raw, packet.receivedAt)?.let {
                if (it.message?.type?.isReceipt == true) packets.addTechnical(packet)
                messages.accept(it, worldwide = true, receivedTick = packet.receivedTick)
            }
        }).also { it.start() }
    }

    private fun stopWorldwideReceiver() {
        worldwideReceiver?.close()
        worldwideReceiver = null
        messages.clearWorldwideOnly()
    }

    @Synchronized
    fun disconnect() {
        stopWorldwideReceiver()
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
        store.save(regional, ownStation)
        disconnect()
        config = regional
        lastDiagnostics = AprsDiagnostics()
        settingsWarning = null
    }

    @Synchronized
    override fun close() {
        closed = true
        disconnect()
        sondes.close()
    }
}
