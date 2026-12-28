package runlevel.aprs.decoder

enum class AprsMessageType {
    PERSONAL, BROADCAST, BULLETIN, ANNOUNCEMENT, STATUS, ACK, REJ;

    val isReceipt: Boolean get() = this == ACK || this == REJ
}

data class AprsMessage(
    val type: AprsMessageType,
    val recipient: String?,
    val text: String,
    val id: String? = null,
    val wireId: String? = id,
    val replyAcknowledgement: String? = null,
)
