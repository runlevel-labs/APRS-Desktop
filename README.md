# RUNLEVEL LABS Packet Monitor 0.9.1

<img src="src/main/resources/web/branding/runlevel-labs-logo.png" width="72" alt="Logo von RUNLEVEL LABS">

**Desktop-Leitstelle für APRS-Empfang**

RUNLEVEL LABS Packet Monitor ist eine lokale APRS-Leitstelle für Windows 10 und 11 auf x64. Die Live-Karte zeigt empfangene Stationen, Objekte und Items mit auswertbarer Position. Die Produktdokumentation der Weihnachtsedition 2026 erklärt den Portable-Start und zeigt den Info-Dialog von 0.9.1. [Produktdokumentation (PDF)](docs/RUNLEVEL-LABS-Packet-Monitor-0.9.1.pdf)

## Unter Windows starten

### Portable-Version

Das fertige Archiv `RUNLEVEL-LABS-Packet-Monitor-0.9.1-Windows-x64-Portable.zip` liegt zusammen mit seiner SHA-256-Datei lokal unter `build/windows/portable/`. Der Start ist unter Windows 10 x64 geprüft. Windows 11 x64 ist ebenfalls Zielplattform. Der Starttest dort steht noch aus. [Paketdetails und Prüfergebnisse](docs/windows-packaging.md#portable-paket-091)

Java ist im Paket enthalten. Das App-Fenster verwendet den installierten Microsoft Edge oder Google Chrome. Auf dem Rechner muss die Microsoft Visual C++ v14-Laufzeit für x64 vorhanden sein. [Visual C++ Redistributable bei Microsoft](https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist#visual-c-v14-redistributable)

1. Das ZIP vollständig in einen neuen, beschreibbaren Ordner entpacken und **`RUNLEVEL LABS Packet Monitor.exe`** doppelklicken.
2. Sobald der lokale Monitor bereitsteht, öffnet Microsoft Edge oder Google Chrome ein maximiertes App-Fenster. Windows-Taskleiste und Fenstersteuerung bleiben sichtbar. Die Darstellungsoptionen werden im eigenen APRS-Browserprofil gespeichert.
3. **Empfang einstellen** wählen und das eigene Rufzeichen für diese Sitzung eingeben. Für den empfohlenen regionalen Empfang Ort oder Postleitzahl und Radius wählen. Sobald das Rufzeichen gültig ist, **Verbinden** wählen.
4. **Trennen** stoppt den Empfang samt automatischer Wiederverbindung. **Beenden** in der linken Navigation schließt nach Bestätigung das Programmfenster und beendet Empfang und Webserver. Auch das Schließen des Fensters über **X** beendet Empfang und Webserver.

Beim ersten Start ist der APRS-Empfang getrennt. Empfangsfilter und Favoriten sind leer. Das Paket legt seine Einstellungen und das separate Browserprofil bei Bedarf in `data/` neben der EXE an. [Speicherorte und Datenverbindungen](docs/windows-packaging.md#speicherorte-und-datenverbindungen)

### Aus dem Quellcode starten

Für den Entwicklungsstart **`start.bat`** im Projektordner doppelklicken. Der Start sucht ein vorhandenes JDK 21 und verwendet den mitgelieferten Gradle Wrapper. Die Entwicklungsinstallation verwendet ihren eigenen Einstellungsordner unter `%LOCALAPPDATA%\Runlevel\APRS Desktop`.

### Rufzeichen und Empfangsfilter

Beim Verbinden werden die Empfangseinstellungen im jeweiligen Einstellungsordner gespeichert. Das eigene Rufzeichen bleibt im Arbeitsspeicher der laufenden Sitzung und wird nach jedem Programmstart neu eingegeben. Beim Laden älterer Einstellungen entfernt das Programm einen eventuell gespeicherten Rufzeicheneintrag aus der jeweiligen Einstellungsdatei. Zum Ändern der Eingaben zuerst **Trennen** wählen. [Speicherorte](docs/windows-packaging.md#speicherorte-und-datenverbindungen)

Für den Empfang können Funkamateure ihr Rufzeichen und Kurzwellenhörer (SWLs) ihr persönliches DE-Kennzeichen eingeben. Der Monitor akzeptiert drei bis sechs Buchstaben oder Ziffern mit optionaler numerischer SSID bis 15. Die SSID 0 wird im Login weggelassen. Der Server meldet die Receive-Only-Anmeldung als `unverified`. Das Programm bestätigt damit den Empfangslogin. [DARC zu DE-Kennzeichen](https://www.darc.de/funkbetrieb/kurzwellenhoerer-swl/) · [APRS-IS-Loginformat](https://www.aprs-is.net/Connecting.aspx)

Unter **Ort oder Postleitzahl** einen Namen oder eine PLZ eingeben, **Suchen** wählen und den passenden Fundort anklicken. Die Koordinaten werden übernommen. **Verbinden** speichert auch den ausgewählten Ortsnamen und die Postleitzahl. Falls noch kein Radius gesetzt ist, schlägt der Monitor 50 km vor. Die Suche läuft auf dem Rechner und startet erst mit **Suchen** oder Enter. Das GeoNames-Verzeichnis umfasst Postleitzahlen für Deutschland, Österreich und die Schweiz sowie größere Orte weltweit. Ein Länderpräfix wie `DE-10115` hilft bei mehrdeutigen Postleitzahlen. [Datenquelle und Lizenz](licenses/geonames-NOTICE.md)

Unter **Empfangsradius** stehen 25, 50, 100, 250 und 500 km zur Wahl. Breitengrad und Längengrad lassen sich direkt eingeben oder nach der Ortssuche korrigieren. Komma und Punkt sind erlaubt. Für Süd und West ein Minuszeichen verwenden. Aus `51,51`, `7,46` und `100 km` entsteht beispielsweise `r/51.51/7.46/100`.

Bei der Auswahl eines Empfangsgebiets zentriert die Karte auf die Koordinaten und zeigt den vollständigen Radius. **Verbinden** speichert das Gebiet für den nächsten Start. Ein manuell gewählter Kartenausschnitt wird beim Start wiederhergestellt, wenn er zum gespeicherten Empfangsgebiet gehört.

**Empfangsfilter zurücksetzen** löscht ein gespeichertes Zielrufzeichen und den manuellen Filter. Rufzeichen und Empfangsgebiet bleiben erhalten. Läuft noch eine Verbindung mit einem Zusatzfilter, trennt das Programm sie beim Zurücksetzen. Mit **Verbinden** startet der regionale Empfang.

Unter **Zielrufzeichen und manueller Filter (optional)** lassen sich zusätzliche Filter setzen. Das Zielrufzeichen einschließlich Zusatz (z. B. DL1XYZ-9) wird als `b/DL1XYZ-9` verwendet. Bei leerem Zielrufzeichen steht der manuelle Filter zur Verfügung. Positive Regeln erweitern den Empfang. Negative Regeln können Ergebnisse ausschließen. [APRS-IS-Filterdokumentation](https://www.aprs-is.net/javAPRSFilter.aspx)

## Live-Karte und Stationen

Links stehen **Karte**, **Stationen**, **Stationsdetails**, **Tracking**, **Favoriten**, **Meldungen**, **Einstellungen**, **Diagnose**, **Info** und **Beenden**. Die Navigation ist einklappbar. Bei Karte und Stationsdetails bleibt rechts die Stationsliste verfügbar. Bei schmalen Fenstern und starkem Browserzoom rücken die Bereiche untereinander.

Unter **Einstellungen → Darstellung** lassen sich Deutsch oder Englisch und die Schriftgrößen **Normal**, **Groß** oder **Sehr groß** wählen. Dort lassen sich Rufzeichen an den Kartenmarkern dauerhaft einblenden. Die Darstellungsoptionen werden im Browserprofil gespeichert.

In der Stationsliste nach Rufzeichen, SSID oder Name suchen. Eine Zeile oder einen Kartenmarker auswählen, um rechts die kompakte Zusammenfassung zu sehen. **Alle Stationsdetails anzeigen** oder **Stationsdetails** in der Navigation öffnet die vollständige Ansicht in der Mitte. Die Stationsliste bleibt zur Auswahl verfügbar. Beim Wechsel zurück zur **Karte** bleiben die ausgewählte Station und der Kartenausschnitt erhalten.

Die vollständige Ansicht gliedert sich in **Stationsinformationen**, **Bewegungsdaten** und, bei vorliegendem Bericht, **Wetterdaten**. Bei genauer Position und eingestelltem Empfangsort zeigen Liste und Details die Luftlinienentfernung vom Empfangsort. **Auf Karte zentrieren** in der Zusammenfassung bringt den ausgewählten Eintrag in die Kartenmitte. Benannte Objekte und Items zeigen ihr sendendes Rufzeichen. Zurückgezogene Objekte und Items werden aus Liste und Karte entfernt.

Mit **Station verfolgen** führt die Karte bei einer neuen genauen Position nach. Der Zoom bleibt gleich. Bei ausbleibenden oder ungenauen Meldungen bleibt die letzte bekannte genaue Position mit ihrer Empfangszeit sichtbar. **Verfolgung beenden** steht direkt an der Karte, auch im Vollbild.

Über **Als Favorit speichern** und **Favorit entfernen** in der Kartenzusammenfassung lässt sich ein Rufzeichen samt SSID vormerken. Für bisher ungehörte Stationen das vollständige Rufzeichen in die Stationssuche eingeben und die angebotene Schaltfläche wählen. Favoriten stehen hervorgehoben am Anfang der Liste. Der Menüpunkt **Favoriten** schränkt die Stationsliste auf diese Rufzeichen ein. **Filter und Legende** erklärt die Kartensymbole und bietet die Auswahl nach Stationsart. Nicht zugeordnete Stationsarten bleiben sichtbar. Die Liste zeigt das Alter der letzten Position, und nach 30 Minuten wird das Symbol abgeschwächt.

Das **Empfangsgebiet** zeigt die eingestellten Radiuskreise. **Vollbild** vergrößert die Karte und lässt sich mit der entsprechenden Schaltfläche oder Esc verlassen. Der letzte manuelle Kartenausschnitt mit Zoom und die Favoriten werden im lokalen Browserprofil gespeichert. Die automatische Nachführung speichert keine Ausschnitte. Ungefähre und fehlende Positionen sind in der Liste erkennbar. Sie erzeugen keinen Marker.

Die voreingestellte Kartengrundlage stammt von OpenStreetMap. Der Browser lädt die sichtbaren Kacheln im laufenden Betrieb. Leaflet und die Stationssymbole werden mitgeliefert. Die Quellenangabe steht im Kartenfenster. Informationen zu Lizenz, Anbieterauswahl und Kartenfehlern stehen in der [Kartendokumentation](docs/karte.md).

Bis zu 500 der zuletzt empfangenen Stationen, Objekte oder Items werden im Arbeitsspeicher verwaltet. Der standardmäßig geschlossene **Rohpaketmonitor** zeigt die letzten 200 Pakete einschließlich unbekannter oder nicht dekodierbarer APRS-Zeilen. **Empfang / 60 s** zeigt die tatsächliche Paketanzahl im gleitenden Zeitfenster und zählt auch Pakete, die bereits aus dem Monitorpuffer verdrängt wurden. **Letztes Paket** zeigt dessen Empfangszeit. Bei Trennen und Wiederverbinden bleiben Stationen und Rohpakete im Arbeitsspeicher.

### Wetterdaten in den Stationsdetails

Eine Wetterstation auswählen und **Stationsdetails** öffnen. Sobald ein Wetterbericht empfangen wurde, stehen unter **Wetterdaten** dessen Empfangszeit und Alter sowie Temperatur in °C, relative Luftfeuchtigkeit in Prozent, Luftdruck in hPa, Windrichtung in Grad und als Himmelsrichtung, Windgeschwindigkeit und Böen in km/h sowie die Niederschlagsmengen der letzten Stunde, der letzten 24 Stunden und seit Mitternacht in mm.

Ein Gedankenstrich kennzeichnet fehlende Messwerte. `h00` steht für 100 % relative Luftfeuchtigkeit. Winddaten haben eigene Felder in den Stationsdetails. Wetterberichte mit unkomprimierter oder komprimierter Position sowie Berichte ohne Position werden aus demselben APRS-IS-Datenstrom gelesen. Für die Karte benötigt eine Station ohne Position eine separat empfangene Positionsmeldung. Pro Station bleibt der jüngste Wetterbericht im Arbeitsspeicher. [APRS-Protokollreferenz, Kapitel 12](https://www.aprs.org/doc/APRS101.PDF#page=72)

### Meldungen empfangen

Unter **Meldungen** stehen persönliche APRS-Texte an die aktuelle Kennung samt SSID, Rundmeldungen an `ALL`, `QST` und `CQ`, allgemeine Bulletins, öffentliche Gruppenbulletins, Ankündigungen und Stationsstatus. Die neuesten Einträge stehen oben. Der Filter bietet **Alle**, **Persönlich** und **Öffentlich / Status**. Ungelesene Einträge erscheinen als Zahl neben dem Menüpunkt und gelten beim Öffnen der Ansicht als gelesen.

**Meldungsliste leeren** fragt direkt in der Ansicht nach, bevor die bisherigen Einträge gelöscht werden. Der Speicher hält bis zu 200 Meldungen und wird bei einem Rufzeichenwechsel zurückgesetzt. Empfangene Texte erscheinen als Klartext. Persönliche Texte an andere Rufzeichen sowie `ack`- und `rej`-Pakete bleiben aus der Meldungsliste heraus. Der Empfänger verwendet dieselbe APRS-IS-Verbindung und denselben eingestellten Filter. [APRS-Protokollreferenz, Kapitel 14](https://www.aprs.org/doc/APRS101.PDF#page=81)

### Betrieb

- Webserver und Monitor-API sind unter `127.0.0.1:8080` erreichbar. HTML, CSS und JavaScript stammen aus der Anwendung.
- Der Empfänger verbindet sich über unverschlüsseltes TCP mit `euro.aprs2.net:14580`. Er verwendet ausschließlich eine Loginzeile mit `pass -1`. Rufzeichen und Filter sind Teil dieses Logins. Eigene APRS-Positionen und Nachrichten werden nie gesendet. [APRS-IS-Verbindungsdokumentation](https://www.aprs-is.net/Connecting.aspx)
- Der erste Reconnect beginnt nach fünf Sekunden. Bei weiteren Abbrüchen verdoppelt sich das Grundintervall mit bis zu 20 Prozent zufälliger Streuung. Die tatsächliche Wartezeit beträgt höchstens 300 Sekunden. Eine mindestens 60 Sekunden bestehende bestätigte Verbindung setzt das Intervall zurück. **Trennen** stoppt laufende Verbindungsversuche und Wartezeiten.
- Der Monitor aktualisiert sich etwa alle zwei Sekunden. Nach den Favoriten folgen die jüngsten Einträge.
- Wenn Port 8080 belegt ist, die laufende Anwendung schließen und erneut starten. Der Start aus dem Quellcode und der Portable-Start verwenden denselben Port.

Unter **Empfangsdiagnose** sind TCP-Status, bestätigtes Receive-Only-Login und APRS-Rohdaten getrennt sichtbar. **Empfangene Bytes** zählen auch Begrüßung und Serverkommentare. **Empfangene APRS-Pakete** zählt Rohpakete vor dem Dekodieren. Beide Zähler gelten ab **Verbinden** und laufen bei automatischen Wiederverbindungsversuchen weiter. Die Diagnose unterscheidet den gesendeten Filter von einem ausdrücklich als aktiv gemeldeten Serverfilter.

## Build und Tests

```powershell
.\start.bat -Build
```

Mit bereits gesetzter Java-Umgebung stehen diese Gradle-Befehle zur Verfügung.

```powershell
.\gradlew.bat test
.\gradlew.bat installDist
.\gradlew.bat -q dependencyInventory
```

`build` führt die Tests aus und erzeugt die Gradle-Distributionsarchive in `build\distributions`. `installDist` legt eine Entwicklungsdistribution mit Startskripten im Unterordner `bin` unter `build\install` ab. [Start aus dem Quellcode](#aus-dem-quellcode-starten)

Die JUnit-Berichte liegen im Projekt und im Modul `aprs-decoder` jeweils unter `build\reports\tests\test\index.html`. Die Tests verwenden APRS-Beispielpakete aus dem Testcode und einen simulierten TCP-Server auf Loopback. Geprüft werden unter anderem die Dekodierung, Sonderfälle ohne Messwerte, parallele Stationszugriffe, Radiusfilter und Einstellungen, Receive-Only und Wiederverbindung. [Decoder-Tests](aprs-decoder/src/test/kotlin/runlevel/aprs/decoder/)

Kartenprojektion, Kachelanbieter, Ortsverzeichnis, Wetterdecoder, Meldungsempfang, das 60-Sekunden-Empfangsfenster und die Beenden-Funktion sind Teil des Builds. Ergänzende Browser-Tests verwenden simulierte APRS-Antworten und Kacheln sowie die echte lokale Ortssuche. `node src/test/browser/messages-smoke.cjs` prüft Meldungsfilter, Zähler, Bestätigungsabfrage, Klartextdarstellung und Layout. [Browser-Tests](docs/karte.md#prüfung)

### Entwicklung und Paketierung

`.\start.bat -Check` zeigt die gefundene JDK-Version und den Installationsordner. Wer Gradle direkt aufruft, kann `JAVA_HOME` und `PATH` für die aktuelle PowerShell setzen.

```powershell
$env:JAVA_HOME = Read-Host 'Vollständiger Pfad zum JDK-21-Ordner ohne Anführungszeichen'
$env:Path = "${env:JAVA_HOME}\bin;$env:Path"
java -version
javac -version
```

Der Portable-Launcher verwendet denselben JVM-Einstiegspunkt und akzeptiert für automatisierte Prüfungen `--no-browser`. Das Portable-ZIP entsteht über `packaging/windows/build-portable.ps1`. [Windows-Paket bauen](docs/windows-packaging.md#paket-aus-dem-quellcode-bauen)

## Projektstruktur

| Ort | Aufgabe |
| --- | --- |
| `aprs-decoder/` | Eigenständiges Kotlin/JVM-Modul für TNC2, APRS-Positionen, Wetterberichte und Meldungen mit eigenen Decoder-Tests |
| `src/main/kotlin/runlevel/aprs/AprsConfig.kt` | Prüfung der Verbindungseinstellungen und Receive-Only-Login |
| `src/main/kotlin/runlevel/aprs/ReceptionArea.kt` | Koordinatenprüfung und Bildung des APRS-IS-Radiusfilters |
| `src/main/kotlin/runlevel/aprs/SettingsStore.kt`, `ConnectionManager.kt` | Lokale Speicherung und Verwaltung der Empfangsverbindung |
| `src/main/kotlin/runlevel/aprs/AprsReceiver.kt`, `ReconnectBackoff.kt` | APRS-IS-TCP-Verbindung, Status und Reconnect |
| `src/main/kotlin/runlevel/aprs/PlaceCatalog.kt`, `src/main/resources/geo/` | Lokale Orts- und Postleitzahlsuche |
| `src/main/kotlin/runlevel/aprs/PacketStore.kt` | Thread-sicherer Ringspeicher und gleitendes Empfangsfenster |
| `src/main/kotlin/runlevel/aprs/MessageStore.kt` | Flüchtige Meldungsliste mit Rufzeichenfilter, Duplikaterkennung und Lesestatus |
| `src/main/kotlin/runlevel/aprs/StationStore.kt` | Thread-sichere Verwaltung der jüngsten dekodierten Einträge |
| `src/main/kotlin/runlevel/aprs/Main.kt` | Programmeinstieg, Server-Lebenszyklus und Öffnen des Browsers |
| `src/main/kotlin/runlevel/aprs/MonitorRoutes.kt` | Browserdateien, lesende Kartenansicht und lokale Bedienendpunkte |
| `src/main/kotlin/runlevel/aprs/MapProvider.kt`, `MapSnapshot.kt` | Kachelanbieter, Kartenprojektion und read-only Datenmodell |
| `src/main/resources/web/` | Karte, Navigation, Stationsliste, lokale Leaflet-Dateien, SVG-Symbole und Empfangsbedienung |
| `src/main/resources/web/locales/` | Deutsche und englische Texte der Browseroberfläche |
| `src/test/kotlin/runlevel/aprs/`, `src/test/browser/` | JUnit- und Browser-Regressionstests |
| `build.gradle.kts`, `settings.gradle.kts`, `gradle/wrapper/`, `gradlew*` | Build, Tests, Distribution und Gradle Wrapper |
| `start.bat`, `start.ps1` | Windows-Start mit JDK-21-Erkennung, Diagnose und Build-Modus |
| `LICENSE`, `NOTICE`, `THIRD_PARTY_LICENSES`, `licenses/` | Projektlizenz, Urheberhinweise und Fremdlizenzen |
| `.gitignore` | Ausschlüsse für lokale Build- und IDE-Dateien |

## Lizenz

Der eigene Projektcode steht unter [Apache-2.0](LICENSE). Urheberhinweise stehen in [NOTICE](NOTICE), die Fremdlizenzen im [Inventar](THIRD_PARTY_LICENSES) und die Ergebnisse der Prüfung im [Lizenzbericht zu Version 0.9.1](docs/lizenzbericht-0.9.1.md).

© 2026 Runlevel Labs · DH9RAM · Apache-2.0
