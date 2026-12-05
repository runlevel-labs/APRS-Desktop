package runlevel.aprs

import java.math.BigDecimal

internal class ReceptionArea private constructor(
    val latitude: String,
    val longitude: String,
    val radiusKm: Int,
    val placeName: String,
    val postalCode: String,
) {
    val filter: String get() = "r/$latitude/$longitude/$radiusKm"

    companion object {
        private val radii = setOf("25", "50", "100", "250", "500")
        private val decimal = Regex("[+-]?(?:[0-9]{1,3}(?:[.,][0-9]{1,12})?|[.,][0-9]{1,12})")
        private val postal = Regex("[0-9]{4,5}")

        fun parse(latitude: String, longitude: String, radius: String, placeName: String = "", postalCode: String = ""): ReceptionArea? {
            if (latitude.isBlank() && longitude.isBlank() && radius.isBlank()) return null
            require(latitude.isNotBlank() && longitude.isNotBlank() && radius.isNotBlank()) {
                "Für das Empfangsgebiet bitte Breitengrad, Längengrad und Radius angeben."
            }
            require(radius in radii) { "Bitte einen Radius von 25, 50, 100, 250 oder 500 km wählen." }
            val name = placeName.trim()
            val code = postalCode.trim()
            require(name.length <= 160 && name.none(Char::isISOControl) && (code.isEmpty() || postal.matches(code))) {
                "Der ausgewählte Ort ist ungültig. Bitte den Ort erneut suchen oder Koordinaten eingeben."
            }
            return ReceptionArea(
                coordinate(latitude, "Breitengrad", 90),
                coordinate(longitude, "Längengrad", 180),
                radius.toInt(),
                name,
                code,
            )
        }

        private fun coordinate(input: String, name: String, maximum: Int): String {
            val text = input.trim()
            val limit = BigDecimal.valueOf(maximum.toLong())
            val value = text.takeIf(decimal::matches)?.replace(',', '.')?.toBigDecimalOrNull()
            require(value != null && value.abs() <= limit) {
                "$name bitte als Dezimalzahl zwischen -$maximum und $maximum eingeben."
            }
            return value.stripTrailingZeros().toPlainString()
        }
    }
}
