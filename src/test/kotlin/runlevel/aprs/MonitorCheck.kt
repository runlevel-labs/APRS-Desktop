package runlevel.aprs

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

class MonitorCheck {
    @TempDir
    lateinit var settingsDirectory: Path

    @Test
    fun `messages from the single RX socket are readable locally without any outbound acknowledgement`() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { upstream ->
            upstream.soTimeout = 5000
            val packets = PacketStore()
            val config = AprsConfig(host = upstream.inetAddress.hostAddress, port = upstream.localPort)
            withMonitor(config, settingsStore(), packets) { base ->
                HttpClient.newHttpClient().use { client ->
                    val session = client.getJson(base, "/api/monitor").getValue("sessionId").jsonPrimitive.content
                    assertEquals(403, client.action(base, "messages/clear?through=0", origin = "http://localhost", session = session).statusCode())
                    assertEquals(409, client.action(base, "messages/read?through=0", session = "expired").statusCode())
                    assertEquals(400, client.action(base, "messages/read?through=-1", session = session).statusCode())
                    val configRequest = """{"callsign":"de1swl-5","customFilter":"r/48.43/13.33/100","passcode":"12345"}"""
                    assertEquals(200, client.action(base, "connect", configRequest).statusCode())
                    assertEquals(409, client.action(base, "connect", configRequest).statusCode())
                    upstream.accept().use { peer ->
                        peer.soTimeout = 5000
                        val output = peer.getOutputStream()
                        output.write("# TEST\r\n".toByteArray())
                        val reader = peer.getInputStream().bufferedReader()
                        assertEquals("user DE1SWL-5 pass -1 vers RunlevelAPRSDesktop 0.9.1 filter r/48.43/13.33/100", reader.readLine())
                        val text = "<img src=x onerror=alert(1)>"
                        fun message(recipient: String, payload: String, path: String = "") =
                            "DL1ABC>APRS$path::${recipient.padEnd(9)}:$payload"
                        val lines = listOf(
                            "# logresp DE1SWL-5 unverified, server TEST",
                            message("DE1SWL-5", "$text{A1}"),
                            message("DE1SWL-5", "$text{A1}B2", ",WIDE2-1"),
                            message("DE1SWL", "Fremde Nachricht{F1"),
                            message("DE1SWL-5", "ackA1"),
                            message("DE1SWL-5", "rejA0"),
                            message("ALL", "An alle{B1"),
                            message("QST", "Oeffentliche Meldung"),
                            message("CQ", "Funkruf"),
                            message("CQ-1", "Fremder Einzelruf"),
                            message("BLN3WX", "Gruppe WX"),
                            message("BLN3NEWS", "Gruppe NEWS"),
                            message("BLN3", "Ortsrunde"),
                            message("BLNA", "Ankuendigung"),
                            "DL1ABC>APRS:>Empfang bereit",
                        )
                        output.write(lines.joinToString("\r\n", postfix = "\r\n").toByteArray())
                        fun inbox() = client.getJson(base, "/api/monitor").getValue("messageInbox").jsonObject
                        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                        var before = inbox()
                        while (before.getValue("unread").jsonPrimitive.int < 9 && System.nanoTime() < deadline) {
                            Thread.sleep(20)
                            before = inbox()
                        }
                        assertEquals(9, before.getValue("unread").jsonPrimitive.int)
                        val entries = before.getValue("entries").jsonArray.map { it.jsonObject }
                        assertEquals(
                            listOf("STATUS", "ANNOUNCEMENT", "BULLETIN", "BULLETIN", "BULLETIN",
                                "BROADCAST", "BROADCAST", "BROADCAST", "PERSONAL"),
                            entries.map { it.getValue("type").jsonPrimitive.content },
                        )
                        assertEquals(text, entries.last().getValue("text").jsonPrimitive.content)
                        assertEquals("DE1SWL-5", entries.last().getValue("recipient").jsonPrimitive.content)
                        assertEquals("A1", entries.last().getValue("id").jsonPrimitive.content)
                        assertEquals(lines.size - 1, packets.snapshot().size)
                        assertEquals("RECEIVE_ONLY", client.getJson(base, "/api/monitor")
                            .getValue("diagnostics").jsonObject.getValue("loginState").jsonPrimitive.content)
                        val response = client.send(HttpRequest.newBuilder(URI("$base/api/monitor")).build(),
                            HttpResponse.BodyHandlers.discarding())
                        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElse(""))
                        assertEquals(404, client.action(base, "messages/send", """{"text":"Test"}""", session = session).statusCode())
                        val stored = Files.readString(settingsDirectory.resolve("settings.json"))
                        assertEquals(setOf("watch", "customFilter", "latitude", "longitude", "radiusKm", "placeName", "postalCode"),
                            Json.parseToJsonElement(stored).jsonObject.keys)

                        val through = before.getValue("through").jsonPrimitive.content
                        assertEquals(200, client.action(base, "messages/read?through=$through", session = session).statusCode())
                        assertEquals(0, inbox().getValue("unread").jsonPrimitive.int)
                        peer.soTimeout = 250
                        assertThrows(SocketTimeoutException::class.java) { reader.readLine() }
                        assertEquals(200, client.action(base, "messages/clear?through=$through", session = session).statusCode())
                        assertTrue(inbox().getValue("entries").jsonArray.isEmpty())
                        assertEquals(200, client.action(base, "disconnect").statusCode())
                        assertNull(reader.readLine())
                        upstream.soTimeout = 250
                        assertThrows(SocketTimeoutException::class.java) { upstream.accept().close() }
                    }
                }
            }
        }
    }

    @Test
    fun `quitting requires same origin and current session and closes APRS and HTTP listeners`() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { upstream ->
            upstream.soTimeout = 5000
            val packets = PacketStore()
            val config = AprsConfig(host = upstream.inetAddress.hostAddress, port = upstream.localPort)
            ConnectionManager(config, settingsStore(), packets).use { connection ->
                val server = createMonitorServer(connection, packets, port = 0).start()
                try {
                    val connector = runBlocking { server.engine.resolvedConnectors().single() }
                    val base = "http://127.0.0.1:${connector.port}"
                    HttpClient.newHttpClient().use { client ->
                        assertEquals(403, client.action(base, "quit", origin = "http://localhost", session = connection.sessionId).statusCode())
                        assertEquals(409, client.action(base, "quit").statusCode())
                        assertEquals(409, client.action(base, "quit", session = "expired").statusCode())
                        assertEquals("DISCONNECTED", client.getJson(base, "/api/monitor").getValue("status").jsonPrimitive.content)
                        assertEquals(200, client.action(base, "connect", """{"callsign":"DH9RAM"}""").statusCode())
                        upstream.accept().use { peer ->
                            peer.soTimeout = 5000
                            peer.getOutputStream().write("# TEST\r\n".toByteArray())
                            val reader = peer.getInputStream().bufferedReader()
                            assertEquals("user DH9RAM pass -1 vers RunlevelAPRSDesktop 0.9.1", reader.readLine())
                            peer.getOutputStream().write("# logresp DH9RAM unverified, server TEST\r\n".toByteArray())
                            val quit = client.action(base, "quit", session = connection.sessionId)
                            assertEquals(202, quit.statusCode())
                            assertEquals("""{"quitting":true}""", quit.body())
                            assertNull(reader.readLine())
                        }
                        val address = InetSocketAddress(connector.host, connector.port)
                        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                        fun httpListening() = Socket().use { socket ->
                            runCatching { socket.connect(address, 150) }.isSuccess
                        }
                        while (httpListening() && System.nanoTime() < deadline) Thread.sleep(25)
                        assertFalse(httpListening(), "The local HTTP listener must shut down")
                    }
                } finally {
                    server.stop(0, 1000)
                }
            }
        }
    }

    @Test
    fun `local HTTP server serves the monitor and preserves raw packets`() {
        val packets = PacketStore()
        val raw = "DL1XYZ>APRS: \"<b>Funk & Empfang</b>\""
        packets.add(raw)
        ConnectionManager(AprsConfig(), settingsStore(), packets).use { connection ->
            val server = createMonitorServer(connection, packets, port = 0).start()
            try {
                val connector = runBlocking { server.engine.resolvedConnectors().single() }
                assertEquals("127.0.0.1", connector.host)
                val base = URI("http://127.0.0.1:${connector.port}")
                HttpClient.newHttpClient().use { client ->
                    fun get(path: String) = client.send(
                        HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(5)).build(),
                        HttpResponse.BodyHandlers.ofString(),
                    )

                    val page = get("/")
                    assertEquals(200, page.statusCode())
                    assertTrue(page.body().contains("<title>RUNLEVEL LABS Packet Monitor</title>"))
                    assertEquals(200, get("/style.css").statusCode())
                    assertEquals(200, get("/app.js").statusCode())

                    val response = get("/api/monitor")
                    assertEquals(200, response.statusCode())
                    assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow())
                    val body = Json.parseToJsonElement(response.body()).jsonObject
                    assertEquals("DISCONNECTED", body.getValue("status").jsonPrimitive.content)
                    assertEquals(200, body.getValue("capacity").jsonPrimitive.int)
                    assertEquals(1, body.getValue("packetsLastMinute").jsonPrimitive.int)
                    assertEquals(raw, body.getValue("packets").jsonArray.single().jsonObject.getValue("raw").jsonPrimitive.content)

                    val search = get("/api/places?q=DE-10115")
                    assertEquals(200, search.statusCode())
                    assertEquals("no-store", search.headers().firstValue("Cache-Control").orElseThrow())
                    val place = Json.parseToJsonElement(search.body()).jsonObject.getValue("places").jsonArray.first().jsonObject
                    assertEquals("Berlin", place.getValue("name").jsonPrimitive.content)
                    assertEquals("10115", place.getValue("postalCode").jsonPrimitive.content)
                    assertEquals(400, get("/api/places?q=x").statusCode())
                    assertFalse(Files.exists(settingsDirectory.resolve("settings.json")))

                    val post = HttpRequest.newBuilder(base.resolve("/api/monitor"))
                        .timeout(Duration.ofSeconds(5))
                        .POST(HttpRequest.BodyPublishers.ofString(raw))
                        .build()
                    assertTrue(client.send(post, HttpResponse.BodyHandlers.discarding()).statusCode() in 400..499)
                    assertEquals(listOf(raw), packets.snapshot().map { it.raw })
                }
            } finally {
                server.stop(0, 1_000)
            }
        }
    }

    @Test
    fun `browser can connect with a target, disconnect and reload saved settings after restart`() {
        val packets = PacketStore()
        val store = settingsStore()
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { upstream ->
            val fakeAprs = FutureTask {
                upstream.soTimeout = 5_000
                upstream.accept().use { peer ->
                    peer.soTimeout = 5_000
                    val expected = "user DH9RAM pass -1 vers RunlevelAPRSDesktop 0.9.1 filter r/51.51/-7.46/100 b/DL1XYZ-9\r\n"
                    assertEquals(expected, String(peer.getInputStream().readNBytes(expected.length), Charsets.US_ASCII))
                    peer.getOutputStream().write(
                        ("# logresp DH9RAM unverified, server TEST\r\n" +
                            "DL1XYZ-9>APRS:!defekt\r\nDL1XYZ-9>APRS:?APRS?\r\n" +
                            "DL1XYZ-9>APRS:!4903.50N/07201.75W>088/036Hallo\r\n").toByteArray(),
                    )
                    assertEquals(-1, peer.getInputStream().read(), "Trennen schließt den Socket ohne weitere Sendedaten.")
                }
            }
            Thread.ofPlatform().daemon().start(fakeAprs)

            val endpoint = AprsConfig(host = "127.0.0.1", port = upstream.localPort)
            ConnectionManager(endpoint, store, packets).use { connection ->
                val server = createMonitorServer(connection, packets, port = 0).start()
                try {
                    val base = runBlocking { "http://127.0.0.1:${server.engine.resolvedConnectors().single().port}" }
                    HttpClient.newHttpClient().use { client ->
                        val payload = """{"callsign":" dh9ram ","watch":"dl1xyz-9","latitude":"51,51","longitude":"-7.46","radiusKm":"100"}"""
                        assertEquals(403, client.action(base, "connect", payload, "https://example.test").statusCode())
                        assertEquals(409, client.action(base, "connect", payload, session = "previous-session").statusCode())
                        assertFalse(Files.exists(settingsDirectory.resolve("settings.json")))
                        assertEquals(400, client.action(base, "connect", "{}").statusCode())
                        assertEquals(400, client.action(base, "connect", """{"callsign":"DH9RAM-99"}""").statusCode())
                        assertEquals(400, client.action(base, "connect", """{"callsign":"DH9RAM","radiusKm":"50","latitude":"91","longitude":"7"}""").statusCode())
                        assertEquals(413, client.action(base, "connect", " ".repeat(4097)).statusCode())
                        assertEquals(200, client.action(base, "connect", payload).statusCode())
                        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                        while (connection.stations.snapshot().none { it.position != null } && System.nanoTime() < deadline) {
                            Thread.sleep(10)
                        }
                        assertEquals("DL1XYZ-9>APRS:!4903.50N/07201.75W>088/036Hallo", packets.snapshot().first().raw)
                        assertEquals(3, packets.snapshot().size)
                        val monitor = client.send(
                            HttpRequest.newBuilder(URI("$base/api/monitor")).build(),
                            HttpResponse.BodyHandlers.ofString(),
                        )
                        val station = Json.parseToJsonElement(monitor.body()).jsonObject
                            .getValue("stations").jsonArray.single().jsonObject
                        assertEquals("DL1XYZ", station.getValue("callsign").jsonPrimitive.content)
                        assertEquals("9", station.getValue("ssid").jsonPrimitive.content)
                        assertEquals("Hallo", station.getValue("comment").jsonPrimitive.content)
                        assertEquals(88, station.getValue("courseDegrees").jsonPrimitive.int)
                        assertEquals(409, client.action(base, "connect", payload).statusCode())
                        val disconnected = client.action(base, "disconnect")
                        assertEquals(200, disconnected.statusCode())
                        assertEquals(
                            "DISCONNECTED",
                            Json.parseToJsonElement(disconnected.body()).jsonObject.getValue("status").jsonPrimitive.content,
                        )
                        val local = Json.parseToJsonElement(disconnected.body()).jsonObject
                        assertEquals("DH9RAM", local.getValue("callsign").jsonPrimitive.content)
                        val diagnostics = local.getValue("diagnostics").jsonObject
                        assertFalse(diagnostics.getValue("tcpConnected").jsonPrimitive.boolean)
                        assertEquals("RECEIVE_ONLY", diagnostics.getValue("loginState").jsonPrimitive.content)
                        assertEquals(3, diagnostics.getValue("receivedPackets").jsonPrimitive.int)
                        assertEquals(200, client.action(base, "disconnect").statusCode())
                    }
                    fakeAprs.get(5, TimeUnit.SECONDS)
                } finally {
                    server.stop(0, 1_000)
                }
            }
            ConnectionManager(endpoint, store, PacketStore()).use { reopened ->
                val saved = reopened.snapshot()
                assertEquals("", saved.config.callsign)
                assertEquals("DL1XYZ-9", saved.config.watch)
                assertEquals("r/51.51/-7.46/100", saved.config.area?.filter)
                assertEquals(ConnectionState.DISCONNECTED, saved.status.state)
            }
        }
    }

    @Test
    fun `invalid settings file produces a startup message and accepts a valid replacement`() {
        val file = settingsDirectory.resolve("settings.json")
        Files.writeString(file, "ungültig")
        val store = settingsStore()
        val defaults = AprsConfig()
        ConnectionManager(defaults, store, PacketStore()).use { connection ->
            assertEquals(ConnectionState.DISCONNECTED, connection.snapshot().status.state)
            assertTrue(connection.snapshot().settingsWarning.orEmpty().contains("ungültig"))
        }
        assertEquals("ungültig", Files.readString(file))
        store.save(AprsConfig(callsign = "DH9RAM"))
        assertEquals("", store.load(defaults)?.callsign)
        assertFalse("callsign" in Json.parseToJsonElement(Files.readString(file)).jsonObject)
        store.save(AprsConfig(callsign = "DL1XYZ", filter = "t/p"))
        assertEquals("t/p", store.load(defaults)?.customFilter)
        assertEquals(1L, Files.list(settingsDirectory).use { it.count() })
    }

    @Test
    fun `a place selected for a new radius replaces the prior radius and remains active after restart`() {
        val store = settingsStore()
        val expectedFilter = "r/48.1345/11.571/500"
        store.save(AprsConfig(callsign = "DH9RAM", area = ReceptionArea.parse("53,5521", "10,0004", "50")))
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { upstream ->
            upstream.soTimeout = 5_000
            val login = FutureTask {
                upstream.accept().use { peer ->
                    peer.soTimeout = 5_000
                    peer.getInputStream().bufferedReader(Charsets.US_ASCII).readLine()
                }
            }
            Thread.ofPlatform().daemon().start(login)
            val endpoint = AprsConfig(host = "127.0.0.1", port = upstream.localPort)
            val packets = PacketStore()
            HttpClient.newHttpClient().use { client ->
                withMonitor(endpoint, store, packets) { base ->
                    assertEquals("r/53.5521/10.0004/50", client.getJson(base, "/api/monitor").getValue("filter").jsonPrimitive.content)
                    val place = client.getJson(base, "/api/places?q=DE-80331").getValue("places").jsonArray.single().jsonObject
                    assertEquals("München", place.getValue("name").jsonPrimitive.content)
                    val latitude = place.getValue("latitude").jsonPrimitive.content.replace('.', ',')
                    val longitude = place.getValue("longitude").jsonPrimitive.content.replace('.', ',')
                    val payload = """{"callsign":"DH9RAM","latitude":"$latitude","longitude":"$longitude","radiusKm":"500"}"""
                    val connected = client.action(base, "connect", payload)
                    assertEquals(200, connected.statusCode())
                    val monitor = Json.parseToJsonElement(connected.body()).jsonObject
                    assertEquals(expectedFilter, monitor.getValue("filter").jsonPrimitive.content)
                    assertEquals("user DH9RAM pass -1 vers RunlevelAPRSDesktop 0.9.1 filter $expectedFilter", login.get(5, TimeUnit.SECONDS))
                }
                withMonitor(endpoint, store, PacketStore()) { base ->
                    val monitor = client.getJson(base, "/api/monitor")
                    assertEquals("DISCONNECTED", monitor.getValue("status").jsonPrimitive.content)
                    assertEquals(expectedFilter, monitor.getValue("filter").jsonPrimitive.content)
                    val area = monitor.getValue("map").jsonObject.getValue("areas").jsonArray.single().jsonObject
                    assertEquals("48.1345", area.getValue("latitude").jsonPrimitive.content)
                    assertEquals("11.571", area.getValue("longitude").jsonPrimitive.content)
                    assertEquals(500.0, area.getValue("radiusKm").jsonPrimitive.content.toDouble())
                }
            }
        }
    }

    @Test
    fun `version 0 1 settings retain their manual filter without enabling a graphic radius`() {
        Files.writeString(
            settingsDirectory.resolve("settings.json"),
            """{"callsign":"DH9RAM","watch":"","customFilter":"r/51.51/7.46/100"}""",
        )
        val saved = requireNotNull(settingsStore().load(AprsConfig()))
        assertEquals("", saved.callsign)
        assertFalse("callsign" in Json.parseToJsonElement(Files.readString(settingsDirectory.resolve("settings.json"))).jsonObject)
        assertEquals("r/51.51/7.46/100", saved.filter)
        assertNull(saved.area)
    }

    @Test
    fun `startup removes a legacy own callsign without changing the saved area or target`() {
        val file = settingsDirectory.resolve("settings.json")
        val legacy = """{"callsign":12345,"watch":"DL0POR-10","latitude":"48.4333","longitude":"13.3333","radiusKm":"100","placeName":"Ruhstorf an der Rott","postalCode":"94099"}"""
        Files.writeString(file, legacy)
        val expected = JsonObject(Json.parseToJsonElement(legacy).jsonObject - "callsign")
        val defaults = AprsConfig(callsign = "DH9RAM")
        ConnectionManager(defaults, settingsStore(), PacketStore()).use { manager ->
            val monitor = manager.snapshot()
            assertEquals(ConnectionState.DISCONNECTED, monitor.status.state)
            assertEquals("", monitor.config.callsign)
            assertEquals("r/48.4333/13.3333/100 b/DL0POR-10", monitor.config.filter)
            assertNull(monitor.settingsWarning)
        }
        assertEquals(expected, Json.parseToJsonElement(Files.readString(file)).jsonObject)
    }

    @Test
    fun `reset saves the regional filter and stops reception using the obsolete target filter`() {
        val store = settingsStore()
        val area = requireNotNull(ReceptionArea.parse("48,4333", "13,3333", "100", "Ruhstorf an der Rott", "94099"))
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { upstream ->
            upstream.soTimeout = 5_000
            val login = CountDownLatch(1)
            val session = FutureTask {
                upstream.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                    assertEquals(
                        "user DH9RAM pass -1 vers RunlevelAPRSDesktop 0.9.1 filter r/48.4333/13.3333/100 b/DL0POR-10",
                        reader.readLine(),
                    )
                    login.countDown()
                    assertNull(reader.readLine(), "Reset must close the old session without sending another line")
                }
            }
            Thread.ofPlatform().daemon().start(session)
            val endpoint = AprsConfig(host = "127.0.0.1", port = upstream.localPort)
            HttpClient.newHttpClient().use { client ->
                withMonitor(endpoint, store, PacketStore()) { base ->
                    val payload = """{"callsign":"DH9RAM","watch":"DL0POR-10","latitude":"48,4333","longitude":"13,3333","radiusKm":"100","placeName":"Ruhstorf an der Rott","postalCode":"94099"}"""
                    assertEquals(200, client.action(base, "connect", payload).statusCode())
                    assertTrue(login.await(5, TimeUnit.SECONDS))
                    assertEquals(403, client.action(base, "reset-filters", origin = "https://example.test").statusCode())
                    val reset = client.action(base, "reset-filters")
                    assertEquals(200, reset.statusCode())
                    val monitor = Json.parseToJsonElement(reset.body()).jsonObject
                    assertEquals("DISCONNECTED", monitor.getValue("status").jsonPrimitive.content)
                    assertEquals("r/48.4333/13.3333/100", monitor.getValue("filter").jsonPrimitive.content)
                    assertEquals("", monitor.getValue("watch").jsonPrimitive.content)
                    assertEquals("94099", monitor.getValue("postalCode").jsonPrimitive.content)
                    assertEquals("Ruhstorf an der Rott", monitor.getValue("placeName").jsonPrimitive.content)
                    session.get(5, TimeUnit.SECONDS)
                }
            }
        }
        val saved = requireNotNull(store.load(AprsConfig()))
        assertEquals("r/48.4333/13.3333/100", saved.filter)
        assertEquals("", saved.watch)
        assertEquals("94099", saved.area?.postalCode)
        assertEquals("Ruhstorf an der Rott", saved.area?.placeName)

        store.save(AprsConfig(callsign = "DH9RAM", filter = "t/p", area = area))
        ConnectionManager(AprsConfig(), store, PacketStore()).use { it.resetFilters() }
        val afterManualReset = requireNotNull(store.load(AprsConfig()))
        assertEquals("r/48.4333/13.3333/100", afterManualReset.filter)
        assertEquals("", afterManualReset.customFilter)
    }

    private fun settingsStore() = SettingsStore(settingsDirectory.resolve("settings.json"))

    private fun withMonitor(config: AprsConfig, store: SettingsStore, packets: PacketStore, check: (String) -> Unit) {
        ConnectionManager(config, store, packets).use { connection ->
            val server = createMonitorServer(connection, packets, port = 0).start()
            try {
                check(runBlocking { "http://127.0.0.1:${server.engine.resolvedConnectors().single().port}" })
            } finally {
                server.stop(0, 1_000)
            }
        }
    }

    private fun HttpClient.getJson(base: String, path: String): JsonObject {
        val request = HttpRequest.newBuilder(URI("$base$path")).timeout(Duration.ofSeconds(5)).build()
        val response = send(request, HttpResponse.BodyHandlers.ofString())
        assertEquals(200, response.statusCode())
        return Json.parseToJsonElement(response.body()).jsonObject
    }

    private fun HttpClient.action(
        base: String,
        path: String,
        json: String = "",
        origin: String = base,
        session: String? = null,
    ): HttpResponse<String> = send(
        HttpRequest.newBuilder(URI("$base/api/$path"))
            .timeout(Duration.ofSeconds(5))
            .header("Origin", origin)
            .header("Content-Type", "application/json")
            .apply {
                if (path == "connect" || session != null) {
                    header("X-APRS-Session", session ?: getJson(base, "/api/monitor").getValue("sessionId").jsonPrimitive.content)
                }
            }
            .POST(HttpRequest.BodyPublishers.ofString(json))
            .build(),
        HttpResponse.BodyHandlers.ofString(),
    )
}
