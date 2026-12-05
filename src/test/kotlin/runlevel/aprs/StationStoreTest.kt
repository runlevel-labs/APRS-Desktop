package runlevel.aprs

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import runlevel.aprs.decoder.PacketType
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class StationStoreTest {
    private val first = Instant.parse("2026-11-30T12:00:00Z")

    @Test
    fun `same station is updated in reception order and retains the time of its last position`() {
        val stations = StationStore()
        stations.accept(packet("N0CALL-3>APRS:!4903.50N/07201.75W>088/036Unterwegs", 0))
        stations.accept(packet("N0CALL-3>APRS:>Empfang bereit", 3))
        stations.accept(packet("N0CALL-3>APRS:>Verspätet", 1))
        val status = stations.snapshot().single()
        assertEquals(first.plusSeconds(3), status.receivedAt)
        assertEquals(first, status.positionReceivedAt)
        assertEquals(PacketType.STATUS, status.type)
        assertEquals(88, status.position!!.courseDegrees)
        assertEquals("Empfang bereit", status.comment)

        stations.accept(packet("N0CALL-3>APRS:!4903.  N/07201.  W>Unscharf", 4))
        val newPosition = stations.snapshot().single()
        assertNull(newPosition.position!!.latitude)
        assertNull(newPosition.position.courseDegrees)
        assertEquals(first.plusSeconds(4), newPosition.positionReceivedAt)
    }

    @Test
    fun `objects and items have distinct case-sensitive identities and obsolete updates cannot resurrect a kill`() {
        val stations = StationStore()
        stations.accept(packet("N0CALL>APRS:!4903.50N/07201.75W>", 0))
        stations.accept(packet("N0CALL>APRS:;MOBIL    *092345z4903.50N/07201.75Wr", 1))
        stations.accept(packet("N0CALL>APRS:)MOBIL!4903.50N/07201.75Wr", 2))
        stations.accept(packet("N0CALL>APRS:)Mobil!4903.50N/07201.75Wr", 2))
        stations.accept(packet("OTHER>APRS:;MOBIL    *092345z4903.50N/07201.75Wr", 3))
        assertEquals("OTHER", stations.snapshot().first { it.type == PacketType.OBJECT }.source.callsign)
        stations.accept(packet("OTHER>APRS:;MOBIL    -092345z", 5))
        stations.accept(packet("N0CALL>APRS:;MOBIL    *092345z4903.50N/07201.75Wr", 4))
        stations.accept(packet("N0CALL>APRS:)MOBIL_", 6))
        assertEquals(listOf("Mobil", null), stations.snapshot().map(StationRecord::name))
    }

    @Test
    fun `latest weather is replaced as a report and has its own reception timestamp`() {
        val stations = StationStore()
        stations.accept(packet("N0CALL>APRS:!4903.50N/07201.75W_220/004g005t032h00b10132", 0))
        stations.accept(packet("N0CALL>APRS:>Status", 1))
        val afterStatus = stations.snapshot().single()
        assertEquals(first, afterStatus.positionReceivedAt)
        assertEquals(first, afterStatus.weather?.receivedAt)
        assertEquals(100.0, afterStatus.weather?.measurements?.humidityPercent)

        stations.accept(packet("N0CALL>APRS:_12021000c...s...g...t...P012", 3))
        stations.accept(packet("N0CALL>APRS:_12021000c090s010g015t032h99", 2))
        val updated = stations.snapshot().single()
        assertEquals(first, updated.positionReceivedAt)
        assertEquals(first.plusSeconds(3), updated.weather?.receivedAt)
        assertNull(updated.weather?.measurements?.humidityPercent)
        assertNull(updated.position?.speedKmh)
        val json = stationSnapshot(updated).getValue("weather").jsonObject
        assertEquals(first.plusSeconds(3).toString(), json.getValue("receivedAt").jsonPrimitive.content)
        assertEquals(JsonNull, json.getValue("temperatureCelsius"))
        assertEquals(3.048, json.getValue("rainSinceMidnightMm").jsonPrimitive.double, 1e-6)
    }

    @Test
    fun `concurrent decoding updates and snapshots remain bounded and sorted`() {
        val stations = StationStore()
        Executors.newFixedThreadPool(4).use { pool ->
            val tasks = (0..3).map { worker ->
                pool.submit {
                    for (index in 1..220) {
                        val sequence = worker * 220 + index
                        stations.accept(packet("T$sequence>APRS:>Test", sequence.toLong()))
                        val snapshot = stations.snapshot()
                        assertTrue(snapshot.size <= StationStore.CAPACITY)
                        assertTrue(snapshot.zipWithNext().all { (left, right) -> left.receivedAt >= right.receivedAt })
                    }
                }
            }
            tasks.forEach { it.get(10, TimeUnit.SECONDS) }
        }
        assertEquals(StationStore.CAPACITY, stations.snapshot().size)
        assertEquals("T880", stations.snapshot().first().source.callsign)
        assertEquals("T381", stations.snapshot().last().source.callsign)
    }

    private fun packet(raw: String, seconds: Long) = ReceivedPacket(first.plusSeconds(seconds), raw)
}
