package runlevel.aprs.decoder

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant

class AprsMessageTest {
    private val now = Instant.parse("2026-12-02T13:00:00Z")

    @Test
    fun `fixed-width recipient and optional message number are decoded independently of TOCALL`() {
        val packet = decode(message("dh9ram-5", "Test: mit Doppelpunkt{aB9"))
        assertEquals("DL1ABC-7", packet.source.displayName)
        assertEquals(now, packet.receivedAt)
        assertEquals(PacketType.MESSAGE, packet.type)
        assertEquals(AprsMessage(AprsMessageType.PERSONAL, "DH9RAM-5", "Test: mit Doppelpunkt", "aB9"), packet.message)
        assertEquals(AprsMessage(AprsMessageType.PERSONAL, "DH9RAM", "Ohne Nummer"), decode(message("DH9RAM", "Ohne Nummer")).message)
        val encapsulated = AprsDecoder.decode("IGATE>APRS:}DL1ABC-7>APRS,TCPIP*:${message("DH9RAM", "Dritter")}", now)
        assertEquals("DL1ABC-7", encapsulated?.source?.displayName)
        assertEquals("Dritter", encapsulated?.message?.text)
    }

    @Test
    fun `bulletin and announcement use their addressee identifiers`() {
        assertEquals(AprsMessage(AprsMessageType.BULLETIN, "BLN3", "Ortsrunde", "3"), decode(message("BLN3", "Ortsrunde")).message)
        assertEquals(AprsMessage(AprsMessageType.ANNOUNCEMENT, "BLNQ", "Termin {Samstag}", "Q"),
            decode(message("BLNQ", "Termin {Samstag}")).message)
        assertEquals(AprsMessage(AprsMessageType.BULLETIN, "BLN3WX", "Gruppenbulletin", "3"),
            decode(message("BLN3WX", "Gruppenbulletin")).message)
        assertEquals(AprsMessage(AprsMessageType.BULLETIN, "BLN3LOCAL", "Gruppenbulletin", "3"),
            decode(message("BLN3LOCAL", "Gruppenbulletin")).message)
        assertNull(decode(message("BLNQGRP", "Ungueltige Ankuendigung")).message)
    }

    @Test
    fun `only the three reserved addressees are broadcasts and control messages stay controls`() {
        for (recipient in listOf("ALL", "QST", "CQ")) {
            assertEquals(AprsMessage(AprsMessageType.BROADCAST, recipient, "Ortsrunde", "42"),
                decode(message(recipient.lowercase(), "Ortsrunde{42")).message)
            assertEquals(AprsMessageType.ACK, decode(message(recipient, "ack42")).message?.type)
            assertEquals(AprsMessageType.REJ, decode(message(recipient, "rej42")).message?.type)
        }
        assertEquals(AprsMessageType.PERSONAL, decode(message("CQ-1", "Einzelruf")).message?.type)
    }

    @Test
    fun `status has no recipient or message number and still supplies the original station comment`() {
        val packet = decode(">021258zEmpfang bereit")
        assertEquals(PacketType.STATUS, packet.type)
        assertEquals("Empfang bereit", packet.comment)
        assertEquals(AprsMessage(AprsMessageType.STATUS, null, "Empfang bereit"), packet.message)
        assertEquals("QTH-Info", decode(">IO91SX/- QTH-Info^B7").message?.text)
        assertEquals("Einfacher Status", decode(">Einfacher Status").message?.text)
        assertNull(decode(">IO91SX/-").message)
        assertNull(decode(">022460zZeitfehler").message)
        assertNull(decode(">125859hKein DHM").message)
    }

    @Test
    fun `reply ack separates the original message id from changing acknowledgement data`() {
        for (suffix in listOf("A9}", "A9}bb", "A9}C0")) {
            assertEquals(AprsMessage(AprsMessageType.PERSONAL, "DH9RAM", "Wiederholung", "A9"),
                decode(message("DH9RAM", "Wiederholung{$suffix")).message)
        }
        assertEquals(AprsMessage(AprsMessageType.ACK, "DH9RAM", "", "A9"), decode(message("DH9RAM", "ackA9}bb")).message)
        assertEquals(AprsMessage(AprsMessageType.REJ, "DH9RAM", "", "12345"), decode(message("DH9RAM", "rej12345")).message)
        assertEquals("ack fuer den Test", decode(message("DH9RAM", "ack fuer den Test")).message?.text)
    }

    @Test
    fun `malformed frames and non-text message commands are excluded while printable text stays intact`() {
        for (payload in listOf(
            message("", "Leer"), message("DH9RAM-16", "SSID"), message("DH9RAM", "   "),
            message("DH9RAM", "x".repeat(68)), message("DH9RAM", "Text{ABCDEF"), message("DH9RAM", "Text{1}X"),
            message("DH9RAM", "Text{a b"), message("DH9RAM", "Text|defekt"), message("DH9RAM", "Text\u001b"),
            message("DH9RAM", "ack"), message("DH9RAM", "?APRST"), message("DH9RAM", "PARM.Sensor"),
        )) assertNull(decode(payload).message, payload)
        assertNull(AprsDecoder.decode("DL1ABC-7>APRS::DH9RAM:fehlende Feldlaenge", now))
        val text = "<img src=x onerror='alert(1)'> & ".padEnd(67, 'x')
        assertEquals(text, decode(message("DH9RAM", text)).message?.text)
    }

    private fun message(recipient: String, text: String) = ":${recipient.padEnd(9)}:$text"
    private fun decode(payload: String) = requireNotNull(AprsDecoder.decode("DL1ABC-7>APRS,WIDE1-1:$payload", now))
}
