# RUNLEVEL LABS Packet Monitor · Public 1.0.0

**Windows x64 · APRS-IS RX · Deutsch / English**

Radiosondenempfang ausschließlich über APRS-IS. / Radiosonde reception is provided exclusively via APRS-IS.

[Deutsch](RELEASE-NOTES-DE.md) · [English](RELEASE-NOTES-EN.md) · [SBOM](docs/sbom.cdx.json) · [Apache-2.0](LICENSE) · [NOTICE](NOTICE) · [Third-party notices](THIRD_PARTY_LICENSES)

## Aus dem Quellcode bauen

Diese Quellfassung enthält den produktiven Public-Code, Decoder, Ressourcen, Gradle-Wrapper und die Windows-Paketierung mit ihren Lizenztests. Entwicklungsprofile, interne Prüfunterlagen und die separaten Anwendungs-Testdaten sind ausgelassen. Die SBOM bezieht sich auf das bereitgestellte Windows-ZIP. Ein neuer Build erhält eine eigene Prüfsumme.

Das Archiv Upstream-Sources im Projektstamm entpacken. Es erzeugt release-sources mit Quellen, Hersteller-SBOM und Prüfsummen. Für die Paketierung unter Windows x64 JAVA_HOME auf Eclipse Temurin JDK 21.0.13.1+2 setzen. Gradle 9.6.0 und die konfigurierten Build-Abhängigkeiten müssen lokal vorhanden oder beim ersten Build abrufbar sein. Den Build in einer separaten Kopie ausführen. Das Skript bereinigt den Ordner build.

## Build from source

This source distribution contains Public production sources, the decoder, resources, Gradle wrapper, Windows packaging scripts and packaging licence tests. Local profiles, internal reports and separate application test fixtures are excluded. The SBOM describes the supplied Windows archive. Calculate a new digest after rebuilding.

Extract Upstream-Sources at the project root to populate release-sources. On Windows x64, set JAVA_HOME to Eclipse Temurin JDK 21.0.13.1+2. The wrapper requires Gradle 9.6.0 and configured build dependencies locally or through initial download. Use a separate working copy because packaging cleans the build directory.

### PowerShell

~~~powershell
.\packaging\windows\build-portable.ps1 -RuntimeSourceArchive .\release-sources\OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz
~~~

[Temurin and OpenJDK](packaging/windows/TEMURIN-RUNTIME.md) · [GeoNames](licenses/geonames-NOTICE.md) · [Leaflet](src/main/resources/web/vendor/leaflet/LICENSE) · [Lato](licenses/lato-OFL.txt)
