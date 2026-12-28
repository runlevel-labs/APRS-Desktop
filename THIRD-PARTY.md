# Lizenzübersicht für Version 1.0.0

Public 1.0.0 · Windows x64. Grundlage ist die Prüfung vom 16.12.2026. [Fremdlizenzinventar](THIRD_PARTY_LICENSES)

Für Anwendung und Decoder wurden die Compile-, Laufzeit-, Test- und Build-Klassenpfade einschließlich transitiver Module und Plattformen geprüft. 78 verschiedene Maven-Koordinaten ergeben 70 Apache-2.0-Deklarationen, sechs EPL-2.0-Deklarationen und zwei MIT-Nachweise direkt aus den SLF4J-JARs. Die beiden Modul-POMs nennen keine eigene Lizenz. Separat lizenzierte Teile bleiben ausgenommen.

Unter `app/` liegen zwei Projekt-JARs und 21 externe JARs. Nur die beiden SLF4J-JARs enthalten im Dateinamensabgleich eigene LICENSE-, COPYING- oder NOTICE-Einträge. Beide enthalten denselben MIT-Text in `META-INF/LICENSE.txt`. Die 19 weiteren externen JARs sind über Apache-2.0 und die zugeordneten Fremdhinweise dokumentiert. [LICENSE](LICENSE), [NOTICE](NOTICE), die separaten Texte unter `licenses/` und alle eingebetteten Hinweise gemeinsam erhalten. Die Laufzeit bringt zusätzlich `runtime/lib/jrt-fs.jar` mit.

Im Windows-Prüfpaket liegen die OpenJDK-Texte unter `runtime/legal/`, die Quellenübersicht unter `licenses/TEMURIN-RUNTIME.md`. Die Angaben zu IJG, FreeType und IAIK stehen in [NOTICE](NOTICE) und der Windows-README. Die vollständigen Herstellertexte bleiben maßgeblich.

Das Projektmodul `aprs-decoder` verwendet die bereits erfasste Kotlin-Standardbibliothek und für Tests die erfassten JUnit-Bibliotheken. Der Decoder steht als Projektcode unter Apache-2.0.

## Kartenbibliothek und Kartengrundlage

