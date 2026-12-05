package runlevel.aprs

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant

class MapCheck {
    @TempDir
    lateinit var profile: Path

    @Test
    fun `local map assets and publicly attributable tile configuration are served under the active CSP`() {
        withMapServer { get, _ ->
            val home = get("/")
            assertEquals(200, home.statusCode())
            assertTrue(home.body().contains("/vendor/leaflet/leaflet.js"))
            assertTrue(home.body().contains("/vendor/leaflet/leaflet.css"))
            assertTrue(home.body().contains("rel=\"icon\" href=\"/branding/runlevel-labs-logo.png\" type=\"image/png\""))
            assertTrue(home.headers().firstValue("Content-Security-Policy").orElseThrow().contains("https://tile.openstreetmap.org"))
            assertEquals("strict-origin-when-cross-origin", home.headers().firstValue("Referrer-Policy").orElseThrow())
            for (resource in listOf(
                "/vendor/leaflet/leaflet.js", "/vendor/leaflet/leaflet.css", "/vendor/leaflet/LICENSE",
                "/map-view.js", "/station-sidebar.js", "/symbols/station.svg", "/symbols/aircraft.svg",
                "/branding/runlevel-labs-logo.png",
            )) {
                assertEquals(200, get(resource).statusCode(), resource)
            }
            val map = get("/api/map").json()
            val tiles = map.getValue("map").jsonObject.getValue("tiles").jsonObject
            assertEquals("https://tile.openstreetmap.org/{z}/{x}/{y}.png", tiles.getValue("url").jsonPrimitive.content)
            assertEquals("© OpenStreetMap-Mitwirkende", tiles.getValue("attribution").jsonPrimitive.content)
            assertEquals("https://www.openstreetmap.org/copyright", tiles.getValue("attributionUrl").jsonPrimitive.content)
            assertEquals(setOf("map", "stations"), map.keys)
        }
    }

    @Test
    fun `provider file selects a distinct HTTPS origin and invalid providers disable tiles only`() {
        val file = profile.resolve("map-provider.json")
        val custom = """
            {"tileUrl":"https://tiles.example.test/tiles/{z}/{x}/{y}.png","attribution":"© Test",
             "attributionUrl":"https://maps.example.test/license","maxZoom":17}
        """.trimIndent()
        Files.writeString(file, custom)
        val config = MapConfiguration.load(file)
        assertEquals(17, config.provider?.maxZoom)
        withMapServer(map = config) { get, _ ->
            val policy = get("/").headers().firstValue("Content-Security-Policy").orElseThrow()
            assertTrue(policy.contains("https://tiles.example.test"))
            assertFalse(policy.contains("https://tile.openstreetmap.org"))
        }
        for (invalid in listOf(
            "{",
            custom.replace("https://tiles", "http://tiles"),
            custom.replace("tiles.example", "{z}.example"),
            custom.replace("/tiles/{z}/{x}/{y}.png", "/tiles/{z}/{x}/bad.png"),
            custom.replace("17", "30"),
            custom.replace("tiles.example.test/tiles", "tile.openstreetmap.org"),
        )) {
            Files.writeString(file, invalid)
            val invalidConfig = MapConfiguration.load(file)
            assertNull(invalidConfig.provider)
            assertTrue(invalidConfig.warning.orEmpty().contains("map-provider.json"))
        }
        withMapServer(map = MapConfiguration.load(file)) { get, _ ->
            val response = get("/api/map").json().getValue("map").jsonObject
            assertFalse(response.containsKey("tiles"))
            assertTrue(response.getValue("warning").jsonPrimitive.content.contains("map-provider.json"))
        }
    }

    @Test
    fun `map view keeps one identity for updated positions and withholds ambiguous or unprojectable markers`() {
        val config = AprsConfig(area = ReceptionArea.parse("51.51", "7.46", "50"), filter = "r/-33/151/250 -r/0/0/25 r/90/0/50")
        withMapServer(defaults = config) { get, connection ->
            val base = Instant.parse("2026-11-30T12:00:00Z")
            fun packet(raw: String, second: Long) = connection.stations.accept(ReceivedPacket(base.plusSeconds(second), raw))
            packet("DL1XYZ-9>APRS:!5130.60N/00727.60E>088/036<img src=x onerror=alert(1)>", 0)
            packet("DB0RVR>APRS:!9000.00N/00000.00E#", 1)
            packet("DO1ABC>APRS:!5130.  N/00727.  E>", 2)
            packet("DN1AAA>APRS:;RELAIS   *092345z5130.60N/00727.60Er", 3)
            val first = get("/api/map").json()
            val areas = first.getValue("map").jsonObject.getValue("areas").jsonArray
            assertEquals(2, areas.size)
            assertEquals(50.0, areas.first().jsonObject.getValue("radiusKm").jsonPrimitive.double)
            val initial = first.getValue("stations").jsonArray.map { it.jsonObject }
            fun entry(key: String) = requireNotNull(initial.find { it.getValue("key").jsonPrimitive.content == key })
            assertTrue(entry("station:DL1XYZ-9").getValue("mappable").jsonPrimitive.boolean)
            assertEquals("<img src=x onerror=alert(1)>", entry("station:DL1XYZ-9").getValue("comment").jsonPrimitive.content)
            assertFalse(entry("station:DB0RVR").getValue("mappable").jsonPrimitive.boolean)
            assertFalse(entry("station:DO1ABC").getValue("mappable").jsonPrimitive.boolean)
            assertTrue(entry("object:RELAIS").getValue("mappable").jsonPrimitive.boolean)

            packet("DL1XYZ-9>APRS:!5200.00N/00727.60E>Aktualisiert", 4)
            packet("DN1AAA>APRS:;RELAIS   -092345z", 5)
            val changed = get("/api/map").json().getValue("stations").jsonArray.map { it.jsonObject }
            val station = changed.single { it.getValue("key").jsonPrimitive.content == "station:DL1XYZ-9" }
            assertEquals(52.0, station.getValue("latitude").jsonPrimitive.double)
            assertEquals(base.plusSeconds(4).toString(), station.getValue("positionReceivedAt").jsonPrimitive.content)
            assertFalse(changed.any { it.getValue("key").jsonPrimitive.content == "object:RELAIS" })
        }
    }

    private fun withMapServer(
        defaults: AprsConfig = AprsConfig(),
        map: MapConfiguration = MapConfiguration(),
        run: ((String) -> HttpResponse<String>, ConnectionManager) -> Unit,
    ) {
        val packets = PacketStore()
        ConnectionManager(defaults, SettingsStore(profile.resolve("settings.json")), packets).use { connection ->
            val server = createMonitorServer(connection, packets, port = 0, map = map).start()
            try {
                val port = runBlocking { server.engine.resolvedConnectors().single().port }
                HttpClient.newHttpClient().use { client ->
                    run({ path ->
                        client.send(
                            HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).timeout(Duration.ofSeconds(5)).build(),
                            HttpResponse.BodyHandlers.ofString(),
                        )
                    }, connection)
                }
            } finally {
                server.stop(0, 1000)
            }
        }
    }

    private fun HttpResponse<String>.json() = Json.parseToJsonElement(body()).jsonObject.also {
        assertEquals(200, statusCode())
    }
}
