package runlevel.aprs.decoder

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import kotlin.random.Random

class AprsDecoderTest {
    private val receivedAt = Instant.parse("2026-11-30T12:34:56Z")

    @Test
    fun `uncompressed APRS reference packet with SSID movement altitude and text`() {
        val packet = decode("N0CALL-9>APRS,WIDE1-1:@092345z4903.50N/07201.75W>088/036/A=001234Unterwegs")
        val position = requireNotNull(packet.position)
        assertEquals(AprsAddress("N0CALL", "9"), packet.source)
        assertEquals(PacketType.POSITION, packet.type)
        assertEquals(receivedAt, packet.receivedAt)
        assertEquals(49.058333333, position.latitude!!, 1e-8)
        assertEquals(-72.029166667, position.longitude!!, 1e-8)
        assertEquals('>', position.symbol)
        assertEquals('/', position.symbolTable)
        assertEquals(88, position.courseDegrees)
        assertEquals(66.672, position.speedKmh!!, 1e-6)
        assertEquals(376.1232, position.altitudeMeters!!, 1e-6)
        assertEquals("Unterwegs", packet.comment)
    }

    @Test
    fun `uncompressed south and east with alternate table and below sea level`() {
        val packet = decode("N0CALL>APRS:!3351.30S301209.00E>/A=-00042Hafen")
        val position = requireNotNull(packet.position)
        assertEquals(-33.855, position.latitude!!, 1e-8)
        assertEquals(12.15, position.longitude!!, 1e-8)
        assertEquals('\\', position.symbolTable)
        assertEquals('3', position.overlay)
        assertEquals(-12.8016, position.altitudeMeters!!, 1e-6)
        assertNull(position.speedKmh)
        assertNull(position.courseDegrees)
        assertNull(packet.source.ssid)
    }

    @Test
    fun `compressed RMC position and explicit movement from chapter 9`() {
        val packet = decode("N0CALL>APRS:=/5L!!<*e7>7P[Komprimiert")
        val position = requireNotNull(packet.position)
        assertEquals(PacketType.COMPRESSED_POSITION, packet.type)
        assertEquals(49.5, position.latitude!!, 0.00001)
        assertEquals(-72.75, position.longitude!!, 0.00001)
        assertEquals(88, position.courseDegrees)
        assertEquals(67.1, position.speedKmh!!, 0.2)
        assertNull(position.altitudeMeters)
        assertEquals("Komprimiert", packet.comment)
    }

    @Test
    fun `compressed GGA carries altitude while range and filler fields carry no measured movement`() {
        val position = requireNotNull(decode("N0CALL>APRS:!d5L!!<*e7>S]1Berg").position)
        assertEquals(3049.2, position.altitudeMeters!!, 1.0)
        assertEquals('\\', position.symbolTable)
        assertEquals('3', position.overlay)
        assertNull(position.speedKmh)
        assertNull(position.courseDegrees)
        for (extension in listOf("{?!", " sT")) {
            val noMotion = requireNotNull(decode("N0CALL>APRS:!/5L!!<*e7>$extension").position)
            assertNull(noMotion.speedKmh)
            assertNull(noMotion.courseDegrees)
            assertNull(noMotion.altitudeMeters)
        }
    }

    @Test
    fun `Mic E north west position includes course speed device prefix and altitude`() {
        val packet = decode("N0CALL-7>T4SQPT,WIDE1-1:`(_n\"FOj/]\"4T}Fahrt")
        val position = requireNotNull(packet.position)
        assertEquals(PacketType.MIC_E, packet.type)
        assertEquals(44.517333333, position.latitude!!, 1e-8)
        assertEquals(-112.130333333, position.longitude!!, 1e-8)
        assertEquals(118.528, position.speedKmh!!, 1e-6)
        assertEquals(251, position.courseDegrees)
        assertEquals(61.0, position.altitudeMeters!!)
        assertEquals('j', position.symbol)
        assertEquals("Fahrt", packet.comment)
    }

    @Test
    fun `Mic E decodes binary bytes longitude wrap speed wrap and course wrap`() {
        val position = requireNotNull(decode("N0CALL>4900P0:'{X\u001cm4s>/").position)
        assertEquals(-49.0, position.latitude!!)
        assertEquals(5.0, position.longitude!!)
        assertEquals(22.224, position.speedKmh!!, 1e-6)
        assertEquals(87, position.courseDegrees)
    }

