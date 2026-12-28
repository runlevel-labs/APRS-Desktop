package runlevel.aprs.decoder

internal object MicE {
    fun decode(destination: String, data: String): PositionData? {
        if (destination.length != 6 || data.length < 8) return null
        if (destination.takeLast(3).any { it !in '0'..'9' && it != 'L' && it !in 'P'..'Z' }) return null
        val digits = buildString {
            for (char in destination) {
                append(when (char) {
                    in '0'..'9' -> char
                    in 'A'..'J' -> '0' + (char - 'A')
                    in 'P'..'Y' -> '0' + (char - 'P')
                    'K', 'L', 'Z' -> ' '
                    else -> return null
                })
            }
        }
        if (' ' in digits.take(2)) return null
        val ambiguous = ambiguity(digits.substring(2)) ?: return null
        val lat = coordinate(digits.take(2).toInt(), digits.substring(2), 90, destination[3] < 'P') ?: return null
        val fields = data.take(6).map { it.code - 28 }
        if (fields.any { it !in 0..99 }) return null
        val longitude = fields[0] + if (destination[4] >= 'P') 100 else 0
        val degrees = when (longitude) {
            in 180..189 -> longitude - 80
            in 190..199 -> longitude - 190
            else -> longitude
        }
        val minutes = fields[1] % 60
        val lon = (degrees + (minutes + fields[2] / 100.0) / 60) * if (destination[5] >= 'P') -1 else 1
        val rawSpeed = fields[3] * 10 + fields[4] / 10
        val rawCourse = (fields[4] % 10) * 100 + fields[5]
        val symbol = data[6].takeIf(::isSymbol) ?: return null
        val (table, overlay) = symbolTable(data[7]) ?: return null
        val speed = if (rawSpeed >= 800) rawSpeed - 800 else rawSpeed
        val course = if (rawCourse >= 400) rawCourse - 400 else rawCourse
        if (lon !in -180.0..180.0 || speed !in 0..799 || course !in 0..360) return null

        var tail = data.substring(8)
        if (tail.firstOrNull() in devicePrefixes) tail = tail.substring(1)
        val encodedAltitude = if (tail.getOrNull(3) == '}') base91(tail.substring(0, 3)) else null
        if (encodedAltitude != null) tail = tail.substring(4)
        val (commentMeters, comment) = PositionFormats.commentAltitude(tail)
        val exact = ambiguous == 0 && !isNullPosition(lat, lon, table, symbol)
        return PositionData(
            PacketType.MIC_E,
            AprsPosition(
                lat.takeIf { exact }, lon.takeIf { exact }, table, symbol, overlay,
                speed * KM_PER_NAUTICAL_MILE, course.takeIf { it != 0 },
                encodedAltitude?.minus(10_000)?.toDouble() ?: commentMeters, ambiguous,
            ),
            comment,
        )
    }

    private val devicePrefixes = setOf(' ', '>', ']', '`', '\'')
}
