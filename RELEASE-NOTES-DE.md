# RUNLEVEL LABS Packet Monitor 1.0.0 · Public

**Windows x64 · ausschließlich Empfang (RX)**

Mit dem Packet Monitor lassen sich APRS-Stationen auf der Karte verfolgen, Wetterberichte vergleichen, Nachrichten lesen und Rohpakete prüfen. Für Radiosonden stehen Flugspuren und Telemetriediagramme bereit. Oberfläche und Handbücher sind auf Deutsch und Englisch verfügbar.

## Installation und erster Empfang

1. Die SHA-256-Summe der Datei mit der Endung Windows-x64-Portable.zip mit SHA256SUMS vergleichen. Das ZIP vollständig in einen neuen, beschreibbaren Ordner entpacken.
2. RUNLEVEL LABS Packet Monitor.exe starten. Java ist enthalten. Benötigt werden Edge oder Chrome und die [Microsoft Visual C++ v14-Laufzeit für x64](https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist).
3. „Empfang einstellen“ öffnen, das eigene Rufzeichen oder DE-Kennzeichen und das Empfangsgebiet eintragen und „Verbinden“ wählen. Der lokale Monitor verwendet Port 8080.

Der Empfangsradius lässt sich bis 1.000 km einstellen. Wenn noch kein Radius gewählt ist, schlägt der Monitor nach der Ortswahl weiterhin 50 km vor.

## Datenverbindungen und Grenzen

Die Anwendung startet getrennt. APRS-IS erhält je Verbindung eine unverschlüsselte Anmeldung mit Rufzeichen, pass -1, Softwarekennung und optionalem Filter. Ein Radiusfilter enthält den Mittelpunkt. Es gibt keinen APRS-Paketversand, keine automatischen Bestätigungen und keine Positionsaussendungen. Der optionale Weltmonitor nutzt eine zweite Empfangsverbindung.

Der Browser lädt Kartenkacheln für den sichtbaren Ausschnitt. Persönliche Einstellungen und das Browserprofil im Ordner data bei einer Weitergabe auslassen. Die Handbücher zeigen lokale Beispieldaten und schematische Karten.

Radiosondenmeldungen kommen ausschließlich über die bestehende regionale APRS-IS-Verbindung. Der SondeHub-Direktzugriff ist deaktiviert. Es gibt keinen Schalter und keinen lokalen API-Aufruf, der ihn aktivieren kann. Flugspuren und Telemetriediagramme bleiben verfügbar.

## Lieferumfang

Zum Portable-ZIP gehören die Handbücher DE und EN, die Produkt-SBOM (.cdx.json), die Archive Source, Upstream-Sources und Licenses sowie SHA256SUMS. Source enthält den Anwendungsquellcode und die Projekt-Buildskripte. Upstream-Sources enthält die passenden Temurin- und OpenJDK-Quellen, Buildunterlagen, die Hersteller-SBOM und die Public Suffix List. Alle Begleitarchive sind zusammen mit dem Programm am selben Bezugsort bereitzustellen.

Der Anwendungscode steht unter Apache-2.0. Die Lizenzen der eingebundenen Komponenten und Daten gelten separat. Kartendaten © [OpenStreetMap-Mitwirkende](https://www.openstreetmap.org/copyright). Bearbeitete Ortsdaten von [GeoNames](https://www.geonames.org/) unter CC BY 4.0.
