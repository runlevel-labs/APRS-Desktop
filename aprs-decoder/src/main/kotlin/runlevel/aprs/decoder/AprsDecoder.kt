package runlevel.aprs.decoder

import java.time.Instant
import java.util.Locale

/** Stateless TNC2 decoder. Receives the local timestamp from the caller. */
object AprsDecoder {
    private val address = Regex("([A-Za-z0-9]{1,6})(?:-([A-Za-z0-9]{1,2}))?")
    private val timestamp = Regex("[0-9]{6}[zh/]")
    private val statusTimestampPrefix = Regex("^[0-9]{6}[zh/]")

    fun decode(raw: String, receivedAt: Instant): AprsPacket? {
        if (raw.length > 512 || '\r' in raw || '\n' in raw) return null
        return decodeFrame(raw, receivedAt, depth = 0)
    }

    private fun decodeFrame(raw: String, receivedAt: Instant, depth: Int): AprsPacket? {
        val sourceEnd = raw.indexOf('>')
        val headerEnd = raw.indexOf(':')
        if (sourceEnd <= 0 || headerEnd <= sourceEnd + 1 || headerEnd == raw.lastIndex) return null
        val match = address.matchEntire(raw.substring(0, sourceEnd)) ?: return null
        val source = AprsAddress(match.groupValues[1].uppercase(Locale.ROOT), match.groups[2]?.value?.uppercase(Locale.ROOT))
        val destination = raw.substring(sourceEnd + 1, headerEnd).substringBefore(',')
        if (!address.matches(destination)) return null
        val data = raw.substring(headerEnd + 1)

        fun positionPacket(report: PositionData, type: PacketType = report.type, named: NamedReport? = null) =
            AprsPacket(source, type, receivedAt, report.position, report.comment, named, report.weather)

        RawWeatherFormats.decode(data)?.let { return AprsPacket(source, PacketType.WEATHER, receivedAt, weather = it) }

        return when (data[0]) {
            '!', '=' -> PositionFormats.decode(data.substring(1))?.let { positionPacket(it) }
            '/', '@' -> {
                if (!hasTimestamp(data, 1)) return null
                PositionFormats.decode(data.substring(8))?.let { positionPacket(it) }
            }
            '`', '\'', '\u001c', '\u001d' ->
                MicE.decode(destination.substringBefore('-').uppercase(Locale.ROOT), data.substring(1))?.let { positionPacket(it) }
            ';' -> {
                if (data.length < 18 || data[10] !in "*-" || !hasTimestamp(data, 11)) return null
                val name = data.substring(1, 10).trimEnd()
                if (name.isBlank() || name.any { it !in ' '..'~' }) return null
                val named = NamedReport(name, data[10] == '*')
                namedPacket(source, PacketType.OBJECT, receivedAt, named, data.substring(18))
            }
            ')' -> {
                val separator = data.indexOfFirst { it == '!' || it == '_' }
                if (separator !in 4..10) return null
                val name = data.substring(1, separator)
                if (name.isBlank() || name.any { it !in ' '..'~' }) return null
                val named = NamedReport(name, data[separator] == '!')
                namedPacket(source, PacketType.ITEM, receivedAt, named, data.substring(separator + 1))
            }
            '}' -> if (depth < 4) decodeFrame(data.substring(1), receivedAt, depth + 1) else null
            '>' -> {
                val timestamped = hasTimestamp(data, 1)
                val text = data.substring(if (timestamped) 8 else 1)
                val validStatusTime = if (timestamped) data[7] == 'z' else !statusTimestampPrefix.containsMatchIn(text)
                AprsPacket(source, PacketType.STATUS, receivedAt, comment = text.trim().ifEmpty { null },
                    message = if (validStatusTime) MessageFormats.status(text, timestamped) else null)
            }
            ':' -> if (data.getOrNull(10) == ':') {
                AprsPacket(source, PacketType.MESSAGE, receivedAt, message = MessageFormats.addressed(data))
            } else null
            '_' -> {
                val weather = WeatherFormats.positionless(data.substring(1))
                AprsPacket(source, PacketType.WEATHER, receivedAt, weather = weather?.measurements)
            }
            'T' -> AprsPacket(source, if (data.startsWith("T#")) PacketType.TELEMETRY else PacketType.UNKNOWN, receivedAt)
            '?' -> AprsPacket(source, PacketType.QUERY, receivedAt)
            else -> AprsPacket(source, PacketType.UNKNOWN, receivedAt)
        }
    }

    private fun namedPacket(source: AprsAddress, type: PacketType, receivedAt: Instant, named: NamedReport, data: String): AprsPacket? {
        val report = PositionFormats.decode(data)
        if (named.active && report == null) return null
        return AprsPacket(source, type, receivedAt, report?.position, report?.comment, named, report?.weather)
    }

    private fun hasTimestamp(data: String, offset: Int): Boolean {
        if (data.length < offset + 7) return false
        val field = data.substring(offset, offset + 7)
        if (!timestamp.matches(field)) return false
        val first = field.substring(0, 2).toInt()
        val second = field.substring(2, 4).toInt()
        val third = field.substring(4, 6).toInt()
        return if (field.last() == 'h') first in 0..23 && second in 0..59 && third in 0..59
        else first in 1..31 && second in 0..23 && third in 0..59
    }
}
