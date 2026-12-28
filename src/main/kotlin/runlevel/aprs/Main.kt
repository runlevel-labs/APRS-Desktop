package runlevel.aprs

import io.ktor.server.application.ApplicationStopping
import io.ktor.server.application.ServerReady
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.net.BindException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.JOptionPane
import kotlin.concurrent.thread
import kotlin.system.exitProcess

private const val MONITOR_HOST = "127.0.0.1"
private const val MONITOR_PORT = 8080
private val monitorUri = URI("http://$MONITOR_HOST:$MONITOR_PORT/")
internal const val APP_ID_HEADER = "X-APRS-Desktop"
internal const val APP_ID = "Runlevel-APRS-Desktop-Public"
internal const val APP_NAME = "RUNLEVEL LABS Packet Monitor"
internal val monitorAppId = SettingsStore.portableDirectory?.let { directory ->
    val installationId = UUID.nameUUIDFromBytes(directory.toString().lowercase(Locale.ROOT).toByteArray())
    "$APP_ID-$installationId"
} ?: APP_ID

fun main(args: Array<String>) {
    val showBrowser = "--no-browser" !in args
    val useAppWindow = showBrowser && System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
    var window: WindowsAppWindow? = null
    var browserStartupFailed = false
    val legacy = runCatching {
        if (SettingsStore.portableDirectory == null) AprsConfig.fromEnvironment() else AprsConfig()
    }
    val packets = PacketStore()
    val map = MapConfiguration.load(SettingsStore.userDirectory().resolve("map-provider.json"))
    ConnectionManager(
        legacy.getOrElse { AprsConfig() },
        SettingsStore.forCurrentUser(),
        packets,
        initialWarning = legacy.exceptionOrNull()?.let { "Die bisherigen Vorgaben sind ungültig. Bitte den Empfang einstellen." },
    ).use { connection ->
        try {
            createMonitorServer(connection, packets, map = map, onReady = { quit ->
                if (useAppWindow) {
                    window = WindowsAppWindow.open(monitorUri)
                    val opened = window
                    if (opened == null) {
                        browserStartupFailed = true
                        showAppWindowError()
                        quit()
                    } else {
                        opened.onClose(quit)
                    }
                } else if (showBrowser) {
                    openBrowser(monitorUri)
                }
            }).start(wait = true)
        } catch (_: BindException) {
            if (isAprsDesktopRunning()) {
                if (useAppWindow) {
                    if (WindowsAppWindow.open(monitorUri, allowHandoff = true) == null) {
                        showAppWindowError()
                        exitProcess(1)
                    }
                } else if (showBrowser) {
                    openBrowser(monitorUri)
                }
                return
            }
            showStartupError("Port $MONITOR_PORT ist bereits belegt. Bitte die andere Anwendung beenden und $APP_NAME erneut starten.", showBrowser)
            exitProcess(1)
        } finally {
            window?.close()
        }
    }
    if (browserStartupFailed) exitProcess(1)
}

internal fun createMonitorServer(
    connection: ConnectionManager,
    packets: PacketStore,
    port: Int = MONITOR_PORT,
    onReady: (quit: () -> Unit) -> Unit = {},
    map: MapConfiguration = MapConfiguration(),
) : EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration> {
    val quitting = AtomicBoolean()
    lateinit var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>
    val quit: () -> Unit = {
        if (quitting.compareAndSet(false, true)) {
            thread(name = "aprs-desktop-quit") {
                try {
                    connection.close()
                } finally {
                    server.stop(1000, 3000)
                }
            }
        }
    }
    server = embeddedServer(CIO, host = MONITOR_HOST, port = port) {
        monitorRoutes(connection, packets, map, quit)
    }
    server.monitor.subscribe(ServerReady) { onReady(quit) }
    server.monitor.subscribe(ApplicationStopping) { connection.close() }
    return server
}

private fun showAppWindowError() = showStartupError(
    "Das APRS-Fenster konnte nicht geöffnet werden. Bitte prüfen, ob Microsoft Edge oder Google Chrome verfügbar ist.", true,
)

private fun openBrowser(uri: URI) {
    val opened = runCatching {
        if (!Desktop.isDesktopSupported()) return@runCatching false
        val desktop = Desktop.getDesktop()
        if (!desktop.isSupported(Desktop.Action.BROWSE)) return@runCatching false
        desktop.browse(uri)
        true
    }.getOrDefault(false)
    if (!opened) showStartupError("Der Browser konnte nicht automatisch geöffnet werden. Bitte $uri im Browser öffnen.", true)
}

private fun isAprsDesktopRunning(): Boolean {
    val connection = monitorUri.toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
    return try {
        connection.connectTimeout = 1000
        connection.readTimeout = 1000
        connection.instanceFollowRedirects = false
        connection.responseCode == HttpURLConnection.HTTP_OK && connection.getHeaderField(APP_ID_HEADER) == monitorAppId
    } catch (_: java.io.IOException) {
        false
    } finally {
        connection.disconnect()
    }
}

private fun showStartupError(message: String, showDialog: Boolean) {
    System.err.println(message)
    if (showDialog && !GraphicsEnvironment.isHeadless()) {
        JOptionPane.showMessageDialog(null, message, APP_NAME, JOptionPane.ERROR_MESSAGE)
    }
}
