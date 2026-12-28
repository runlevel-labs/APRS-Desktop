package runlevel.aprs

import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.zip.GZIPInputStream

internal data class Place(
    val name: String,
    val country: String,
    val region: String,
    val postalCode: String?,
    val latitude: Double,
    val longitude: Double,
)

internal class PlaceCatalog private constructor(private val entries: List<Entry>) {
    private data class Entry(val place: Place, val names: Set<String>, val population: Long)
    private data class Match(val entry: Entry, val rank: Int)

    fun search(query: String): List<Place> {
        val trimmed = query.trim()
        require(trimmed.length in 2..80 && trimmed.none(Char::isISOControl)) {
            "Bitte einen Ort oder eine Postleitzahl mit 2 bis 80 Zeichen eingeben."
        }
        val postal = POSTAL.matchEntire(trimmed.uppercase(Locale.ROOT))
        if (postal != null) {
            val country = postal.groups[1]?.value
            return entries.asSequence().map(Entry::place)
                .filter { it.postalCode == postal.groupValues[2] && (country == null || it.country == country) }
                .distinctBy { Triple(it.name, it.country, it.region) }
                .take(LIMIT).toList()
        }

        val key = placeKey(trimmed)
        if (key.length < 2) return emptyList()
        val words = key.split(' ')
        return entries.asSequence().mapNotNull { entry ->
            val rank = when {
                key in entry.names -> 0
                entry.names.any { it.startsWith("$key ") } -> 1
                entry.names.any { it.startsWith(key) } -> 2
                words.size > 1 && entry.names.any { name -> words.all { it in name } } -> 3
                else -> return@mapNotNull null
            }
            Match(entry, rank)
        }.sortedWith(compareBy<Match> { it.rank }
            .thenBy { it.entry.place.country !in LOCAL_COUNTRIES }
            .thenByDescending { it.entry.population }
            .thenBy { it.entry.place.name })
            .map { it.entry.place }
            .distinctBy { Triple(placeKey(it.name), it.country, placeKey(it.region)) }
            .take(LIMIT).toList()
    }

    companion object {
        private const val LIMIT = 12
        private val POSTAL = Regex("(?:(DE|AT|CH)[ -]?)?([0-9]{4,5})")
        private val LOCAL_COUNTRIES = setOf("DE", "AT", "CH")
        private val MARKS = Regex("\\p{M}+")
        private val WORD_BREAKS = Regex("[^\\p{L}\\p{N}]+")
        private val UMLAUTS = mapOf("ä" to "ae", "ö" to "oe", "ü" to "ue")
        val bundled: PlaceCatalog by lazy { load() }

        private fun placeKey(source: String) = Normalizer.normalize(source.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(MARKS, "").replace("ß", "ss").replace(WORD_BREAKS, " ").trim()

        private fun searchKeys(source: String): Set<String> {
            var german = source.lowercase(Locale.ROOT)
            for ((letter, spelling) in UMLAUTS) german = german.replace(letter, spelling)
            return setOf(placeKey(source), placeKey(german))
        }

        private fun load(): PlaceCatalog {
            val source = PlaceCatalog::class.java.getResourceAsStream("/geo/places.tsv.gz")
                ?: throw IOException("Lokales Ortsverzeichnis fehlt.")
            val entries = source.use { stream ->
                GZIPInputStream(stream).bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.mapNotNull { line ->
                        val fields = line.split('\t', limit = 8)
                        if (fields.size != 8) return@mapNotNull null
                        val latitude = fields[5].toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return@mapNotNull null
                        val longitude = fields[6].toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return@mapNotNull null
                        val place = Place(fields[0], fields[2], fields[3], fields[4].ifEmpty { null }, latitude, longitude)
                        Entry(place, searchKeys(place.name) + searchKeys(fields[1]), fields[7].toLongOrNull() ?: 0)
                    }.toList()
                }
            }
            if (entries.isEmpty()) throw IOException("Lokales Ortsverzeichnis ist leer.")
            return PlaceCatalog(entries)
        }
    }
}
