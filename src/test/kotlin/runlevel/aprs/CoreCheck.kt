package runlevel.aprs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

class CoreCheck {
    @Test
    fun `last minute count includes packets evicted from the raw packet buffer`() {
        var now = 0L
        val packets = PacketStore { now }
        repeat(245) { packets.add("DL1XYZ>APRS:packet $it") }
        now = 25_001
        packets.add("DL1XYZ>APRS:later")
        now = 59_999
        assertEquals(246L, packets.monitorSnapshot().packetsLastMinute)
        assertEquals(200, packets.monitorSnapshot().packets.size)

        now = 60_000
        assertEquals(1L, packets.monitorSnapshot().packetsLastMinute)
        now = 85_001
        assertEquals(0L, packets.monitorSnapshot().packetsLastMinute)
        assertEquals("DL1XYZ>APRS:later", packets.monitorSnapshot().packets.first().raw)
    }

    @Test
    fun `an explicitly entered callsign configures a receive-only login`() {
        val config = AprsConfig(callsign = " dh9ram ", watch = "dl1xyz-9")

        assertEquals("euro.aprs2.net:14580", config.endpoint)
        assertEquals("b/DL1XYZ-9", config.filter)
        assertEquals("user DH9RAM pass -1 vers RunlevelAPRSDesktop 0.9.1 filter b/DL1XYZ-9", config.loginLine)
        assertEquals("r/51.51/7.46/100 -b/DL1XYZ-9", AprsConfig(filter = "r/51.51/7.46/100 -b/DL1XYZ-9").filter)
    }

    @Test
    fun `an own callsign from the environment does not prefill a new session`() {
        val config = AprsConfig.fromEnvironment(mapOf("APRS_CALLSIGN" to "DH9RAM", "APRS_WATCH" to "dl1xyz-9"))
        assertEquals("", config.callsign)
        assertNull(config.loginLine)
        assertEquals("b/DL1XYZ-9", config.filter)
    }

    @Test
    fun `amateur and DE listener identifiers use a receive only login with a canonical SSID`() {
        for ((input, expected) in listOf(
            "K1A" to "K1A", "dh9ram-15" to "DH9RAM-15", " de4swl-7 " to "DE4SWL-7",
            "DE1SWL" to "DE1SWL", "DE0AAA-0" to "DE0AAA",
        )) {
            val config = AprsConfig(callsign = input)
            assertEquals(expected, config.callsign)
            assertEquals("user $expected pass -1 vers RunlevelAPRSDesktop 0.9.1", config.loginLine)
        }
    }

    @Test
    fun `invalid or ambiguous configuration is rejected before any network access`() {
        assertThrows(IllegalArgumentException::class.java) { AprsConfig(callsign = "DE") }
        assertThrows(IllegalArgumentException::class.java) { AprsConfig(callsign = "DH9RAM-16") }
        assertThrows(IllegalArgumentException::class.java) { AprsConfig(callsign = "DH9RAM\r\n") }
        assertThrows(IllegalArgumentException::class.java) { AprsConfig(filter = "b/DH9RAM\r\nuser DH9RAM") }
        assertThrows(IllegalArgumentException::class.java) { AprsConfig(filter = "filter b/DH9RAM") }
        assertThrows(IllegalArgumentException::class.java) { AprsConfig(filter = "b/" + "A".repeat(510)) }
        assertThrows(IllegalArgumentException::class.java) { AprsConfig(watch = "DH9RAM", filter = "t/p") }
    }

    @Test
    fun `missing callsign leaves the receiver disabled`() {
        val config = AprsConfig.fromEnvironment(emptyMap())
        assertNull(config.loginLine)
        AprsReceiver(config, PacketStore()).use { receiver ->
            receiver.start()
            assertEquals(ConnectionState.DISABLED, receiver.status.state)
        }
    }

    @Test
    fun `packet buffer keeps the newest 200 and returns independent snapshots`() {
        val packets = PacketStore()
        repeat(221) { packets.add("packet-$it") }
        val snapshot = packets.snapshot()
        packets.add("new")

        assertEquals((220 downTo 21).map { "packet-$it" }, snapshot.map { it.raw })
        assertEquals("new", packets.snapshot().first().raw)
        assertEquals(200, packets.snapshot().size)
    }

    @Test
    fun `packet buffer supports concurrent readers and writers`() {
        val packets = PacketStore()
        Executors.newFixedThreadPool(4).use { executor ->
            val tasks = (1..4).map { writer ->
                executor.submit {
                    repeat(400) { index ->
                        packets.add("$writer/$index")
                        val snapshot = packets.snapshot()
                        assertTrue(snapshot.size in 1..200)
                        assertEquals(snapshot.size, snapshot.map { it.raw }.toSet().size)
                    }
                }
            }
            tasks.forEach { it.get(5, TimeUnit.SECONDS) }
        }
        assertEquals(200, packets.snapshot().size)
    }

