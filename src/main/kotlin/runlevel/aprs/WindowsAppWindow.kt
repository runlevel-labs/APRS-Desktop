package runlevel.aprs

import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

internal class WindowsAppWindow private constructor(private val browser: Process) {
    fun onClose(action: () -> Unit) {
        browser.onExit().thenRun(action)
    }

    fun close() {
        if (!browser.isAlive) return

        // Let Chromium save the isolated profile before falling back to process termination.
        val powershell = Path.of(System.getenv("SystemRoot"), "System32/WindowsPowerShell/v1.0/powershell.exe")
        try {
            val closeWindow = ProcessBuilder(
                powershell.toString(), "-NoProfile", "-NonInteractive", "-Command",
                "[void](Get-Process -Id ${browser.pid()} -ErrorAction SilentlyContinue).CloseMainWindow()",
            ).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            if (!closeWindow.waitFor(3, TimeUnit.SECONDS)) closeWindow.destroyForcibly()
        } catch (_: IOException) {
            // The owned browser process can still be stopped if PowerShell is unavailable.
        } finally {
            if (!browser.waitFor(3, TimeUnit.SECONDS)) {
                browser.destroy()
                browser.waitFor(2, TimeUnit.SECONDS)
            }
        }
    }

    companion object {
        fun open(uri: URI, allowHandoff: Boolean = false): WindowsAppWindow? {
            val definitions = listOf(
                Triple("Edge", "Microsoft/Edge/Application", "msedge.exe"),
                Triple("Chrome", "Google/Chrome/Application", "chrome.exe"),
            )
            val installRoots = listOf("ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA")
                .mapNotNull { System.getenv(it)?.takeIf(String::isNotBlank)?.let(Path::of) }
            val profileRoot = SettingsStore.userDirectory().resolve("Browser")
            for ((name, subdirectory, executable) in definitions) {
                val binary = installRoots.asSequence()
                    .map { it.resolve(subdirectory).resolve(executable) }
                    .firstOrNull(Files::isRegularFile) ?: continue
                val process = try {
                    ProcessBuilder(
                        binary.toString(), "--app=$uri", "--start-maximized",
                        "--user-agent=RunlevelAPRSDesktop/$APP_CLIENT_VERSION (+https://www.runlevel-labs.com/)",
                        "--user-data-dir=${profileRoot.resolve(name)}", "--disable-background-mode",
                        "--no-first-run", "--no-default-browser-check",
                    ).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                } catch (_: IOException) {
                    continue
                }
                if (!process.waitFor(1, TimeUnit.SECONDS) || (allowHandoff && process.exitValue() == 0)) {
                    return WindowsAppWindow(process)
                }
            }
            return null
        }
    }
}
