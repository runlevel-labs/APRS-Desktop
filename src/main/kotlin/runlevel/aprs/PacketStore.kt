package runlevel.aprs

import java.time.Instant

internal data class ReceivedPacket(val receivedAt: Instant, val raw: String, val receivedTick: Long = System.nanoTime())

internal data class PacketSnapshot(val packets: List<ReceivedPacket>, val packetsLastMinute: Long)

internal class PacketStore(private val monotonicMillis: () -> Long = {
    System.nanoTime() / 1_000_000
}) {
    private data class Arrival(val millis: Long, var count: Long = 1)

    private val packets = ArrayDeque<ReceivedPacket>(CAPACITY)
    private val arrivals = ArrayDeque<Arrival>()
    private var recentCount = 0L

    @Synchronized
    fun add(raw: String): ReceivedPacket {
        val now = monotonicMillis()
        expireArrivals(now)
        val latest = arrivals.lastOrNull()
        if (latest?.millis == now) latest.count++ else arrivals.addLast(Arrival(now))
        recentCount++
        val packet = ReceivedPacket(Instant.now(), raw)
        addTechnical(packet)
        return packet
    }

    @Synchronized
    fun addTechnical(packet: ReceivedPacket) {
        if (packets.size == CAPACITY) packets.removeFirst()
        packets.addLast(packet)
    }

    @Synchronized
    fun snapshot(): List<ReceivedPacket> = packets.reversed()

    @Synchronized
    fun monitorSnapshot(): PacketSnapshot {
        expireArrivals(monotonicMillis())
        return PacketSnapshot(packets.reversed(), recentCount)
    }

    private fun expireArrivals(now: Long) {
        while (arrivals.isNotEmpty() && now - arrivals.first().millis >= 60_000) {
            recentCount -= arrivals.removeFirst().count
        }
    }

    companion object {
        const val CAPACITY = 200
    }
}
