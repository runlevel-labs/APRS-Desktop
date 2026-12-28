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
        private val powershell get() = Path.of(System.getenv("SystemRoot"), "System32/WindowsPowerShell/v1.0/powershell.exe")

        // Chromium applies --start-maximized to every popup. Maximize only the
        // main window of our dedicated profile via the Windows accessibility API.
        private fun maximizeMainWindow(browser: Process) {
            val command = $$"""
                Add-Type -AssemblyName UIAutomationClient
                $p = Get-Process -Id $${browser.pid()} -ErrorAction Stop
                for ($i = 0; $i -lt 30 -and !$p.HasExited; $i++) {
                    $p.Refresh()
                    if ($p.MainWindowTitle.StartsWith('$$APP_NAME')) {
                        $element = [System.Windows.Automation.AutomationElement]::FromHandle($p.MainWindowHandle)
                        $pattern = $element.GetCurrentPattern([System.Windows.Automation.WindowPattern]::Pattern)
                        $pattern.SetWindowVisualState('Maximized')
                        break
                    }
                    Start-Sleep -Milliseconds 100
                }
            """.trimIndent()
            try {
                ProcessBuilder(powershell.toString(), "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", command)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
            } catch (_: IOException) {
                // A restricted Windows installation can still maximize the app manually.
            }
        }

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
                        binary.toString(), "--app=$uri",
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
                    if (process.isAlive) maximizeMainWindow(process)
                    return WindowsAppWindow(process)
                }
            }
            return null
        }
    }
}
