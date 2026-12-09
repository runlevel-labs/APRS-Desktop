# Windows-Paketierung für RUNLEVEL LABS Packet Monitor

## Portable-Paket 0.9.1

Das fertige Portable-Paket ist für Windows 10 und 11 auf x64 ausgelegt. Das lokal geprüfte Archiv und seine `.sha256`-Datei liegen unter `build/windows/portable/`.

| Merkmal | Lokal geprüfter Stand |
| --- | --- |
| Archiv | `RUNLEVEL-LABS-Packet-Monitor-0.9.1-Windows-x64-Portable.zip` |
| Größe | 67.883.643 Byte |
| SHA-256 | `d1d568e00757257c3aff689100161dc9f170687f6d1f8eab3c61a289b2db9ee0` |
| Enthaltene Java-Laufzeit | Eclipse Temurin `21.0.13.1+2` für Windows x64 |

Das ZIP vollständig in einen neuen, beschreibbaren Ordner entpacken und **`RUNLEVEL LABS Packet Monitor.exe`** doppelklicken. Microsoft Edge oder Google Chrome öffnet den Monitor in einem App-Fenster unter `http://127.0.0.1:8080/`. Das Paket nutzt die Universal CRT von Windows und die systemweit installierte Microsoft Visual C++ v14-Laufzeit für x64. Die VC++-Laufzeit bei Bedarf direkt bei Microsoft beziehen. [Visual C++ Redistributable bei Microsoft](https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist#visual-c-v14-redistributable)

Das ZIP enthält ein `jpackage`-App-Image für den Start direkt aus dem entpackten Ordner. Der Launcher, `app/`, `runtime/`, die Startanleitung und die Lizenzunterlagen gehören zusammen. [JDK-21-Paketierungsübersicht](https://docs.oracle.com/en/java/javase/21/jpackage/packaging-overview.html)

### Prüfergebnisse

- Der vollständige Clean-Build, 66 JVM-Tests, 11 Packaging-Tests und fünf Browser-Testsuiten waren erfolgreich.
- Unter Windows 10 x64 (21H2, Build 19044) wurde die EXE aus einem frisch entpackten ZIP mit `--no-browser` gestartet. Der Erststart zeigte leere Benutzerdaten. Ein weiterer Start las Einstellungen aus `data/` neben der EXE. Ein befülltes Testprofil der Entwicklungsinstallation blieb unverändert. Im separaten Browsertest wurde die Signatur im Info-Dialog bei 1280 und 390 Pixel Breite geprüft.
- Die Prüfung des finalen ZIPs bestätigte die SHA-256-Prüfsumme, die Trennung von Benutzerdaten und Paketinhalt sowie die Lizenzstruktur. Der Starttest unter Windows 11 steht noch aus.

Die SHA-256-Datei gehört zum jeweiligen Build. Die folgenden Befehle prüfen das vorhandene ZIP vom Projektordner aus.

```powershell
$zip = '.\build\windows\portable\RUNLEVEL-LABS-Packet-Monitor-0.9.1-Windows-x64-Portable.zip'
$expected = ((Get-Content -Raw -LiteralPath "$zip.sha256") -split '\s+')[0]
$actual = (Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash
if ($actual -ne $expected) { throw 'Die SHA-256-Prüfsumme stimmt nicht.' }
```

## Paket aus dem Quellcode bauen

Auf einem Windows-x64-Buildrechner das JDK-ZIP für **Eclipse Temurin 21.0.13.1+2** und das dazugehörige `OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz` herunterladen. Die Dateinamen und SHA-256-Werte stehen in den [Runtime-Hinweisen](../packaging/windows/TEMURIN-RUNTIME.md). Das JDK-ZIP mit `Get-FileHash -Algorithm SHA256` prüfen und entpacken. [Herstellerdateien](https://github.com/adoptium/temurin21-binaries/releases/expanded_assets/jdk-21.0.13.1%2B2)

```powershell
$env:JAVA_HOME = Read-Host 'Vollständiger Pfad zum entpackten JDK-Ordner'
$sourceArchive = Read-Host 'Vollständiger Pfad zum Temurin-Quellarchiv'
.\packaging\windows\build-portable.ps1 -RuntimeSourceArchive $sourceArchive
```

Das Skript prüft JDK-Zielplattform und Quellarchiv und führt die Packaging-Tests sowie den Gradle-Clean-Build einschließlich JUnit aus. `stageWindowsApp` legt JARs und Lizenzunterlagen getrennt ab. Vor dem Paketieren gleicht das Skript die Inhalte der beiden Projekt-JARs mit den vorgesehenen Programm- und Ressourcendateien ab. Es entfernt die Microsoft-Laufzeitkopien aus dem App-Image.

Die Paketierung prüft das ZIP per SHA-256 auf doppelte lose Lizenzdateien und gleicht die Lizenzunterlagen, JARs und `runtime/legal/` mit ihren Eingaben ab. Lizenzkopien innerhalb von JARs und Java-Laufzeit zählen dabei als Teil dieser Komponenten. Nach bestandener Prüfung liegen ZIP, Temurin-Quellarchiv und beide `.sha256`-Dateien unter `build/windows/portable/`. `-Offline` ist bei vorhandenen Gradle-Abhängigkeiten verfügbar. Die fünf Browser-Testsuiten werden separat ausgeführt. [Browser-Tests](karte.md#prüfung)

Der Einstiegspunkt `runlevel.aprs.MainKt` wird von Quellcode und Launcher gemeinsam verwendet. `--no-browser` ist für automatisierte Prüfungen vorgesehen. Das [Programmsymbol](../packaging/windows/runlevel-labs.ico) stammt aus dem [Original-Logo](../src/main/resources/web/branding/runlevel-labs-logo.png).

## Speicherorte und Datenverbindungen

- Die portable Anwendung legt ihren Einstellungsordner `data/` bei Bedarf neben der EXE an. `data/settings.json` speichert die Empfangseinstellungen, `data/map-provider.json` kann einen alternativen Kachelanbieter festlegen. Darstellung, Favoriten, Kartenausschnitt und Kartencache liegen im separaten Browserprofil unter `data/Browser/`.
- Der Entwicklungsstart aus dem Quellcode nutzt `%LOCALAPPDATA%\Runlevel\APRS Desktop` mit eigenem Browserprofil. Für einen neutralen Erststart das Portable-ZIP in einen leeren Ordner entpacken. Das Browserprofil und die Einstellungsdatei entstehen erst bei der Nutzung. Eine laufende Entwicklungsinstanz vor dem Portable-Start beenden, da beide Port 8080 verwenden.
- Rufzeichen, APRS-Pakete, Stationsdaten und Meldungsliste sind flüchtig. Der Webserver bindet ausschließlich an Loopback. Die APRS-IS-Verbindung entsteht nach **Verbinden** und verwendet `pass -1`. Der Browser ruft sichtbare Kartenkacheln beim gewählten Anbieter ab. Die lokale GeoNames-Suche benötigt keine Netzverbindung.

## Runtime und Freigabe

`LICENSE`, `NOTICE`, `THIRD_PARTY_LICENSES` und `THIRD-PARTY.md` liegen im Wurzelverzeichnis. Ergänzende Drittanbieterhinweise stehen in `licenses/`, die Originalhinweise der Java-Laufzeit in `runtime/legal/`. Für eine öffentliche Bereitstellung führt die Runtime-Dokumentation die passenden Temurin-Quellen und Buildunterlagen auf. Der Lizenzbericht dokumentiert den Abgleich mit dem fertigen ZIP, die Schriftenprüfung und offene Freigabepunkte. [Runtime-Hinweise](../packaging/windows/TEMURIN-RUNTIME.md) · [Lizenzinventar](../THIRD_PARTY_LICENSES) · [Freigabeliste](lizenzbericht-0.9.1.md#freigabeliste)
