package runlevel.aprs.decoder

import kotlin.math.roundToInt

internal object RawWeatherFormats {
    private val ultimeterFields = Regex("(?:[0-9A-Fa-f]{4}|----)+")
    private val ultimeterII = Regex("[0-9A-Fa-f]{13}")

    fun decode(data: String): AprsWeather? = when {
        data.startsWith("!!") -> ultimeter(data.substring(2), packetMode = false)
        data.startsWith("\$ULTW") -> ultimeter(data.substring(5), packetMode = true)
        data.firstOrNull() == '*' || data.firstOrNull() == '#' -> oldUltimeter(data)
        else -> null
    }

    private fun ultimeter(data: String, packetMode: Boolean): AprsWeather? {
        val expected = if (packetMode) 44..52 else 40..48
        if (data.length !in expected || !ultimeterFields.matches(data)) return null
        val fields = data.chunked(4).map { it.toIntOrNull(16) }
        val humidityIndex = if (packetMode) 8 else 6
        val rawTemperature = fields[2]?.toShort()?.toInt()
        val direction = fields[1]?.let { ((it and 0xff) * 360.0 / 256).roundToInt() }
        // Raw rain counters may use different gauge increments without encoding the unit.
        return AprsWeather(
            temperatureCelsius = rawTemperature?.div(10.0)?.let(::fahrenheitToCelsius),
            humidityPercent = fields[humidityIndex]?.takeIf { it in 0..1000 }?.div(10.0),
            pressureHpa = fields[4]?.takeIf { it > 0 }?.div(10.0),
            windDirectionDegrees = direction,
            windSpeedKmh = if (packetMode) fields.getOrNull(12)?.div(10.0)
                else (fields.getOrNull(11) ?: fields[0])?.div(10.0),
            windGustKmh = if (packetMode) fields[0]?.div(10.0) else null,
        )
    }

    private fun oldUltimeter(data: String): AprsWeather? {
        if (!ultimeterII.matches(data.substring(1))) return null
        val speed = data.substring(2, 4).toInt(16)
        return AprsWeather(
            temperatureCelsius = fahrenheitToCelsius(data.substring(4, 6).toInt(16) - 56.0),
            windDirectionDegrees = (data.substring(1, 2).toInt(16) * 22.5).roundToInt(),
            windSpeedKmh = if (data[0] == '#') speed.toDouble() else speed * KM_PER_STATUTE_MILE,
        )
    }
}
