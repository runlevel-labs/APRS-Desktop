# RUNLEVEL LABS Packet Monitor 1.0.0 · Public

**Windows x64 · receive only (RX)**

Follow APRS stations on the map, compare weather reports, read messages and inspect raw packets. The radiosonde view includes flight tracks and telemetry charts. Both the interface and the manuals are available in English and German.

## Installation and first connection

1. Check the SHA-256 digest of the file ending in Windows-x64-Portable.zip against SHA256SUMS. Extract the entire ZIP into a new writable folder.
2. Start RUNLEVEL LABS Packet Monitor.exe. Java is included. You need Edge or Chrome and the [Microsoft Visual C++ v14 runtime for x64](https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist).
3. Select “Reception settings”, enter your own callsign or German DE listener ID, choose a reception area and select “Connect”. The local monitor uses port 8080.

You can select a reception radius of up to 1,000 km. If no radius is set, the monitor still suggests 50 km when you select a location.

## Connections and limitations

The application starts disconnected. Each APRS-IS connection sends an unencrypted login with your callsign, pass -1, the software identifier and an optional filter. A radius filter includes its centre. Public cannot transmit APRS packets, acknowledge messages automatically or broadcast positions. The optional worldwide message monitor opens a separate receive-only connection.

The browser requests map tiles for the visible area. Keep your personal settings and browser profile in the data folder out of shared copies. The manuals use local sample data and schematic maps.

Radiosonde reports come exclusively from the existing regional APRS-IS connection. Direct access to SondeHub is disabled. Neither the interface nor the local API can enable it. Flight tracks and telemetry charts remain available.

## Distribution files

The portable ZIP is accompanied by the English and German manuals, the product SBOM (.cdx.json), the Source, Upstream-Sources and Licenses archives, and SHA256SUMS. Source contains application sources and project build scripts. Upstream-Sources contains the matching Temurin and OpenJDK sources, build materials, vendor SBOM and Public Suffix List. Provide all accompanying archives at the same download location as the application.

Application code is licensed under Apache-2.0. Third-party components and data retain their respective licences. Map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Adapted location data from [GeoNames](https://www.geonames.org/) under CC BY 4.0.
