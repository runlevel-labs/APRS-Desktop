RUNLEVEL LABS Packet Monitor
Desktop-Leitstelle für APRS-Empfang
https://www.runlevel-labs.com

Start unter Windows 10 oder 11 (x64)

1. Das ZIP vollständig in einen Ordner entpacken. Falls die Microsoft
   Visual C++ v14-Laufzeit (x64) fehlt, direkt bei Microsoft beziehen:
   https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist
2. „RUNLEVEL LABS Packet Monitor.exe“ in diesem Ordner doppelklicken.
3. Microsoft Edge oder Google Chrome öffnet den lokalen Monitor
   http://127.0.0.1:8080/ in einem maximierten App-Fenster.
4. „Empfang einstellen“ wählen, das eigene Rufzeichen oder DE-Kennzeichen
   eingeben und „Verbinden“ wählen.
5. Über „Beenden“ links im Browser die Anwendung vollständig schließen.

Die Java-Laufzeit liegt im Ordner runtime. Bei vorhandener Microsoft
Visual C++ v14-Laufzeit braucht der Start weder eine Java-Installation
noch Gradle oder Administratorrechte.

Einstellungen und Netzwerk

Die Anwendung speichert settings.json im bisherigen Windows-Einstellungsordner
%LOCALAPPDATA%\Runlevel\APRS Desktop, damit vorhandene Einstellungen lesbar
bleiben. Dort kann auch eine optionale map-provider.json gelesen werden.
Darstellung, Kartenausschnitt und Favoriten liegen im Profil des verwendeten
Browsers für http://127.0.0.1:8080. Kartenkacheln können im üblichen Browsercache
liegen. Eigene Kennung, empfangene Rohpakete, Stationen und Meldungen bleiben
im Arbeitsspeicher. Beim Programmstart ist der APRS-Empfang getrennt.

Nach „Verbinden“ verwendet die Anwendung APRS-IS über TCP-Port 14580
mit pass -1 zum reinen Empfang. Der Browser lädt sichtbare Kartenkacheln
vom eingestellten Anbieter, standardmäßig OpenStreetMap. Die Ortssuche
verwendet das mitgelieferte GeoNames-Verzeichnis.

Lizenzen

Projektcode Apache-2.0. Details stehen in LICENSE, NOTICE,
THIRD_PARTY_LICENSES und licenses/. Die Laufzeit hat eigene Hinweise in
runtime/legal/ und licenses/TEMURIN-RUNTIME.md. Der passende Temurin-
Quellcode und die Buildskripte gehören an denselben Bezugsort wie das ZIP.
