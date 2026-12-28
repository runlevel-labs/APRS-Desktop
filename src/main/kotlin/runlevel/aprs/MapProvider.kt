package runlevel.aprs

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path

internal data class MapTileProvider(
    val tileUrl: String,
    val attribution: String,
    val attributionUrl: String,
    val maxZoom: Int,
    val reportUrl: String? = null,
) {
    val tileOrigin: String

    init {
        require(tileUrl.length <= 2048 && listOf("{z}", "{x}", "{y}").all(tileUrl::contains))
        require('{' !in tileUrl.substringAfter("://").substringBefore('/').substringBefore('?'))
        val concrete = tileUrl.replace("{z}", "0").replace("{x}", "0").replace("{y}", "0")
        val uri = httpsUrl(concrete)
        tileOrigin = "https://${uri.rawAuthority}"
        require(attribution.isNotBlank() && attribution.length <= 180 && attribution.none(Char::isISOControl))
        httpsUrl(attributionUrl)
        reportUrl?.let(::httpsUrl)
        require(maxZoom in 1..22)

        if (uri.host.equals("tile.openstreetmap.org", ignoreCase = true)) {
            require(tileUrl == OSM_URL && attributionUrl == OSM_ATTRIBUTION_URL && attribution == OSM_ATTRIBUTION)
            require(maxZoom <= 19)
        }
    }

    companion object {
        private const val OSM_URL = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
        private const val OSM_ATTRIBUTION = "© OpenStreetMap-Mitwirkende"
        private const val OSM_ATTRIBUTION_URL = "https://www.openstreetmap.org/copyright"

        val OSM = MapTileProvider(
            tileUrl = OSM_URL,
            attribution = OSM_ATTRIBUTION,
            attributionUrl = OSM_ATTRIBUTION_URL,
            maxZoom = 19,
            reportUrl = "https://www.openstreetmap.org/fixthemap",
        )

        private fun httpsUrl(value: String): URI = URI.create(value).also {
            require(it.scheme == "https" && it.host != null && it.rawUserInfo == null && it.rawFragment == null)
            require(it.port == -1 || it.port in 1..65535)
        }
    }
}

internal data class MapConfiguration(
    val provider: MapTileProvider? = MapTileProvider.OSM,
    val warning: String? = null,
) {
    val contentSecurityPolicy: String get() {
        val source = provider?.tileOrigin?.let { " $it" }.orEmpty()
        return "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:$source; " +
            "connect-src 'self'; form-action 'none'; frame-ancestors 'none'; base-uri 'none'"
    }

    companion object {
        fun load(file: Path): MapConfiguration = try {
            val text = Files.newBufferedReader(file).use { reader ->
                val chars = CharArray(4097)
                val size = reader.readNChars(chars)
                require(size <= 4096)
                String(chars, 0, size)
            }
            val json = Json.parseToJsonElement(text) as? JsonObject ?: throw IllegalArgumentException()
            fun field(name: String): String? {
                val value = json[name] ?: return null
                require(value is JsonPrimitive && value.isString)
                return value.content
            }
            val zoom = json["maxZoom"]?.let {
                require(it is JsonPrimitive && !it.isString)
                requireNotNull(it.intOrNull)
            } ?: 19
            MapConfiguration(MapTileProvider(
                tileUrl = requireNotNull(field("tileUrl")),
                attribution = requireNotNull(field("attribution")),
                attributionUrl = requireNotNull(field("attributionUrl")),
                maxZoom = zoom,
                reportUrl = field("reportUrl"),
            ))
        } catch (_: NoSuchFileException) {
            MapConfiguration()
        } catch (_: IOException) {
            unavailable("Die Datei map-provider.json konnte nicht gelesen werden.")
        } catch (_: IllegalArgumentException) {
            unavailable("Die Datei map-provider.json enthält ungültige Einstellungen.")
        }

        private fun unavailable(message: String) = MapConfiguration(provider = null, warning = message)

        private fun java.io.BufferedReader.readNChars(buffer: CharArray): Int {
            var size = 0
            while (size < buffer.size) {
                val read = read(buffer, size, buffer.size - size)
                if (read < 0) break
                size += read
            }
            return size
        }
    }
}
