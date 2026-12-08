# Windows-Paketierung für RUNLEVEL LABS Packet Monitor

## Prüfstand 0.9.1

Die Entwicklungsversion 0.9.1 ist verfügbar. Der Build und die Abnahme des portablen Windows-Pakets stehen aus. Zielplattform für das Paket ist Windows 10 oder 11 auf x64. Vorgesehen sind ein App-Launcher, eine private Java-Runtime, eine Startanleitung und die Lizenzunterlagen. [Produktdokumentation](RUNLEVEL-LABS-Packet-Monitor-0.9.1.pdf) · [Freigabeliste](lizenzbericht-0.9.1.md#freigabeliste)

Die technische Struktur des jpackage-App-Images einschließlich Anwendungs-JARs und Launcher-Konfiguration bleibt erhalten. Der Build erstellt den Typ `app-image`. Autostart, Dienste und Einträge für eine Installation sind kein Teil des Pakets. [JDK-21-Paketierungsübersicht](https://docs.oracle.com/en/java/javase/21/jpackage/packaging-overview.html)

## Paket aus dem Quellcode bauen

Für 0.9.1 ist der Launchername **RUNLEVEL LABS Packet Monitor.exe** vorgesehen. Das ZIP trägt im Namen die Versionsnummer und die Zielplattform. Der frühere Projektname im Pfad der Empfangseinstellungen dokumentiert den bestehenden Speicherort.

Der vorbereitete Stand 0.9.1 nutzt die Universal CRT des Betriebssystems und setzt die Visual C++ v14-Laufzeit für x64 voraus. Das Skript entfernt die App-local-Microsoft-Dateien aus dem späteren App-Image. Nutzer beziehen die Laufzeit bei Bedarf direkt bei Microsoft. Die Überprüfung eines neu erzeugten Images auf sauberen Windows-10- und Windows-11-Systemen steht bis zur Build-Freigabe an. [Offizieller VC++-Download](https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist) · [Lizenzbericht zu 0.9.1](lizenzbericht-0.9.1.md#windows-launcher-und-java-runtime)

Auf einem Windows-x64-Buildrechner das JDK-ZIP für **Eclipse Temurin 21.0.13.1+2** und das dazugehörige `OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz` herunterladen. Die Dateinamen und SHA-256-Werte stehen in den [Runtime-Hinweisen](../packaging/windows/TEMURIN-RUNTIME.md). Das JDK-ZIP mit `Get-FileHash -Algorithm SHA256` prüfen und entpacken. [Herstellerdateien](https://github.com/adoptium/temurin21-binaries/releases/expanded_assets/jdk-21.0.13.1%2B2)

```powershell
$env:JAVA_HOME = Read-Host 'Vollständiger Pfad zum entpackten JDK-Ordner'
$sourceArchive = Read-Host 'Vollständiger Pfad zum Temurin-Quellarchiv'
.\packaging\windows\build-portable.ps1 -RuntimeSourceArchive $sourceArchive
```

Das Skript prüft JDK-Zielplattform und Quellarchiv und führt den Gradle-Clean-Build einschließlich JUnit aus. `stageWindowsApp` legt die JARs für jpackage und die Lizenzunterlagen getrennt ab. Das App-Image enthält die Startanleitung, `LICENSE`, `NOTICE`, `THIRD_PARTY_LICENSES` und `THIRD-PARTY.md` im Wurzelverzeichnis. Zusätzliche Lizenzunterlagen liegen in `licenses/`.

Die Paketierung prüft das erzeugte ZIP per SHA-256 auf doppelte lose Lizenzdateien und gleicht die Lizenzunterlagen, die JARs und `runtime/legal/` mit ihren Eingaben ab. Kopien innerhalb der JARs und der Java-Runtime sind von der Duplikatprüfung ausgenommen. Erst nach bestandener Prüfung werden das Portable-ZIP und seine `.sha256`-Datei ausgegeben. Auch das Runtime-Quellarchiv erhält eine Prüfsummendatei. `-Offline` ist bei bereits vorliegenden Gradle-Abhängigkeiten verfügbar.

Der Einstiegspunkt `runlevel.aprs.MainKt` wird von Quellcode und Launcher gemeinsam verwendet. `--no-browser` ist für automatisierte Prüfungen vorgesehen. Das [Programmsymbol](../packaging/windows/runlevel-labs.ico) stammt aus dem [Original-Logo](../src/main/resources/web/branding/runlevel-labs-logo.png).

## Speicherorte und Datenverbindungen

- Die portable Anwendung verwendet `data/` neben der EXE für Empfangseinstellungen, einen optionalen Kartenanbieter und das Browserprofil. Startskripte aus dem Quellcode verwenden weiterhin `%LOCALAPPDATA%\Runlevel\APRS Desktop`.
- Darstellung, Favoriten, Kartenausschnitt und Kartenkacheln liegen im jeweiligen Browserprofil. Das Portable-ZIP enthält keine Benutzerdaten. Vor der Paketierung prüft das Skript die Dateien in den beiden Projekt-JARs gegen die vorgesehenen Programm- und Ressourcendateien.
- Rufzeichen, APRS-Pakete, Stationsdaten und Meldungsliste sind flüchtig. Der Webserver bindet ausschließlich an Loopback. Die APRS-IS-Verbindung entsteht nach **Verbinden** und verwendet `pass -1`. Der Browser ruft sichtbare Kartenkacheln beim gewählten Anbieter ab. Die lokale GeoNames-Suche benötigt keine Netzverbindung.

## Runtime und Freigabe

Die Runtime trägt eigene Lizenztexte in `runtime/legal/`. Die versionsgenauen Temurin-Quellen, Buildskripte und die Hersteller-SBOM für 0.9.1 liegen lokal vorbereitet außerhalb von Gradles `build/`. Die passenden Quellen und Buildunterlagen gehören zum späteren öffentlichen Bezugsort des Binärpakets. App-local-Microsoft-Dateien aus der 0.9.0-Referenz sind keine Freigabegrundlage. [Runtime-Hinweise](../packaging/windows/TEMURIN-RUNTIME.md) · [Lizenzinventar](../THIRD_PARTY_LICENSES)
