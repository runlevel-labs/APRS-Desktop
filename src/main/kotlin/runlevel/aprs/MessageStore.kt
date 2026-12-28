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
    val unread: Boolean,
    val foreign: Boolean = false,
    val ownOutgoing: Boolean = false,
)

internal data class MessageInbox(
    val revision: Long,
    val through: Long,
    val unread: Int,
    val entries: List<ReceivedMessage>,
)

internal class MessageStore {
    data class Fingerprint(
        val sender: String, val recipient: String?, val type: AprsMessageType, val id: String?, val textHash: String,
    )

    private data class ReceptionTime(val wall: Instant, val tick: Long?) {
        fun since(earlier: ReceptionTime): Duration =
            if (tick != null && earlier.tick != null) Duration.ofNanos(tick - earlier.tick)
            else Duration.between(earlier.wall, wall)
    }

    private val entries = ArrayDeque<ReceivedMessage>(CAPACITY)
    private val recent = LinkedHashMap<Fingerprint, ReceptionTime>(CAPACITY, 0.75f, true)
    private val digest = MessageDigest.getInstance("SHA-256")
    private var callsign = ""
    private var sequence = 0L
    private var revision = 0L

    @Synchronized
    fun switchCallsign(value: String) {
        val next = callsignKey(value)
        if (callsign == next) return
        callsign = next
        entries.clear()
        recent.clear()
        revision++
    }

    @Synchronized
    fun accept(packet: AprsPacket, worldwide: Boolean = false, receivedTick: Long? = null) {
        val message = packet.message ?: return
        val recipient = message.recipient?.let(::callsignKey)
        val sender = callsignKey(packet.source.displayName)
        if (message.type.isReceipt) return
        val received = ReceptionTime(packet.receivedAt, receivedTick)
        val forMe = message.type == AprsMessageType.PERSONAL && recipient == callsign
        val otherPersonal = message.type == AprsMessageType.PERSONAL && !forMe
        val ownOutgoing = otherPersonal && sender == callsign
        if (!worldwide && otherPersonal) return
        val key = Fingerprint(
            sender, recipient, message.type, message.id,
            HexFormat.of().formatHex(digest.digest(message.text.toByteArray(Charsets.UTF_8))),
        )
        recent.entries.removeAll { (fingerprint, firstSeen) ->
            received.since(firstSeen) >= duplicateWindow(fingerprint.type, fingerprint.id)
        }
        if (recent[key] != null) return

        append(ReceivedMessage(
            ++sequence, packet.source.displayName, message, packet.receivedAt,
            unread = forMe, foreign = otherPersonal && !ownOutgoing, ownOutgoing = ownOutgoing,
        ))
        recent[key] = received
        if (recent.size > MAX_FINGERPRINTS) recent.remove(recent.keys.first())
    }

    private fun append(entry: ReceivedMessage) {
        if (entries.size == CAPACITY) entries.removeFirst()
        entries.addLast(entry)
        revision++
    }

    @Synchronized
    fun clearWorldwideOnly() {
        val removed = entries.removeAll { it.foreign || it.ownOutgoing }
        recent.keys.removeAll { it.type == AprsMessageType.PERSONAL && it.recipient != callsign }
        if (removed) revision++
    }

    @Synchronized
    fun markRead(through: Long, sequences: Set<Long>? = null) {
        var changed = false
        for (index in entries.indices) {
            val entry = entries[index]
            if (entry.unread && entry.sequence <= through && (sequences == null || entry.sequence in sequences)) {
                entries[index] = entry.copy(unread = false)
                changed = true
            }
        }
        if (changed) revision++
    }

    @Synchronized
    fun clear(through: Long) {
        if (entries.removeAll { it.sequence <= through }) revision++
    }

    @Synchronized
    fun snapshot(): MessageInbox {
        return MessageInbox(revision, sequence, entries.count { it.unread }, entries.reversed())
    }

    private fun callsignKey(value: String) = value.uppercase(Locale.ROOT).removeSuffix("-0")

    private fun duplicateWindow(type: AprsMessageType, id: String?): Duration = when (type) {
        AprsMessageType.BULLETIN, AprsMessageType.ANNOUNCEMENT -> BULLETIN_WINDOW
        else -> if (id != null) NUMBERED_WINDOW else UNNUMBERED_WINDOW
    }

    companion object {
        const val CAPACITY = 200
        private const val MAX_FINGERPRINTS = 512
        private val UNNUMBERED_WINDOW = Duration.ofSeconds(30)
        private val NUMBERED_WINDOW = Duration.ofMinutes(30)
        private val BULLETIN_WINDOW = Duration.ofDays(1)
    }
}
