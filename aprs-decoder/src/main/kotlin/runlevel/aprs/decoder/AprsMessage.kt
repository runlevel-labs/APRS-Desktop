package runlevel.aprs.decoder

enum class AprsMessageType { PERSONAL, BROADCAST, BULLETIN, ANNOUNCEMENT, STATUS, ACK, REJ }

data class AprsMessage(
    val type: AprsMessageType,
    val recipient: String?,
    val text: String,
    val id: String? = null,
)