| Bestandteil | Version | Lizenz und Bereitstellung |
| --- | --- | --- |
| Leaflet | 1.9.4 | BSD-2-Clause. Ressourcen und Lizenztext liegen im Quellbaum. Aus dem JavaScript wurde der Verweis auf die ausgelassene Debug-Source-Map entfernt. Im Portable-ZIP liegt der Lizenztext zusätzlich unter `licenses/leaflet-LICENSE.txt`. [Originaltext bei Leaflet](https://github.com/Leaflet/Leaflet/blob/v1.9.4/LICENSE) · [Offizielle Version](https://github.com/Leaflet/Leaflet/releases/tag/v1.9.4) |
| OpenStreetMap | Standard-Rasterkarte | Kartendaten unter ODbL 1.0. Der Browser bezieht sichtbare Kacheln nach den Bedingungen des Kartendienstes. Quellenangabe und Lizenzlink stehen direkt auf der Karte. [OpenStreetMap-Lizenz](https://www.openstreetmap.org/copyright), [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/), [Kachelrichtlinie](https://operations.osmfoundation.org/policies/tiles/) |
| GeoNames | Datenstand 01.12.2026 | CC BY 4.0. Bearbeitetes lokales Verzeichnis aus `cities15000` und Postleitzahldaten für DE, AT und CH. Die Benennung in der Oberfläche und der mitgelieferte Hinweis nennen Quelle und Lizenz. [Quellen, Lizenz und Änderungen](licenses/geonames-NOTICE.md) |

Die Leaflet-Dateien stammen aus dem offiziellen npm-Tarball. Seine SHA-512-Integrität wurde beim Import gegen die Paketmetadaten geprüft.

```text
sha512-nxS1ynzJOmOlHp+iL3FyWqK89GtNL8U8rvlMOsQdTTssxZwCXh8N2NB3GDQOL+YR3XnWyZAxwQixURb+FA74PA==
```

Das RUNLEVEL-LABS-Logo ist eine eigene Gestaltung von RUNLEVEL LABS. Das Windows-ICO leitet sich daraus ab. Die zehn Stations-SVGs, das Navigations-Sprite und die im Projektcode gezeichneten Radiosondengrafiken sind separat erfasst. Die Bestätigung zum Logo gilt ausschließlich für dessen Gestaltung. Die abschließende Rechtebestätigung für die übrigen Symbole bleibt offen. Leaflet-Bilder unterliegen der eigenen BSD-Lizenz.

Public meldet sich bei APRS-IS ausschließlich mit pass -1 an. Die Ausgabe hat keine Funktion zur Einspeisung von APRS-Paketen. Vor einer Weitergabe sind die Dienstbedingungen für die Kachelnutzung zu berücksichtigen. Es liegt keine allgemeine Betreiberfreigabe vor.

## Laufzeit

| Abhängigkeit | Version | Lizenz | Einsatz |
| --- | --- | --- | --- |
| `io.ktor` · Server CIO, Server Core, HTTP CIO, HTTP, IO, Netzwerk, Events, Utils, WebSockets und Serialisierung samt JVM-Varianten | 3.6.2 | Apache-2.0 | Lokaler Webserver und dessen transitive Module. [Lizenz](https://github.com/ktorio/ktor/blob/3.6.2/LICENSE) |
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.4.21 | Apache-2.0 | Kotlin-Standardbibliothek. [Lizenz](https://github.com/JetBrains/kotlin/blob/v2.4.21/license/LICENSE.txt) |
| `org.jetbrains.kotlin:kotlin-reflect` | 2.3.21 | Apache-2.0 | Transitiv über Ktor. [Lizenz](https://github.com/JetBrains/kotlin/blob/v2.3.21/license/LICENSE.txt) |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` und `kotlinx-serialization-core` mit JVM-Varianten und BOM | 1.13.0 | Apache-2.0 | JSON-Antwort der Monitor-API. [Lizenz](https://github.com/Kotlin/kotlinx.serialization/blob/v1.13.0/LICENSE.txt) |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core` mit JVM-Variante und BOM | 1.11.0 | Apache-2.0 | Transitiv über Ktor. [Lizenz](https://github.com/Kotlin/kotlinx.coroutines/blob/1.11.0/LICENSE.txt) |
| `org.jetbrains.kotlinx:kotlinx-io-core` und `kotlinx-io-bytestring` mit JVM-Varianten | 0.9.3 | Apache-2.0 | Transitiv über Ktor. [Lizenz](https://github.com/Kotlin/kotlinx-io/blob/0.9.3/LICENSE) |
| `com.typesafe:config` | 1.4.10 | Apache-2.0 | Ktor-Konfigurationsbibliothek. [Lizenz](https://github.com/lightbend/config/blob/v1.4.10/LICENSE-2.0.txt) |
| `org.jetbrains:annotations` | 23.0.0 | Apache-2.0 | Transitive Annotationen. [POM](https://repo.maven.apache.org/maven2/org/jetbrains/annotations/23.0.0/annotations-23.0.0.pom) |
| `org.slf4j:slf4j-api` und `org.slf4j:slf4j-jdk14` | 2.0.20 | MIT | Protokollierung über das JDK. [Lizenz](licenses/slf4j-LICENSE.txt) |

## Zusätzliche Testabhängigkeiten

| Abhängigkeit | Version | Lizenz und Quelle |
| --- | --- | --- |
| `org.junit.jupiter:junit-jupiter-api`, `junit-jupiter-engine` und `org.junit:junit-bom` | 5.14.4 | EPL-2.0. [POM](https://repo.maven.apache.org/maven2/org/junit/jupiter/junit-jupiter-api/5.14.4/junit-jupiter-api-5.14.4.pom) |
| `org.junit.platform:junit-platform-commons`, `junit-platform-engine` und `junit-platform-launcher` | 1.14.4 | EPL-2.0. [POM](https://repo.maven.apache.org/maven2/org/junit/platform/junit-platform-launcher/1.14.4/junit-platform-launcher-1.14.4.pom) |
| `org.opentest4j:opentest4j` | 1.3.0 | Apache-2.0. [POM](https://repo.maven.apache.org/maven2/org/opentest4j/opentest4j/1.3.0/opentest4j-1.3.0.pom) |
| `org.apiguardian:apiguardian-api` | 1.1.2 | Apache-2.0. [POM](https://repo.maven.apache.org/maven2/org/apiguardian/apiguardian-api/1.1.2/apiguardian-api-1.1.2.pom) |

## Build und JDK

| Werkzeug oder Abhängigkeit | Version | Lizenz und Quelle |
| --- | --- | --- |
| Gradle und Gradle Wrapper | 9.6.0 | Apache-2.0. Die heruntergeladene Gradle-Distribution führt ihre gebündelten Bestandteile in ihren eigenen Dateien `LICENSE` und `NOTICE` auf. [Gradle-Lizenzinfo](https://docs.gradle.org/9.6.0/userguide/licenses.html), [offizielle Prüfsummen](https://gradle.org/release-checksums/#9.6.0) |
| Kotlin Gradle Plugin, BOM, Compiler, Daemon, Build Tools, Scripting- und Hilfsmodule der Gruppen `org.jetbrains.kotlin` und `org.jetbrains.kotlin.jvm` | 2.4.21 | Apache-2.0. [Lizenz](https://github.com/JetBrains/kotlin/blob/v2.4.21/license/LICENSE.txt) |
| `org.jetbrains.kotlin:kotlin-reflect` | 1.6.10 | Apache-2.0. Transitiv im Compiler-Klassenpfad. [POM](https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-reflect/1.6.10/kotlin-reflect-1.6.10.pom) |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm` | 1.8.0 | Apache-2.0. Transitiv im Build. [POM](https://repo.maven.apache.org/maven2/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.8.0/kotlinx-coroutines-core-jvm-1.8.0.pom) |
| `org.jetbrains:annotations` | 13.0 | Apache-2.0. Transitiv im Build sowie beim separaten Decoder einschließlich Tests. Im Windows-Paket nur 23.0.0. [POM](https://repo.maven.apache.org/maven2/org/jetbrains/annotations/13.0/annotations-13.0.pom) |
| `com.google.code.gson:gson` und `com.google.errorprone:error_prone_annotations` | 2.11.0 bzw. 2.27.0 | Apache-2.0. Transitiv im Build. [Gson-POM](https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.11.0/gson-2.11.0.pom), [Error-Prone-POM](https://repo.maven.apache.org/maven2/com/google/errorprone/error_prone_annotations/2.27.0/error_prone_annotations-2.27.0.pom) |
| Eclipse Temurin 21 für Windows x64 | 21.0.13.1+2 im Portable-ZIP | GPL-2.0 mit Classpath Exception für die entsprechend gekennzeichneten Teile. Die Lizenztexte der Java-Laufzeit liegen in `runtime/legal/`. [OpenJDK GPLv2 mit Classpath Exception](https://github.com/adoptium/jdk21u/blob/8799347eca78943c35c07c3b1842df37f0467f11/LICENSE) |

Offline-Build und Windows-Paket verwenden Temurin 21.0.13.1+2. Der Browser verwendet Systemschriften. Beide Public-Handbücher für 1.0.0 verwenden Lato Regular und Bold 2.015 unter [SIL OFL 1.1](licenses/lato-OFL.txt).
