package runlevel.aprs.decoder

/** Measurements in SI-derived units. Null means the report supplied no usable value. */
data class AprsWeather(
    val temperatureCelsius: Double? = null,
    val humidityPercent: Double? = null,
    val pressureHpa: Double? = null,
    val windDirectionDegrees: Int? = null,
    val windSpeedKmh: Double? = null,
    val windGustKmh: Double? = null,
    val rainLastHourMm: Double? = null,
    val rainLast24HoursMm: Double? = null,
    val rainSinceMidnightMm: Double? = null,
)
