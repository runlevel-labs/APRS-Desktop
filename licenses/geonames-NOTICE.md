# GeoNames-Ortsverzeichnis

Das mitgelieferte Ortsverzeichnis enthält bearbeitete Daten von GeoNames und seinen Beitragenden. Für diese Daten gilt [Creative Commons Namensnennung 4.0 International (CC BY 4.0)](https://creativecommons.org/licenses/by/4.0/). [GeoNames-Datenexport und Nutzungsbedingungen](https://www.geonames.org/export/)

GeoNames stellt die Daten ohne Gewähr bereit. Postleitzahlkoordinaten bezeichnen einen ungefähren Ortsmittelpunkt. Einträge können fehlen, mehrdeutig oder veraltet sein. [Dokumentation der Ortsdaten](https://download.geonames.org/export/dump/readme.txt), [Dokumentation der Postleitzahldaten](https://download.geonames.org/export/zip/readme.txt)

Am 1. Dezember 2026 heruntergeladene Quellen:

| Quelldatei | SHA-256 |
| --- | --- |
| [cities15000.zip](https://download.geonames.org/export/dump/cities15000.zip) | `7FDA1933C74AAD8F26F54875CDE372F03EB30AC89ABF0C30198AB0F7E8D1D8D3` |
| [admin1CodesASCII.txt](https://download.geonames.org/export/dump/admin1CodesASCII.txt) | `2E4867F5397ACB056EA26377601B57AF37CB4C81399770225018E9E439E91AD3` |
| [DE.zip](https://download.geonames.org/export/zip/DE.zip) | `6A5A42EF2D9255854E1BC792DED6F3F6D1147D06CAFA0E522002D6AEEF6364C3` |
| [AT.zip](https://download.geonames.org/export/zip/AT.zip) | `2C307C39C697FB524CC1A603EA0AC6D3F8C3889524423E88CF549FA6A77D0E34` |
| [CH.zip](https://download.geonames.org/export/zip/CH.zip) | `51CBC0EF2DDCD3327FC9E5571020507F59329596E970FB7F8926614E2119D2B8` |

Das Importskript übernimmt Name, ASCII-Name, Länderkennung, Region, Postleitzahl, Breiten- und Längengrad sowie gegebenenfalls Einwohnerzahl. Es löst Regionscodes auf, verwirft ungültige Zeilen, entfernt identische Zeilen, sortiert die Daten und komprimiert sie als TSV mit gzip. Die 80.845 Zeilen werden in das Anwendungs-JAR gepackt.

`geo/places.tsv.gz` hat die SHA-256-Prüfsumme `3CF9EE82E69A3A783EE3E4F1C09708F70499641368D9776FF8C15885269675BE`.
