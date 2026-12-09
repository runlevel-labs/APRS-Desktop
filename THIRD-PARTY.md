# Lizenzübersicht für Version 0.9.1

Der Lizenzbericht umfasst den Quellstand und das lokal geprüfte Portable-ZIP 0.9.1. Das Inventar führt die Bestandteile und ihre Originalhinweise auf. [Lizenzbericht zu 0.9.1](docs/lizenzbericht-0.9.1.md) · [Fremdlizenzinventar](THIRD_PARTY_LICENSES)

Für Laufzeit, Tests und Build wurden 78 eindeutige Maven-Modulkoordinaten geprüft. Die Lizenzdeklarationen stammen aus den jeweiligen veröffentlichten POMs. Die Prüfung umfasst direkte und transitive Abhängigkeiten sowie plattformspezifische Metadaten und BOMs im aufgelösten Graphen. `.\gradlew.bat -q dependencyInventory` gibt die vollständigen Koordinaten nach Verwendungsbereich aus.

Version 0.9.1 verwendet die geprüften Bibliotheken und das lokale Ortsverzeichnis. Das Portable-ZIP enthält Eclipse Temurin 21.0.13.1+2 für Windows x64. [Runtime und zugehörige Quellen](packaging/windows/TEMURIN-RUNTIME.md)

Das Projektmodul `aprs-decoder` verwendet die bereits erfasste Kotlin-Standardbibliothek und für Tests die erfassten JUnit-Bibliotheken. Der Decoder steht als Projektcode unter Apache-2.0.

## Kartenbibliothek und Kartengrundlage

| Bestandteil | Version | Lizenz und Bereitstellung |
| --- | --- | --- |
| Leaflet | 1.9.4 | BSD-2-Clause. Ressourcen und Lizenztext liegen im Quellbaum. Aus dem JavaScript wurde der Verweis auf die ausgelassene Debug-Source-Map entfernt. Im Portable-ZIP liegt der Lizenztext zusätzlich unter `licenses/leaflet-LICENSE.txt`. [Lizenztext im Quellbaum](src/main/resources/web/vendor/leaflet/LICENSE) · [Offizielle Version](https://github.com/Leaflet/Leaflet/releases/tag/v1.9.4) |
| OpenStreetMap | Standard-Rasterkarte | Kartendaten unter ODbL 1.0. Der Browser bezieht sichtbare Kacheln nach den Bedingungen des Kartendienstes. Quellenangabe und Lizenzlink stehen direkt auf der Karte. [OpenStreetMap-Lizenz](https://www.openstreetmap.org/copyright), [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/), [Kachelrichtlinie](https://operations.osmfoundation.org/policies/tiles/) |
| GeoNames | Datenstand 01.12.2026 | CC BY 4.0. Bearbeitetes lokales Verzeichnis aus `cities15000` und Postleitzahldaten für DE, AT und CH. Die Benennung in der Oberfläche und der mitgelieferte Hinweis nennen Quelle und Lizenz. [Quellen, Lizenz und Änderungen](licenses/geonames-NOTICE.md) |

Die Leaflet-Dateien stammen aus dem offiziellen npm-Tarball. Seine SHA-512-Integrität wurde beim Import gegen die Paketmetadaten geprüft.

```text
sha512-nxS1ynzJOmOlHp+iL3FyWqK89GtNL8U8rvlMOsQdTTssxZwCXh8N2NB3GDQOL+YR3XnWyZAxwQixURb+FA74PA==
```

Die SVGs für Stationen und Navigation sind Teil des Projekts und stehen unter Apache-2.0.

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
| `org.jetbrains:annotations` | 13.0 | Apache-2.0. Transitiv im Build. [POM](https://repo.maven.apache.org/maven2/org/jetbrains/annotations/13.0/annotations-13.0.pom) |
| `com.google.code.gson:gson` und `com.google.errorprone:error_prone_annotations` | 2.11.0 bzw. 2.27.0 | Apache-2.0. Transitiv im Build. [Gson-POM](https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.11.0/gson-2.11.0.pom), [Error-Prone-POM](https://repo.maven.apache.org/maven2/com/google/errorprone/error_prone_annotations/2.27.0/error_prone_annotations-2.27.0.pom) |
| Eclipse Temurin 21 für Windows x64 | 21.0.13.1+2 im Portable-ZIP | GPL-2.0 mit Classpath Exception für die entsprechend gekennzeichneten Teile. Die Lizenztexte der Java-Laufzeit liegen in `runtime/legal/`. [OpenJDK GPLv2 mit Classpath Exception](https://openjdk.org/legal/gplv2+ce.html) |

Die Anwendungsdistribution enthält Laufzeit-JARs und Lizenzunterlagen. Das Portable-ZIP bringt zusätzlich die Java-Laufzeit mit. Die Browseroberfläche verwendet Systemschriften. Die separat bereitgestellte Produkt-PDF bettet Lato Regular und Bold 2.015 unter SIL OFL 1.1 ein. [Projektlizenz](LICENSE) · [SLF4J-Lizenz](licenses/slf4j-LICENSE.txt) · [Schriftenprüfung](docs/lizenzbericht-0.9.1.md#javascript-icons-grafiken-und-schriften)