    @Test
    fun `object and item names are separate from originating station and support retirement`() {
        val objectPacket = decode("N0CALL-1>APRS:;RELAIS   *092345z4903.50N/07201.75WrObjekt")
        assertEquals(PacketType.OBJECT, objectPacket.type)
        assertEquals(NamedReport("RELAIS", true), objectPacket.namedReport)
        assertEquals("N0CALL-1", objectPacket.source.displayName)
        assertEquals("Objekt", objectPacket.comment)
        val item = decode("N0CALL>APRS:)MOBIL!\\5L!!<*e79 sT")
        assertEquals(PacketType.ITEM, item.type)
        assertEquals(NamedReport("MOBIL", true), item.namedReport)
        assertEquals(-72.75, item.position!!.longitude!!, 0.00001)
        assertFalse(decode("N0CALL>APRS:;RELAIS   -092345z").namedReport!!.active)
        assertFalse(decode("N0CALL>APRS:)MOBIL_").namedReport!!.active)
    }

    @Test
    fun `ambiguous coordinates and the APRS null position never yield exact values`() {
        val ambiguous = requireNotNull(decode("N0CALL>APRS:!4903.  N/07201.  W>Unscharf").position)
        val micE = requireNotNull(decode("N0CALL>T4SQZZ:`(_n\"FOj/").position)
        for (position in listOf(ambiguous, micE)) {
            assertEquals(2, position.ambiguousDigits)
            assertNull(position.latitude)
            assertNull(position.longitude)
        }
        val nullPosition = requireNotNull(decode("N0CALL>APRS:!0000.00N\\00000.00W.").position)
        assertNull(nullPosition.latitude)
        assertNull(nullPosition.longitude)
        val zero = requireNotNull(decode("N0CALL>APRS:!0000.00N/00000.00W-000/000").position)
        assertEquals(0.0, zero.latitude!!)
        assertTrue(zero.longitude == 0.0)
        assertNull(zero.speedKmh)
        assertNull(zero.courseDegrees)
    }

    @Test
    fun `known nonposition packets and encapsulated source are classified without fabricating data`() {
        val status = decode("IGATE>APRS:}N0CALL-3>APRS:>092345zEmpfang bereit")
        assertEquals("N0CALL-3", status.source.displayName)
        assertEquals(PacketType.STATUS, status.type)
        assertEquals("Empfang bereit", status.comment)
        assertNull(status.position)
        val unknown = decode("N0CALL>APRS:{neuer Pakettyp")
        assertEquals(PacketType.UNKNOWN, unknown.type)
        assertNull(unknown.position)
    }

    @Test
    fun `wind measurements in APRS weather position reports are not station motion`() {
        val plain = decode("N0CALL>APRS:!4903.50N/07201.75W_088/036g050t040")
        val compressed = decode("N0CALL>APRS:!/5L!!<*e7_7P[g050t040")
        for (packet in listOf(plain, compressed)) {
            assertEquals('_', packet.position?.symbol)
            assertNull(packet.position?.courseDegrees)
            assertNull(packet.position?.speedKmh)
        }
    }

    @Test
    fun `broken coordinates truncated frames and inconsistent ambiguity are rejected`() {
        for (raw in listOf(
            "", "# APRS-IS", "N0CALL>APRS:", "N0CALL>APRS:!4903.50N/", "N0CALL>APRS:!/5L!!<*e7>",
            "N0CALL>APRS:!9163.00N/07201.75W>", "N0CALL>APRS:!4903. N/07201.  W>",
            "N0CALL>APRS:!4903.5 N/07201.  W>", "N0CALL>APRS:@992345z4903.50N/07201.75W>",
            "N0CALL>APRS:;KURZ*092345z4903.50N/07201.75W>", "N0CALL>T4SQPT:`123",
            "N0CALL>T4SAQT:`(_n\"FOj/",
        )) {
            assertNull(AprsDecoder.decode(raw, receivedAt), raw)
        }
    }

    @Test
    fun `random truncated and non ASCII payloads return safely`() {
        val random = Random(21)
        repeat(5_000) {
            val kind = "!@=/'`;)_>"[random.nextInt(10)]
            val data = buildString {
                repeat(random.nextInt(70)) { append(random.nextInt(256).toChar()) }
            }
            val answer = AprsDecoder.decode("N0CALL>T4SQPT:$kind$data", receivedAt)
            if (answer != null) assertNotNull(answer.source.callsign)
        }
    }

    private fun decode(raw: String) = requireNotNull(AprsDecoder.decode(raw, receivedAt)) { raw }
}
