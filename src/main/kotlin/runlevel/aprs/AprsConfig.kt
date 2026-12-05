package runlevel.aprs

import java.util.Locale

internal const val APP_CLIENT_VERSION = "0.9.1"

internal class AprsConfig(
    callsign: String = "",
    watch: String = "",
    filter: String = "",
    val host: String = "euro.aprs2.net",
    val port: Int = 14580,
    val area: ReceptionArea? = null,
) {
    val callsign = normalizeCallsign(callsign, OWN_CALLSIGN, OWN_CALLSIGN_ERROR).removeSuffix("-0")
    val watch = normalizeCallsign(watch, TARGET_CALLSIGN, TARGET_CALLSIGN_ERROR)
    val customFilter = filter.trim()
    val filter: String
    val loginLine: String?
    val endpoint: String get() = "$host:$port"

    init {
        require(filter.all { it in ' '..'~' }) { "Der zusätzliche Filter enthält ungültige Zeichen." }
        require(this.watch.isEmpty() || customFilter.isEmpty()) {
            "Bitte entweder ein Zielrufzeichen oder einen zusätzlichen Filter eingeben."
        }
        require(customFilter.isEmpty() || customFilter.split(Regex(" +")).all { FILTER_RULE.matches(it) }) {
            "Die Filterregel ist ungültig. Eine Regel für einen Umkreis ist zum Beispiel r/51.51/7.46/100."
        }
        val additional = if (this.watch.isNotEmpty()) "b/${this.watch}" else customFilter
        this.filter = listOfNotNull(area?.filter, additional.takeIf { it.isNotEmpty() }).joinToString(" ")
        val login = "user ${this.callsign} pass -1 vers RunlevelAPRSDesktop $APP_CLIENT_VERSION"
        val line = if (this.filter.isEmpty()) login else "$login filter ${this.filter}"
        require(line.length <= 510) { "Die Filterregel ist zu lang." }
        loginLine = line.takeIf { this.callsign.isNotEmpty() }
    }

    companion object {
        private val OWN_CALLSIGN = Regex("[A-Za-z0-9]{3,6}(?:-(?:[0-9]|1[0-5]))?")
        private val TARGET_CALLSIGN = Regex("[A-Za-z0-9]{1,6}(?:-(?:[0-9]|1[0-5]))?")
        private const val OWN_CALLSIGN_ERROR =
            "Eigenes Rufzeichen oder DE-Kennzeichen bitte mit drei bis sechs Buchstaben oder Ziffern eingeben. Ein Zusatz von -0 bis -15 ist möglich."
        private const val TARGET_CALLSIGN_ERROR =
            "Zielrufzeichen bitte mit bis zu sechs Buchstaben oder Ziffern eingeben. Ein Zusatz von -0 bis -15 ist möglich."
        private val FILTER_RULE = Regex("-?(?:[A-Za-z]|os)/[!-~]+")

        fun fromEnvironment(env: Map<String, String> = System.getenv()) = AprsConfig(
            watch = env["APRS_WATCH"].orEmpty(),
            filter = env["APRS_FILTER"].orEmpty(),
        )

        private fun normalizeCallsign(value: String, pattern: Regex, error: String): String {
            val trimmed = value.trim(' ')
            require(trimmed.isEmpty() || pattern.matches(trimmed)) { error }
            return trimmed.uppercase(Locale.ROOT)
        }
    }
}