    @Test
    fun `receiver writes only the login and preserves raw packets while ignoring server comments`() {
        val raw = "DL1XYZ-9>APRS,TCPIP*: Test \"<&> ä  "
        val maxSize = "DH9RAM>APRS:" + "A".repeat(498)
        val allowLoginResponse = CountDownLatch(1)
        val loginReceived = CountDownLatch(1)
        val packets = PacketStore()
        val banner = "# fake server\r\n"
        val response = "# logresp DH9RAM unverified, server TEST"
        val confirmation = "# filter b/DL1XYZ-9 active"
        val stream = "$response\r\n$confirmation\r\n# heartbeat\r\n\r\n$raw\r\n$maxSize\r\n"
        FakeAprsServer {
            accept().use { peer ->
                peer.send(banner)
                peer.expectLogin(" filter b/DL1XYZ-9")
                loginReceived.countDown()
                assertTrue(allowLoginResponse.await(5, TimeUnit.SECONDS))
                peer.send(stream)
                assertEquals(-1, peer.getInputStream().read(), "Nur die Loginzeile darf gesendet werden")
            }
        }.use { server ->
            AprsReceiver(server.config(watch = "dl1xyz-9"), packets).use { receiver ->
                receiver.start()
                assertTrue(loginReceived.await(5, TimeUnit.SECONDS))
                assertEquals(ConnectionState.CONNECTING, receiver.status.state)
                await { receiver.snapshot().second.loginState == AprsLoginState.SENT }
                val beforeLogin = receiver.snapshot().second
                assertTrue(beforeLogin.tcpConnected)
                assertEquals("b/DL1XYZ-9", beforeLogin.requestedFilter)
                assertNull(beforeLogin.activeFilter)
                assertEquals(0L, beforeLogin.receivedPackets)
                allowLoginResponse.countDown()
                await { packets.snapshot().size == 2 }
                assertEquals(ConnectionState.CONNECTED, receiver.status.state)
                assertEquals(listOf(maxSize, raw), packets.snapshot().map { it.raw })
                val diagnostics = receiver.snapshot().second
                assertTrue(diagnostics.remoteEndpoint.orEmpty().startsWith("127.0.0.1:"))
                assertEquals("TEST", diagnostics.serverName)
                assertEquals(AprsLoginState.RECEIVE_ONLY, diagnostics.loginState)
                assertEquals(response, diagnostics.loginResponse)
                assertTrue(diagnostics.loginLine.orEmpty().endsWith("filter b/DL1XYZ-9\r\n"))
                assertEquals(AprsFilterState.CONFIRMED, diagnostics.filterState)
                assertEquals("b/DL1XYZ-9", diagnostics.activeFilter)
                assertEquals("# heartbeat", diagnostics.lastServerResponse)
                assertEquals((banner.length + stream.length).toLong(), diagnostics.receivedBytes)
                assertEquals(2L, diagnostics.receivedPackets)
                assertEquals(2L, diagnostics.currentConnectionPackets)
            }
            server.verify()
        }
    }

    @Test
    fun `receiver reconnects after EOF with the same login and discards incomplete packets`() {
        val packets = PacketStore()
        FakeAprsServer {
            accept().use { peer ->
                peer.expectLogin()
                peer.send("# logresp DH9RAM unverified, server TEST\r\nDL1XYZ>APRS:first\r\nDL1XYZ>APRS:partial")
            }
            accept().use { peer ->
                peer.expectLogin()
                peer.send("# logresp DH9RAM unverified, server TEST\r\nDL1XYZ>APRS:second\r\n")
                assertEquals(-1, peer.getInputStream().read())
            }
        }.use { server ->
            AprsReceiver(server.config(), packets, retryDelayMillis = 500).use { receiver ->
                receiver.start()
                await { receiver.status.state == ConnectionState.RETRYING }
                await { packets.snapshot().size == 2 }
                assertEquals(ConnectionState.CONNECTED, receiver.status.state)
                assertEquals(listOf("DL1XYZ>APRS:second", "DL1XYZ>APRS:first"), packets.snapshot().map { it.raw })
                val diagnostics = receiver.snapshot().second
                assertEquals(2L, diagnostics.receivedPackets)
                assertEquals(1L, diagnostics.currentConnectionPackets)
                assertEquals(1L, diagnostics.reconnectAttempts)
                receiver.close()
                assertFalse(receiver.snapshot().second.tcpConnected)
            }
            server.verify()
        }
    }

    @Test
    fun `a heartbeat alone leaves the login filter unconfirmed and filter errors are reported`() {
        val filter = AprsDiagnostics(requestedFilter = "b/DL1XYZ-9", filterState = AprsFilterState.REQUESTED)
        val heartbeat = filter.withServerResponse("# aprsc 3.0.2 T2EXAMPLE")
        assertEquals(AprsFilterState.REQUESTED, heartbeat.filterState)
        assertNull(heartbeat.activeFilter)
        assertEquals("# aprsc 3.0.2 T2EXAMPLE", heartbeat.lastServerResponse)
        val confirmed = filter.withServerResponse(
            """# logresp DH9RAM unverified, server TEST, adjunct "filter b/DL1XYZ-9" filter b/DL1XYZ-9 active""",
        )
        assertEquals("b/DL1XYZ-9", confirmed.activeFilter)
        val rejected = filter.withServerResponse("# Parse errors on filter spec: 'b/DL1XYZ-9'")
        assertEquals(AprsFilterState.REJECTED, rejected.filterState)
        assertNull(rejected.activeFilter)
    }

