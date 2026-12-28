# Java-Laufzeit des Windows-x64-App-Images

`runtime/` im Windows-x64-Prüfpaket 1.0.0 stammt aus Eclipse Temurin 21.0.13.1+2. Der verifizierte Hersteller-SHA-256 des JDK-ZIPs ist `bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2`. Die 225 Dateien unter `runtime/legal/` enthalten die Originaltexte und Komponentennachweise. Dazu gehören die Hinweise zu FreeType und HarfBuzz für die Schriftverarbeitung. Der überprüfte Paketinhalt enthält keine Schriften als Font-Dateien. OpenJDK verwendet GPL-2.0 mit Classpath Exception für die entsprechend gekennzeichneten Teile. RUNLEVEL LABS Packet Monitor steht als unabhängige Anwendung unter Apache-2.0. [Temurin-Herstellerrelease](https://github.com/adoptium/temurin21-binaries/releases/tag/jdk-21.0.13.1%2B2) · [OpenJDK-Lizenz](https://github.com/adoptium/jdk21u/blob/8799347eca78943c35c07c3b1842df37f0467f11/LICENSE)

## Quellbereitstellung

Die vier Herstellerdateien und ihre Prüfsummen liegen im Projekt unter release-sources/. Projektquellen, Gradle-Dateien, Verpackungsskripte und Icon liegen im Quellbaum von Public. Bei Weitergabe des Binärpakets sind die zugehörigen Quellen und Nachweise gemeinsam bereitzustellen. Die lokale Vorbereitung bestätigt keinen öffentlichen Zugang. Die unten aufgeführten Dateien wurden gegen die dokumentierten SHA-256-Werte geprüft. Die Hersteller-SBOM nennt den OpenJDK-Commit `8799347eca78943c35c07c3b1842df37f0467f11`, den Temurin-Build-Commit `8d9fd6fa96e5066571a13823b07c2934e5958d8b` sowie Herstelleraufruf und Konfiguration. [OpenJDK-Quellrevision](https://github.com/adoptium/jdk21u/commit/8799347eca78943c35c07c3b1842df37f0467f11) · [Temurin-Buildrevision](https://github.com/adoptium/temurin-build/commit/8d9fd6fa96e5066571a13823b07c2934e5958d8b)

| Datei | SHA-256 |
| --- | --- |
| [OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz](https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz) | `427e3eaec042f61c93258b5a42c86f3ddbad45a2ba95132dd4a3e3c07414bc8c` |
| [temurin-build-8d9fd6fa96e5066571a13823b07c2934e5958d8b.tar.gz](https://codeload.github.com/adoptium/temurin-build/tar.gz/8d9fd6fa96e5066571a13823b07c2934e5958d8b) | `0c9489a96b3c58c463327af7b33c147f2855da79a032ccad7aca2b9f377e5eea` |
| [OpenJDK21U-sbom_x64_windows_hotspot_21.0.13.1_2.json](https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-sbom_x64_windows_hotspot_21.0.13.1_2.json) | `1cd82776e9c688b28e9b5a212935907d1f018114e793d3a42efb2ad5a41d3c19` |
| [Mozilla Public Suffix List, Revision 823beb1](https://raw.githubusercontent.com/publicsuffix/list/823beb1425def931c8b0b170a6bc33b424c3f9b0/public_suffix_list.dat) | `a7384acc10692ac48d16fd7be5bc693e8f288558f072193b7332e99a3e05780f` |

Die Herstellerquellen enthalten die Windows-`jpackage`-Implementierung, `WinLauncher.cpp`, `WindowsAppImageBuilder.java`, die OpenJDK-Buildskripte und Lizenzdateien. Das separate Temurin-Archiv enthält `makejdk-any-platform.sh` und die Skripte für den Windows-Reproduzierbarkeitsvergleich. Zu den projektseitigen Eingaben gehören `packaging/windows/build-portable.ps1`, die Gradle-Konfiguration und das verwendete Icon. Für die öffentliche Bereitstellung des Binärpakets die dazugehörigen Quellen und Buildunterlagen gemäß GPLv2 § 3 am selben Bezugsort anbieten, `runtime/legal/` vollständig erhalten und die passende Mozilla-Datenquelle unter MPL-2.0 verfügbar machen. [GPLv2 § 3](https://www.gnu.org/licenses/old-licenses/gpl-2.0.html) · [MPL 2.0 § 3.2](https://www.mozilla.org/en-US/MPL/2.0/)

## Hinweise zur Weitergabe

Im Quellarchiv stehen die Originaltexte unter `src/java.desktop/share/legal/` (jpeg.md, freetype.md) und `src/jdk.crypto.cryptoki/share/legal/` (pkcs11wrapper.md). Die Laufzeit enthält ihre Entsprechungen unter `runtime/legal/java.desktop/` und `runtime/legal/jdk.crypto.cryptoki/`. JPEG Ziffer 2, FreeType Project License Abschnitt 2 und IAIK Ziffer 3 sind in der mitgelieferten README.txt und NOTICE berücksichtigt. Die FreeType-Anerkennung dokumentiert die Nutzung. Die in freetype.md aufgeführten Lizenzalternativen und die OpenJDK-Ausnahmen bleiben in ihrem jeweiligen Anwendungsbereich maßgeblich.

Die Apache-Lizenz der Anwendung erfasst den OpenJDK-Launcher und die Laufzeit nicht. Classpath Exception nur für entsprechend bezeichnete Quellen berücksichtigen. LICENSE, ADDITIONAL_LICENSE_INFO, ASSEMBLY_EXCEPTION und sämtliche Komponententexte erhalten. Für die aufbereitete Public Suffix List siehe auch `runtime/legal/java.base/public_suffix.md`.

Das Packaging-Skript stellt das JDK-Quellarchiv separat bereit. Vor Freigabe den vollständigen Quellensatz samt Skripten, gegebenenfalls Änderungen und Zugriffshinweisen mit dem tatsächlichen Auslieferungsstand abgleichen.

## Microsoft-Laufzeit

Das Portable-Paket nutzt die Universal CRT und API-Set-Auflösung von Windows. `msvcp140.dll`, `vcruntime140.dll` und `vcruntime140_1.dll` stammen aus der systemweit installierten Microsoft Visual C++ v14-Laufzeit für x64. Anwender beziehen sie bei Bedarf direkt bei Microsoft. Im Portable-ZIP sind weder die 49 historischen App-local-Dateien noch der Redistributable-Installer enthalten. Dieser Lizenzabgleich ist kein Starttest. [Microsoft Universal CRT Deployment](https://learn.microsoft.com/en-us/cpp/windows/universal-crt-deployment) · [Offizieller VC++-Download](https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist)
