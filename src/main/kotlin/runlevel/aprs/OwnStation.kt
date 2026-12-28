package runlevel.aprs

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Local display settings kept separate from reception, station reports and APRS-IS login. */
internal data class OwnStation(
    val visible: Boolean,
    val latitude: String,
    val longitude: String,
    val symbol: String,
    val comment: String,
) {
    fun snapshot() = buildJsonObject {
        put("visible", visible)
        put("latitude", latitude)
        put("longitude", longitude)
        put("symbol", symbol)
        put("comment", comment)
    }

    companion object {
        private val symbols = setOf("station", "vehicle", "portable", "weather", "computer")
        private val fields = setOf("visible", "latitude", "longitude", "symbol", "comment")
        private const val INVALID = "Die Einstellungen für die eigene Station sind ungültig."

        fun parse(text: String): OwnStation = parse(try {
            Json.parseToJsonElement(text) as? JsonObject ?: throw IllegalArgumentException(INVALID)
        } catch (_: SerializationException) {
            throw IllegalArgumentException(INVALID)
        })

        fun parse(value: JsonObject): OwnStation {
            require(value.keys == fields) { INVALID }
            fun read(key: String): String {
                val entry = value[key]
                require(entry is JsonPrimitive && entry.isString) { INVALID }
                return entry.content
            }
            val visible = when (value["visible"]) {
                JsonPrimitive(true) -> true
                JsonPrimitive(false) -> false
                else -> throw IllegalArgumentException(INVALID)
            }
            val symbol = read("symbol")
            require(symbol in symbols) { INVALID }
            val comment = read("comment")
            require(comment.length <= 120 && comment.none(Char::isISOControl)) { "Der Stationskommentar ist ungültig oder zu lang." }
            return OwnStation(visible, decimalCoordinate(read("latitude"), "Breitengrad", 90),
                decimalCoordinate(read("longitude"), "Längengrad", 180), symbol, comment.trim())
        }
    }
}
