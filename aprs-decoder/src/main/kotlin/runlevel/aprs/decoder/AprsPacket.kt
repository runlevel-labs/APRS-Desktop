package runlevel.aprs.decoder

import java.time.Instant

data class AprsAddress(val callsign: String, val ssid: String?) {
    val displayName: String get() = if (ssid == null) callsign else "$callsign-$ssid"
}

enum class PacketType {
    POSITION, COMPRESSED_POSITION, MIC_E, OBJECT, ITEM, STATUS, MESSAGE, WEATHER, TELEMETRY, QUERY, UNKNOWN,
}

data class NamedReport(val name: String, val active: Boolean)

data class AprsPosition(
    val latitude: Double?,
    val longitude: Double?,
    val symbolTable: Char,
    val symbol: Char,
    val overlay: Char? = null,
    val speedKmh: Double? = null,
    val courseDegrees: Int? = null,
    val altitudeMeters: Double? = null,
    val ambiguousDigits: Int = 0,
)

data class AprsPacket(
    val source: AprsAddress,
    val type: PacketType,
    val receivedAt: Instant,
    val position: AprsPosition? = null,
    val comment: String? = null,
    val namedReport: NamedReport? = null,
    val weather: AprsWeather? = null,
    val message: AprsMessage? = null,
)
