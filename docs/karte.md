# Live-Karte in RUNLEVEL LABS Packet Monitor

Die Karte liegt neben der Stationsliste mit Suche und Detailbereich. Die Empfangseinstellungen bleiben über eine Schaltfläche zugänglich. Der Rohpaketmonitor ist aufklappbar. [Aktuelle Produktdokumentation](RUNLEVEL-LABS-Packet-Monitor-0.9.1.pdf)

## Kacheln und Quellenangabe

Die Standardkarte verwendet `https://tile.openstreetmap.org/{z}/{x}/{y}.png`. Edge und Chrome laden Kacheln im Windows-App-Modus direkt und identifizieren den Client mit `RunlevelAPRSDesktop/0.9.1 (+https://www.runlevel-labs.com/)`. Der Referer ist die tatsächliche Loopback-Adresse `http://127.0.0.1:8080/`. Cache-Header und die erneute Validierung abgelaufener Kacheln verarbeitet der normale HTTP-Cache des Browsers. Verschieben und Zoomen rufen Kacheln für den sichtbaren Ausschnitt ab. Die App bietet keine Hintergrundabfragen, Vorausladung oder Offline-Archive an. [Kachelrichtlinie der OpenStreetMap Foundation](https://operations.osmfoundation.org/policies/tiles/)

Wer den lokalen Monitor manuell in einem gewöhnlichen Browser öffnet, verwendet dessen eigene Kennung. Der im Lizenzbericht dokumentierte Nachweis bezieht sich auf den Windows-App-Modus. [Technischer Nachweis](lizenzbericht-0.9.1.md#öffentlicher-standard-kachelserver)

Die Karte zeigt die verlinkte Quellenangabe auch im Vollbild. Bei der Standardkarte führt der Link zur OpenStreetMap-Seite mit ODbL-Lizenzhinweisen. Ein zweiter Link führt zur Meldung von Kartenfehlern. Kartenkacheln stammen aus einem öffentlichen Dienst mit bestmöglicher Verfügbarkeit. Bei einem Ausfall bleiben APRS-Anzeige, Suche und Stationsdetails bedienbar. [OpenStreetMap Copyright](https://www.openstreetmap.org/copyright)

## Kartengrundlage wechseln

Die optionale Datei `map-provider.json` im [lokalen Einstellungsordner](windows-packaging.md#speicherorte-und-datenverbindungen) legt eine andere HTTPS-Kartengrundlage fest. Nach dem Ändern das Programm neu starten. Für den gewählten Anbieter dessen Kachel-URL, vollständige Quellenangabe und erlaubte Zoomstufe einsetzen.

```json
{
  "tileUrl": "https://tiles.example.org/{z}/{x}/{y}.png",
  "attribution": "© Beispielanbieter und Datenquelle",
  "attributionUrl": "https://example.org/kartenlizenz",
  "maxZoom": 18,
  "reportUrl": "https://example.org/kartenfehler"
}
```

`reportUrl` ist optional. Bei fehlender Datei gilt die Standardkarte. Bei ungültiger Datei zeigt die Karte einen deutschen Hinweis und lässt die Grundkarte frei. Die Anwendung erlaubt den Kacheln nur die konfigurierte HTTPS-Herkunft. Zusatzbedingungen wie Zugangsdaten, Anfragelimits oder weitere Quellenangaben vor der Auswahl anhand der konkreten Nutzungsbedingungen des Anbieters prüfen. Der Anbieter erhält die zur Kartenansicht nötigen Kachelanfragen, einschließlich der IP-Adresse des Browsers und der Kachelkoordinaten.

## Architektur

`GET /api/map` liefert ein lesendes Kartenmodell mit Stationsdaten, Empfangskreisen und der Kachelangabe. Die lokale Desktop-Oberfläche nutzt dasselbe Modell über `GET /api/monitor`. Das Kartenmodul `map-view.js` verarbeitet einzelne Marker anhand stabiler Schlüssel. Nur bei aktiver Verfolgung löst eine neue gültige Position eine Nachführung aus. Der Zoom bleibt dabei gleich. Über `station-sidebar.js` werden Liste und Details mit DOM-Textknoten aktualisiert. Der Ktor-Server bindet an `127.0.0.1`. Ein LAN- oder TV-Dashboard ist eine spätere Erweiterung über die lesende Schnittstelle.

Die Kreise werden aus gültigen positiven `r/`-Regeln im gespeicherten Empfangsfilter abgeleitet. Ungefähre APRS-Positionen und Breiten außerhalb von Web Mercator erscheinen gegebenenfalls in den Details, ohne einen Marker an einem Ersatzpunkt zu erzeugen.

Die Symbolkategorie folgt einer Auswahl eindeutig erkannter Kombinationen aus APRS-Symboltabelle und Symbolzeichen. Objekte und Items werden als eigene Eintragsarten dargestellt. Nicht zugeordnete Symbole fallen unter **Sonstige** und bleiben beim Filtern sichtbar. [APRS-Symboltabellen](https://www.aprs.org/symbols/symbolsX.txt)

## Prüfung

Die JUnit-Tests prüfen die lokalen Leaflet-Dateien, Quellenangabe und Sicherheitsheader, den Anbieterwechsel, die lesende Karten-API, stabile Stationsschlüssel und die Behandlung ungenauer Positionen und zurückgezogener Objekte. Der Browser-Test unter `src/test/browser/map-smoke.cjs` verwendet den lokalen Ktor-Server. Er fängt alle OSM-Kachelanfragen ab und prüft Referer, Markeraktualisierung, Rufzeichensuche, Zentrierung, Vollbild, Textkommentare, Rohpakete und Kachelausfall. Dazu kommen Ortssuche, Verfolgung, Favoriten, Kategorien, Positionsalter und Wiederherstellung des Kartenfensters.

Für den Browser-Test das Programm lokal starten und den Test mit Node und einer vorhandenen Playwright-Installation ausführen.

```powershell
node src/test/browser/map-smoke.cjs
node src/test/browser/desktop-smoke.cjs
node src/test/browser/weather-smoke.cjs
node src/test/browser/station-details-smoke.cjs
node src/test/browser/messages-smoke.cjs
```

`PLAYWRIGHT_MODULE` und `APRS_CHROME` können in der Testumgebung auf eine vorhandene Playwright-Installation und Chrome zeigen. Sie werden für den normalen Start nicht benötigt.

Der Desktop-Test prüft die Navigation per Maus und Tastatur, die gespeicherte Sprache und Schriftgröße, einblendbare Rufzeichen, Entfernungen, die Signatur im Info-Dialog und die Beenden-Bestätigung. Er prüft mehrere Fenstergrößen und echte Chrome-Zoomstufen.

Die Stationsdetail- und Wettertests prüfen die Auswahl per Karte und Liste, das Beibehalten der Auswahl beim Ansichtswechsel und die Darstellung mit und ohne empfangenen Wetterbericht. Die Detailansicht wird in drei Fenstergrößen und mit allen drei Schriftstufen geprüft.

Der Meldungstest prüft den Zähler, Rundmeldungen, Gruppenbulletins, Filter, das Leeren mit Bestätigung und die Klartextdarstellung manipulierter Texte in Deutsch und Englisch.
