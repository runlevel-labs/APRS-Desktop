package runlevel.aprs

import runlevel.aprs.decoder.AprsAddress
import runlevel.aprs.decoder.AprsDecoder
import runlevel.aprs.decoder.AprsPacket
import runlevel.aprs.decoder.AprsPosition
import runlevel.aprs.decoder.AprsWeather
import runlevel.aprs.decoder.PacketType
import java.time.Instant

internal data class WeatherObservation(val measurements: AprsWeather, val receivedAt: Instant)

internal data class StationRecord(
    val source: AprsAddress,
    val name: String?,
    val type: PacketType,
    val receivedAt: Instant,
    val position: AprsPosition?,
    val positionReceivedAt: Instant?,
    val comment: String?,
    val weather: WeatherObservation?,
)

internal class StationStore {
    private data class Key(val namedType: PacketType?, val name: String)
    private data class Entry(val receivedAt: Instant, val record: StationRecord?)
    private val entries = mutableMapOf<Key, Entry>()

    fun accept(packet: ReceivedPacket): AprsPacket? =
        AprsDecoder.decode(packet.raw, packet.receivedAt)?.also(::update)

    @Synchronized
    internal fun update(packet: AprsPacket) {
        if (packet.type == PacketType.UNKNOWN) return
        val named = packet.namedReport
        val key = if (named != null) Key(packet.type, named.name)
        else Key(null, packet.source.displayName.removeSuffix("-0"))
        val previous = entries[key]
        if (previous != null && previous.receivedAt > packet.receivedAt) return

        if (named?.active == false) {
            entries[key] = Entry(packet.receivedAt, null)
        } else {
            val before = previous?.record
            val hasPosition = packet.position != null
            val record = StationRecord(
                source = packet.source,
                name = named?.name,
                type = packet.type,
                receivedAt = packet.receivedAt,
                position = packet.position ?: before?.position,
                positionReceivedAt = if (hasPosition) packet.receivedAt else before?.positionReceivedAt,
                comment = if (hasPosition) packet.comment else packet.comment ?: before?.comment,
                weather = packet.weather?.let { WeatherObservation(it, packet.receivedAt) }
                    ?: before?.weather.takeIf { named == null || before?.source == packet.source },
            )
            entries[key] = Entry(packet.receivedAt, record)
        }
        if (entries.size > CAPACITY) {
            entries.remove(entries.minBy { it.value.receivedAt }.key)
        }
    }

    @Synchronized
    fun snapshot(): List<StationRecord> =
        entries.values.mapNotNull(Entry::record).sortedByDescending(StationRecord::receivedAt)

    companion object {
        const val CAPACITY = 500
    }
}
