package runlevel.aprs.decoder

internal const val KM_PER_STATUTE_MILE = 1.609344
internal const val MM_PER_HUNDREDTH_INCH = 0.254

internal fun fahrenheitToCelsius(fahrenheit: Double) = (fahrenheit - 32) * 5 / 9

internal data class WeatherData(val measurements: AprsWeather, val comment: String)

internal object WeatherFormats {
    private val dateTime = Regex("[0-9]{8}")
    private val dirSpeed = Regex("^([0-9]{3}|\\.{3}|_{3}| {3})/([0-9]{3}|\\.{3}|_{3}| {3})")
    private val storm = Regex("^/(?:HC|TS|TD)/")
    private val temperature = Regex("(?:[0-9]{3}|-[0-9]{2})")
    private val fieldWidths = mapOf(
        'c' to 3, 's' to 3, 'g' to 3, 't' to 3, 'r' to 3, 'p' to 3, 'P' to 3,
        'h' to 2, 'b' to 5, 'L' to 3, 'l' to 3, '#' to 3,
    )

    fun positionless(data: String): WeatherData? {
        val timestamp = data.take(8)
        if (!dateTime.matches(timestamp)) return null
        val month = timestamp.substring(0, 2).toInt()
        val day = timestamp.substring(2, 4).toInt()
        val hour = timestamp.substring(4, 6).toInt()
        val minute = timestamp.substring(6, 8).toInt()
        // The protocol stamp omits the year and does not provide a reliable reception time.
        val lastDay = when (month) {
            2 -> 29
            4, 6, 9, 11 -> 30
            in 1..12 -> 31
            else -> return null
        }
        if (day !in 1..lastDay || hour !in 0..23 || minute !in 0..59) return null
        return parseFields(data.substring(8), positionless = true)
    }

    fun plain(data: String): WeatherData? {
        val wind = dirSpeed.find(data) ?: return parseFields(data)
        val tail = data.substring(wind.value.length)
        if (storm.containsMatchIn(tail) || tail.firstOrNull()?.isDigit() == true) return null
        val direction = wind.groupValues[1].toIntOrNull()
        val speed = wind.groupValues[2].toIntOrNull()
        // The chapter 7 DIR/SPD extension uses knots and reserves 000/000 for unknown wind.
        return parseFields(
            tail,
            wind = AprsWeather(
                windDirectionDegrees = direction?.takeIf { it in 1..360 },
                windSpeedKmh = if (direction == 0 && speed == 0) null else speed?.times(KM_PER_NAUTICAL_MILE),
            ),
        )
    }

    fun compressed(data: String, direction: Int?, speedKmh: Double?): WeatherData? =
        parseFields(data, wind = direction?.let { AprsWeather(windDirectionDegrees = it, windSpeedKmh = speedKmh) })

    private fun parseFields(data: String, positionless: Boolean = false, wind: AprsWeather? = null): WeatherData? {
        val fields = mutableMapOf<Char, Int?>()
        var index = 0
        while (index < data.length) {
            val id = data[index]
            if (id == 'c' && !positionless) break
            val width = fieldWidths[id] ?: break
            val end = index + 1 + width
            if (end > data.length || data.getOrNull(end)?.isDigit() == true) break
            val field = data.substring(index + 1, end)
            val missing = field.all { it == '.' || it == ' ' || it == '_' || it == '-' }
            val valid = if (id == 't') temperature.matches(field) else field.all { it in '0'..'9' }
            if (!missing && !valid) break
            if (id !in fields) fields[id] = field.toIntOrNull()
            index = end
        }
        if (fields.isEmpty() && wind == null) return null

        val report = wind ?: AprsWeather()
        return WeatherData(
            report.copy(
                temperatureCelsius = fields['t']?.toDouble()?.let(::fahrenheitToCelsius),
                humidityPercent = fields['h']?.let { if (it == 0) 100.0 else it.toDouble() },
                pressureHpa = fields['b']?.takeIf { it > 0 }?.div(10.0),
                windDirectionDegrees = if (positionless) fields['c']?.takeIf { it in 0..360 } else report.windDirectionDegrees,
                windSpeedKmh = if (positionless) fields['s']?.times(KM_PER_STATUTE_MILE) else report.windSpeedKmh,
                windGustKmh = fields['g']?.times(KM_PER_STATUTE_MILE),
                rainLastHourMm = fields['r']?.times(MM_PER_HUNDREDTH_INCH),
                rainLast24HoursMm = fields['p']?.times(MM_PER_HUNDREDTH_INCH),
                rainSinceMidnightMm = fields['P']?.times(MM_PER_HUNDREDTH_INCH),
            ),
            data.substring(index),
        )
    }
}
