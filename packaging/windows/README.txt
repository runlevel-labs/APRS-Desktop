RUNLEVEL LABS Packet Monitor Public 1.0.0
Desktop-Leitstelle für APRS-IS
https://www.runlevel-labs.com

Start unter Windows 10 oder 11 (x64)

1. Das ZIP vollständig in einen neuen, beschreibbaren Ordner entpacken. Falls die Microsoft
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

Die portable Anwendung legt ihre Benutzerdaten im Ordner data neben der EXE an.
Dort liegen die Empfangs- und Stationseinstellungen (settings.json),
eine optionale map-provider.json und das Browserprofil Browser/ mit
Darstellung, Kartenausschnitt, Favoriten und Cache. Rufzeichen und Nachrichten
bleiben im Arbeitsspeicher. Die Public-Ausgabe startet getrennt.

Nach „Verbinden“ verwendet Public auf TCP-Port 14580 nur pass -1. Der Login
mit Rufzeichen und Filtern ist unverschlüsselt. Die eigene Stationsmarkierung
bleibt lokal. Nachrichten werden nur empfangen.
Der Browser lädt sichtbare Kartenausschnitte. Die Ortssuche ist lokal.

English quick start

Extract the entire ZIP to a writable folder and run the EXE. The app
uses Edge or Chrome and requires the Microsoft Visual C++ v14 x64 runtime
linked above. Your new profile starts disconnected. Connect in receive-only
mode with your callsign or listening identifier. All APRS-IS connections use
pass -1. The callsign and filter travel over unencrypted TCP. The station
marker remains local. This edition can only receive APRS messages.

Lizenzen

Projektcode Apache-2.0. Details stehen in LICENSE, NOTICE,
THIRD_PARTY_LICENSES und licenses/. Die Laufzeit hat eigene Hinweise in
runtime/legal/ und licenses/TEMURIN-RUNTIME.md. Der passende Temurin-
Quellcode und die Buildskripte gehören an denselben Bezugsort wie das ZIP.

Die Quellenübersicht in licenses/TEMURIN-RUNTIME.md nennt Archive und
Prüfsummen. Vor öffentlicher Verteilung sind Quellenzugang und offene
Betreiberfragen zu klären. Radiosondendaten kommen ausschließlich über APRS-IS.

For the matching sources and checksums see licenses/TEMURIN-RUNTIME.md.
The runtime has its own license terms. See runtime/legal/ and NOTICE.

Windows portable runtime acknowledgments

This software is based in part on the work of the Independent JPEG Group.
This software is based in part on the work of the FreeType Team.
Portions of this software are copyright © 2026 The FreeType Project (https://freetype.org). All rights reserved.
This product includes software developed by IAIK of Graz University of Technology.

Original terms in the Windows package
  runtime/legal/java.desktop/jpeg.md
  runtime/legal/java.desktop/freetype.md
  runtime/legal/jdk.crypto.cryptoki/pkcs11wrapper.md
