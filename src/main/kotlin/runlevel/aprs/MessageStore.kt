package runlevel.aprs

import runlevel.aprs.decoder.AprsMessage
import runlevel.aprs.decoder.AprsMessageType
import runlevel.aprs.decoder.AprsPacket
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.HexFormat
import java.util.Locale

internal data class ReceivedMessage(
    val sequence: Long,
    val sender: String,
    val message: AprsMessage,
    val receivedAt: Instant,
)

internal data class MessageInbox(
    val revision: Long,
    val through: Long,
    val unread: Int,
    val entries: List<ReceivedMessage>,
)

internal class MessageStore {
    private data class Fingerprint(
        val sender: String, val recipient: String?, val type: AprsMessageType, val id: String?, val textHash: String,
    )

    private val entries = ArrayDeque<ReceivedMessage>(CAPACITY)
    private val recent = LinkedHashMap<Fingerprint, Instant>(CAPACITY, 0.75f, true)
    private val digest = MessageDigest.getInstance("SHA-256")
    private var callsign = ""
    private var sequence = 0L
    private var readThrough = 0L
    private var revision = 0L

    @Synchronized
    fun switchCallsign(value: String) {
        val next = callsignKey(value)
        if (callsign == next) return
        callsign = next
        entries.clear()
        recent.clear()
        readThrough = sequence
        revision++
    }

    @Synchronized
    fun accept(packet: AprsPacket) {
        val message = packet.message ?: return
        val recipient = message.recipient?.let(::callsignKey)
        when (message.type) {
            AprsMessageType.ACK, AprsMessageType.REJ -> return
            AprsMessageType.PERSONAL -> if (recipient != callsign || callsign.isEmpty()) return
            else -> Unit
        }
        val key = Fingerprint(
            callsignKey(packet.source.displayName), recipient, message.type, message.id,
            HexFormat.of().formatHex(digest.digest(message.text.toByteArray(Charsets.UTF_8))),
        )
        val previous = recent[key]
        recent[key] = if (previous == null || packet.receivedAt > previous) packet.receivedAt else previous
        if (recent.size > MAX_FINGERPRINTS) recent.remove(recent.keys.first())
        val window = when (message.type) {
            AprsMessageType.BULLETIN, AprsMessageType.ANNOUNCEMENT -> BULLETIN_WINDOW
            else -> if (message.id != null) NUMBERED_WINDOW else UNNUMBERED_WINDOW
        }
        if (previous != null && Duration.between(previous, packet.receivedAt) < window) return

        if (entries.size == CAPACITY) entries.removeFirst()
        entries.addLast(ReceivedMessage(++sequence, packet.source.displayName, message, packet.receivedAt))
        revision++
    }

    @Synchronized
    fun markRead(through: Long) {
        val next = through.coerceIn(readThrough, sequence)
        if (readThrough == next) return
        readThrough = next
        revision++
    }

    @Synchronized
    fun clear(through: Long) {
        var changed = false
        while (entries.firstOrNull()?.let { it.sequence <= through } == true) {
            entries.removeFirst()
            changed = true
        }
        if (changed) revision++
    }

    @Synchronized
    fun snapshot() = MessageInbox(revision, sequence, entries.count { it.sequence > readThrough }, entries.reversed())

    private fun callsignKey(value: String) = value.uppercase(Locale.ROOT).removeSuffix("-0")

    companion object {
        const val CAPACITY = 200
        private const val MAX_FINGERPRINTS = 512
        private val UNNUMBERED_WINDOW = Duration.ofSeconds(30)
        private val NUMBERED_WINDOW = Duration.ofMinutes(30)
        private val BULLETIN_WINDOW = Duration.ofDays(1)
    }
}