    @Test
    fun `receiver retries when the upstream never confirms the login`() {
        val packets = PacketStore()
        FakeAprsServer {
            accept().use { peer ->
                peer.expectLogin()
                peer.send("# heartbeat\r\nDL1XYZ>APRS:unexpected\r\n")
                assertEquals(-1, peer.getInputStream().read())
            }
            accept().use { peer ->
                peer.expectLogin()
                peer.send("# logresp DH9RAM unverified, server TEST\r\n")
                assertEquals(-1, peer.getInputStream().read())
            }
        }.use { server ->
            AprsReceiver(server.config(), packets, retryDelayMillis = 500, loginTimeoutMillis = 250).use { receiver ->
                receiver.start()
                await { receiver.status.state == ConnectionState.RETRYING }
                assertEquals("Der APRS-IS-Server antwortet momentan nicht.", receiver.status.detail)
                await { receiver.status.state == ConnectionState.CONNECTED }
                assertTrue(packets.snapshot().isEmpty())
            }
            server.verify()
        }
    }

    @Test
    fun `receiver drops an overlong APRS line and recovers on the next connection`() {
        val packets = PacketStore()
        FakeAprsServer {
            accept().use { peer ->
                peer.expectLogin()
                peer.send("# logresp DH9RAM unverified, server TEST\r\n" + "X".repeat(512) + "\r\n")
            }
            accept().use { peer ->
                peer.expectLogin()
                peer.send("# logresp DH9RAM unverified, server TEST\r\nDL1XYZ>APRS:valid\r\n")
                assertEquals(-1, peer.getInputStream().read())
            }
        }.use { server ->
            AprsReceiver(server.config(), packets, retryDelayMillis = 25).use { receiver ->
                receiver.start()
                await { packets.snapshot().isNotEmpty() }
                assertEquals(listOf("DL1XYZ>APRS:valid"), packets.snapshot().map { it.raw })
            }
            server.verify()
        }
    }

    @Test
    fun `receiver reconnects when an established connection stops delivering data`() {
        val packets = PacketStore()
        FakeAprsServer {
            accept().use { peer ->
                peer.expectLogin()
                peer.send("# logresp DH9RAM unverified, server TEST\r\nDL1XYZ>APRS:before timeout\r\n")
                assertEquals(-1, peer.getInputStream().read())
            }
            accept().use { peer ->
                peer.expectLogin()
                peer.send("# logresp DH9RAM unverified, server TEST\r\nDL1XYZ>APRS:after timeout\r\n")
                assertEquals(-1, peer.getInputStream().read())
            }
        }.use { server ->
            AprsReceiver(server.config(), packets, retryDelayMillis = 500, readTimeoutMillis = 500).use { receiver ->
                receiver.start()
                await { packets.snapshot().size == 2 }
                assertEquals(listOf("DL1XYZ>APRS:after timeout", "DL1XYZ>APRS:before timeout"), packets.snapshot().map { it.raw })
            }
            server.verify()
        }
    }

    @Test
    fun `closing the receiver cancels a pending retry`() {
        FakeAprsServer {
            accept().use { peer -> peer.expectLogin() }
            soTimeout = 1_000
            assertThrows(SocketTimeoutException::class.java) { accept().close() }
        }.use { server ->
            AprsReceiver(server.config(), PacketStore(), retryDelayMillis = 300).use { receiver ->
                receiver.start()
                await { receiver.status.state == ConnectionState.RETRYING }
                receiver.close()
                assertEquals(ConnectionState.STOPPED, receiver.status.state)
                server.verify()
            }
        }
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos()
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(10)
        assertTrue(condition(), "Der erwartete Zustand wurde nicht erreicht")
    }

    private class FakeAprsServer(run: ServerSocket.() -> Unit) : AutoCloseable {
        private val server = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))
        private val task = FutureTask {
            server.soTimeout = 5_000
            server.run()
        }

        init {
            Thread.ofPlatform().daemon().name("fake-aprs-is").start(task)
        }

        fun config(watch: String = "") =
            AprsConfig(callsign = "DH9RAM", watch = watch, host = "127.0.0.1", port = server.localPort)

        fun verify() {
            task.get(5, TimeUnit.SECONDS)
        }

        override fun close() = server.close()
    }

    private fun Socket.expectLogin(filter: String = "") {
        soTimeout = 5_000
        val expected = "user DH9RAM pass -1 vers RunlevelAPRSDesktop 0.9.1$filter\r\n"
        assertEquals(expected, String(getInputStream().readNBytes(expected.length), Charsets.US_ASCII))
    }

    private fun Socket.send(lines: String) = getOutputStream().write(lines.toByteArray(Charsets.ISO_8859_1))
}
