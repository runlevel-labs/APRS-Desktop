package runlevel.aprs

internal enum class AprsLoginState { NOT_SENT, SENT, RECEIVE_ONLY, REJECTED }
internal enum class AprsFilterState { NOT_SENT, DEFAULT, REQUESTED, CONFIRMED, REJECTED }
internal enum class AprsFailure { DNS, CONNECT, LOGIN_TIMEOUT, READ_TIMEOUT, LOGIN, INTERRUPTED }

internal data class AprsConnectionError(val endpoint: String, val cause: AprsFailure)

internal data class AprsDiagnostics(
    val target: AprsTarget? = null,
    val lastError: AprsConnectionError? = null,
    val tcpConnected: Boolean = false,
    val remoteEndpoint: String? = null,
    val serverName: String? = null,
    val loginState: AprsLoginState = AprsLoginState.NOT_SENT,
    val loginLine: String? = null,
    val loginResponse: String? = null,
    val requestedFilter: String? = null,
    val activeFilter: String? = null,
    val filterState: AprsFilterState = AprsFilterState.NOT_SENT,
    val receivedBytes: Long = 0,
    val receivedPackets: Long = 0,
    val currentConnectionPackets: Long = 0,
    val lastServerResponse: String? = null,
    val reconnectAttempts: Long = 0,
) {
    fun withServerResponse(line: String): AprsDiagnostics {
        val result = copy(lastServerResponse = line)
        if (FILTER_ERROR.containsMatchIn(line)) {
            return result.copy(filterState = AprsFilterState.REJECTED, activeFilter = null)
        }
        val active = FILTER_ACTIVE.find(line)?.groupValues?.get(1)?.trim()
        return if (active == null) result else result.copy(filterState = AprsFilterState.CONFIRMED, activeFilter = active)
    }

    companion object {
        private val FILTER_ACTIVE =
            Regex("""(?:^#\s*|[",]\s*)filter\s+([^"]+?)\s+active\.?\s*$""", RegexOption.IGNORE_CASE)
        private val FILTER_ERROR = Regex(
            """^#\s*(?:Parse errors? on filter spec:|No user-specified filters on this port|Filter parse error\b)""",
            RegexOption.IGNORE_CASE,
        )
    }
}
