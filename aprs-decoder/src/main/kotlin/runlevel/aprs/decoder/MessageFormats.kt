package runlevel.aprs.decoder

import java.util.Locale

internal object MessageFormats {
    private val personalAddress = Regex("[A-Z0-9]{1,6}(?:-(?:[0-9]|1[0-5]))?")
    private val messageId = Regex("[A-Za-z0-9]{1,5}")
    private val replyAckId = Regex("([A-Za-z0-9]{2})\\}([A-Za-z0-9]{2})?")
    private val acknowledgement = Regex("(ack|rej)([A-Za-z0-9}]{1,5})", RegexOption.IGNORE_CASE)
    private val bulletinAddress = Regex("BLN(?:[0-9][A-Z0-9-]{0,5}|[A-Z])")
    private val broadcastAddresses = setOf("ALL", "QST", "CQ")
    private val telemetry = listOf("PARM.", "UNIT.", "EQNS.", "BITS.")
    private val statusLocator = Regex("^[A-R]{2}[0-9]{2}(?:[A-X]{2})?[/\\\\A-Z0-9][!-~](?: |$)", RegexOption.IGNORE_CASE)
    private val beamPower = Regex("\\^[0-9A-Z][1-9:;<=>?@A-K]$")

    fun addressed(data: String): AprsMessage? {
        if (data.getOrNull(10) != ':') return null
        val recipient = data.substring(1, 10).trimEnd(' ').uppercase(Locale.ROOT)
        val body = data.substring(11)
        if (bulletinAddress.matches(recipient)) {
            if (!validText(body, 67)) return null
            val id = recipient[3]
            val type = if (id in '0'..'9') AprsMessageType.BULLETIN else AprsMessageType.ANNOUNCEMENT
            return AprsMessage(type, recipient, body, id.toString())
        }
        if (!personalAddress.matches(recipient)) return null
        acknowledgement.matchEntire(body)?.let { ack ->
            val id = parseId(ack.groupValues[2]) ?: return null
            val type = if (ack.groupValues[1].equals("ack", ignoreCase = true)) AprsMessageType.ACK else AprsMessageType.REJ
            return AprsMessage(type, recipient, "", id, wireId = ack.groupValues[2])
        }
        if (isControlText(body)) return null

        val separator = body.indexOf('{')
        val text = if (separator < 0) body else body.substring(0, separator)
        if (!validText(text, 67)) return null
        val wireId = if (separator < 0) null else body.substring(separator + 1)
        val id = wireId?.let { parseId(it) ?: return null }
        val type = if (recipient in broadcastAddresses) AprsMessageType.BROADCAST else AprsMessageType.PERSONAL
        val reply = wireId?.let(replyAckId::matchEntire)?.groups?.get(2)?.value
        return AprsMessage(type, recipient, text, id, wireId, reply)
    }

    fun status(body: String, timestamped: Boolean): AprsMessage? {
        if (!validText(body, if (timestamped) 55 else 62)) return null
        val locator = if (timestamped) null else statusLocator.find(body)
        val text = body.drop(locator?.value?.length ?: 0).replace(beamPower, "").trim()
        return text.takeIf(String::isNotEmpty)?.let { AprsMessage(AprsMessageType.STATUS, null, it) }
    }

    private fun parseId(value: String): String? =
        value.takeIf(messageId::matches) ?: replyAckId.matchEntire(value)?.groupValues?.get(1)

    fun isStationAddress(address: String) = personalAddress.matches(address)

    fun isIndividualAddress(address: String) =
        isStationAddress(address) && address !in broadcastAddresses && !bulletinAddress.matches(address)

    fun isMessageId(id: String) = messageId.matches(id)

    fun acknowledgedId(wireId: String): String? = parseId(wireId)

    fun isPersonalText(text: String) = validText(text, 67) && '{' !in text &&
        !acknowledgement.matches(text) && !isControlText(text)

    private fun isControlText(text: String) = text.equals("ack", ignoreCase = true) ||
        text.equals("rej", ignoreCase = true) || text.startsWith('?') || telemetry.any(text::startsWith)

    private fun validText(text: String, limit: Int): Boolean =
        text.length <= limit && text.isNotBlank() && text.all { it in ' '..'~' && it != '|' && it != '~' }
}
