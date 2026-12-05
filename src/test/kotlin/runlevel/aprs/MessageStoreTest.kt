package runlevel.aprs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import runlevel.aprs.decoder.AprsDecoder
import java.time.Instant

class MessageStoreTest {
    private val start = Instant.parse("2026-12-02T13:00:00Z")

    @Test
    fun `only the current own callsign including SSID receives personal text`() {
        val store = MessageStore()
        store.switchCallsign("DH9RAM-5")
        store.accept(packet("DH9RAM-5", "Eigen{1", 1))
        store.accept(packet("DH9RAM", "Andere SSID{2", 2))
        store.accept(packet("DH9RAM-6", "Fremd{3", 3))
        store.accept(packet("DH9RAM-5", "ack1", 4))
        store.accept(packet("DH9RAM-5", "rej2", 5))
        store.accept(packet("BLN2", "Bulletin", 6))
        store.accept(packet("BLNA", "Ankuendigung", 7))
        store.accept(frame(">Status", 8))
        assertEquals(listOf("Status", "Ankuendigung", "Bulletin", "Eigen"), store.snapshot().entries.map { it.message.text })
        assertEquals(4, store.snapshot().unread)
        store.switchCallsign("dh9ram-5")
        assertEquals(4, store.snapshot().entries.size)
        val oldSequence = store.snapshot().through
        store.switchCallsign("DH9RAM")
        assertTrue(store.snapshot().entries.isEmpty())
        store.accept(packet("DH9RAM-5", "Alt{5", 9))
        store.accept(packet("DH9RAM-0", "Neu{6", 10))
        store.markRead(oldSequence)
        store.clear(oldSequence)
        assertEquals(listOf("Neu"), store.snapshot().entries.map { it.message.text })
        assertEquals(1, store.snapshot().unread)
    }

    @Test
    fun `path changes and reply ack retries do not duplicate numbered messages`() {
        val store = MessageStore()
        store.switchCallsign("DH9RAM")
        store.accept(packet("DH9RAM", "Text{A9}", 0))
        store.accept(packet("DH9RAM-0", "Text{A9}B2", 3, path = ",WIDE2-1,qAR,IGATE"))
        store.accept(packet("DH9RAM", "Text{A9}C1", 44))
        store.accept(packet("DH9RAM", "Anderer Text{A9}", 45))
        store.accept(packet("DH9RAM", "Text{A9}", 46, sender = "DL2ABC"))
        assertEquals(listOf("DL2ABC", "DL1ABC", "DL1ABC"), store.snapshot().entries.map { it.sender })
        assertEquals(3, store.snapshot().unread)
    }

    @Test
    fun `status without ids can recur and repeated broadcasts are suppressed`() {
        val store = MessageStore()
        store.accept(frame(">021300zStation aktiv", 0))
        store.accept(frame(">021301zStation aktiv", 10))
        store.accept(frame(">021310zStation aktiv", 60))
        store.accept(packet("BLN1", "Termin", 61))
        store.accept(packet("BLN1", "Termin", 600))
        store.accept(packet("BLN1", "Termin aktualisiert", 601))
        assertEquals(listOf("Termin aktualisiert", "Termin", "Station aktiv", "Station aktiv"),
            store.snapshot().entries.map { it.message.text })
    }

    @Test
    fun `bounded inbox evicts oldest messages and actions only apply through the observed sequence`() {
        val store = MessageStore()
        for (i in 1..205) store.accept(frame(">Status $i", i.toLong()))
        val open = store.snapshot()
        assertEquals(200, open.entries.size)
        assertEquals("Status 205", open.entries.first().message.text)
        assertEquals("Status 6", open.entries.last().message.text)
        assertEquals(200, open.unread)

        store.accept(frame(">Status 206", 206))
        store.markRead(open.through)
        assertEquals(1, store.snapshot().unread)
        store.clear(open.through)
        assertEquals("Status 206", store.snapshot().entries.single().message.text)
        val last = store.snapshot()
        store.clear(last.through)
        assertEquals(0, store.snapshot().unread)
        assertTrue(store.snapshot().entries.isEmpty())
        store.accept(frame(">Status 206", 207))
        assertTrue(store.snapshot().entries.isEmpty())
        assertTrue(store.snapshot().revision > last.revision)
    }

    private fun packet(recipient: String, text: String, seconds: Long, sender: String = "DL1ABC", path: String = "") =
        frame(":${recipient.padEnd(9)}:$text", seconds, sender, path)

    private fun frame(payload: String, seconds: Long, sender: String = "DL1ABC", path: String = "") =
        requireNotNull(AprsDecoder.decode("$sender>APRS$path:$payload", start.plusSeconds(seconds)))
}
