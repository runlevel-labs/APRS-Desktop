package runlevel.aprs.decoder

import kotlin.math.pow

internal const val KM_PER_NAUTICAL_MILE = 1.852
private const val METERS_PER_FOOT = 0.3048

internal data class PositionData(
    val type: PacketType,
    val position: AprsPosition,
    val comment: String?,
    val weather: AprsWeather? = null,
)

internal object PositionFormats {
    private val latitude = Regex("([0-9]{2})([0-9 ]{2})\\.([0-9 ]{2})([NS])")
    private val longitude = Regex("([0-9]{3})([0-9 ]{2})\\.([0-9 ]{2})([EW])")
    private val movement = Regex("^([0-9]{3}|\\.{3}|_{3}| {3})/([0-9]{3}|\\.{3}|_{3}| {3})")
    private val altitude = Regex("/A=([0-9]{6}|-[0-9]{5})(?![0-9])")
    // A data extension may begin a position comment. Its numbers are not movement or altitude.
    private val fixedExtension = Regex("^(?:(?:PHG|DFS)[0-9][0-;][0-9]{2}|RNG[0-9]{4})")

    fun decode(data: String): PositionData? = when (data.firstOrNull()) {
        null -> null
        in '0'..'9' -> decodePlain(data)
        else -> decodeCompressed(data)
    }

    private fun decodePlain(data: String): PositionData? {
        if (data.length < 19) return null
        val north = latitude.matchEntire(data.substring(0, 8)) ?: return null
        val east = longitude.matchEntire(data.substring(9, 18)) ?: return null
        val (table, overlay) = symbolTable(data[8]) ?: return null
        val symbol = data[18].takeIf(::isSymbol) ?: return null
        val northDigits = north.groupValues[2] + north.groupValues[3]
        val eastDigits = east.groupValues[2] + east.groupValues[3]
        val ambiguous = ambiguity(northDigits) ?: return null
        val lonAmbiguity = ambiguity(eastDigits) ?: return null
        if (lonAmbiguity != 0 && lonAmbiguity != ambiguous) return null
        val lat = coordinate(north.groupValues[1].toInt(), northDigits, 90, north.groupValues[4] == "S") ?: return null
        val lon = coordinate(east.groupValues[1].toInt(), eastDigits, 180, east.groupValues[4] == "W") ?: return null

        var tail = data.substring(19)
        var course: Int? = null
        var speed: Double? = null
        val motion = movement.find(tail)
        if (motion != null && symbol != '_' && !(table == '\\' && symbol == 'l')) {
            val c = motion.groupValues[1].toIntOrNull()
            val s = motion.groupValues[2].toIntOrNull()
            course = c?.takeIf { it in 1..360 }
            if (c != 0 || s != 0) speed = s?.times(KM_PER_NAUTICAL_MILE)
            tail = tail.substring(7)
        } else if (fixedExtension.containsMatchIn(tail)) {
            tail = tail.substring(7)
        }

        val exact = ambiguous == 0 && !isNullPosition(lat, lon, table, symbol)
        val weather = if (symbol == '_') WeatherFormats.plain(tail) else null
        val (meters, comment) = commentAltitude(weather?.comment ?: tail)
        return PositionData(
            PacketType.POSITION,
            AprsPosition(lat.takeIf { exact }, lon.takeIf { exact }, table, symbol, overlay, speed, course, meters, ambiguous),
            comment,
            weather?.measurements,
        )
    }

    private fun decodeCompressed(data: String): PositionData? {
        if (data.length < 13) return null
        val (table, overlay) = symbolTable(data[0], compressed = true) ?: return null
        val north = base91(data.substring(1, 5)) ?: return null
        val east = base91(data.substring(5, 9)) ?: return null
        val lat = 90 - north / 380926.0
        val lon = -180 + east / 190463.0
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        val symbol = data[9].takeIf(::isSymbol) ?: return null
        var speed: Double? = null
        var course: Int? = null
        var meters: Double? = null
        if (data[10] != ' ') {
            val c = base91(data.substring(10, 11)) ?: return null
            val s = base91(data.substring(11, 12)) ?: return null
            val type = base91(data.substring(12, 13)) ?: return null
            if (type and 0x18 == 0x10) {
                meters = 1.002.pow(c * 91 + s) * METERS_PER_FOOT
            } else if (c < 90 && s < 90) {
                course = c * 4
                speed = (1.08.pow(s) - 1) * KM_PER_NAUTICAL_MILE
            }
        }
        val tail = data.substring(13)
        val isWeather = symbol == '_'
        val weather = if (isWeather) WeatherFormats.compressed(tail, course, speed) else null
        val (commentMeters, comment) = commentAltitude(weather?.comment ?: tail)
        val exact = !isNullPosition(lat, lon, table, symbol)
        return PositionData(
            PacketType.COMPRESSED_POSITION,
            AprsPosition(
                lat.takeIf { exact }, lon.takeIf { exact }, table, symbol, overlay,
                speed.takeUnless { isWeather }, course.takeUnless { isWeather }, commentMeters ?: meters,
            ),
            comment,
            weather?.measurements,
        )
    }

    fun commentAltitude(text: String): Pair<Double?, String?> {
        val match = altitude.find(text) ?: return null to text.trim().ifEmpty { null }
        return match.groupValues[1].toInt() * METERS_PER_FOOT to text.removeRange(match.range).trim().ifEmpty { null }
    }
}

internal fun base91(text: String): Int? {
    var value = 0
    for (char in text) {
        if (char !in '!'..'{') return null
        value = value * 91 + (char - '!')
    }
    return value
}

internal fun symbolTable(value: Char, compressed: Boolean = false): Pair<Char, Char?>? = when (value) {
    '/', '\\' -> value to null
    in 'A'..'Z' -> '\\' to value
    in '0'..'9' -> if (!compressed) '\\' to value else null
    in 'a'..'j' -> if (compressed) '\\' to ('0' + (value - 'a')) else null
    else -> null
}

internal fun isSymbol(value: Char) = value in '!'..'~'

internal fun ambiguity(digits: String): Int? {
    val count = digits.length - digits.trimEnd(' ').length
    return count.takeIf { digits.dropLast(count).all { it in '0'..'9' } }
}

internal fun coordinate(degrees: Int, digits: String, maximum: Int, negative: Boolean): Double? {
    val minutes = digits.replace(' ', '0').toInt() / 100.0
    if (degrees > maximum || minutes >= 60 || (degrees == maximum && minutes != 0.0)) return null
    return (degrees + minutes / 60) * if (negative) -1 else 1
}

internal fun isNullPosition(lat: Double, lon: Double, table: Char, symbol: Char) =
    lat == 0.0 && lon == 0.0 && table == '\\' && symbol == '.'
