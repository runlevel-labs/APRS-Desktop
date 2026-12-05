package runlevel.aprs.decoder

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant

class AprsWeatherTest {
    private val receivedAt = Instant.parse("2026-12-02T10:00:00Z")

    @Test
    fun `timestamped position report converts Fahrenheit knots mph rain humidity and pressure independently`() {
        val packet = decode("@092345z4903.50N/07201.75W_220/004g005t-07r002p025P012h00b10132 Wetter")
        val wx = requireNotNull(packet.weather)
        assertEquals(-21.6666667, wx.temperatureCelsius!!, 1e-6)
        assertEquals(100.0, wx.humidityPercent)
        assertEquals(1013.2, wx.pressureHpa)
        assertEquals(220, wx.windDirectionDegrees)
        assertEquals(7.408, wx.windSpeedKmh!!, 1e-6)
        assertEquals(8.04672, wx.windGustKmh!!, 1e-6)
        assertEquals(0.508, wx.rainLastHourMm!!, 1e-6)
        assertEquals(6.35, wx.rainLast24HoursMm!!, 1e-6)
        assertEquals(3.048, wx.rainSinceMidnightMm!!, 1e-6)
        assertEquals(receivedAt, packet.receivedAt)
        assertEquals("Wetter", packet.comment)
        assertNull(packet.position?.courseDegrees)
        assertNull(packet.position?.speedKmh)
    }

    @Test
    fun `positionless wind is mph and zero measurements are retained`() {
        val packet = decode("_12021000c090s010g015t032P000h83r000p000b10057")
        val wx = requireNotNull(packet.weather)
        assertEquals(PacketType.WEATHER, packet.type)
        assertNull(packet.position)
        assertEquals(0.0, wx.temperatureCelsius)
        assertEquals(83.0, wx.humidityPercent)
        assertEquals(1005.7, wx.pressureHpa)
        assertEquals(90, wx.windDirectionDegrees)
        assertEquals(16.09344, wx.windSpeedKmh!!, 1e-6)
        assertEquals(24.14016, wx.windGustKmh!!, 1e-6)
        assertEquals(0.0, wx.rainLastHourMm)
        assertEquals(0.0, wx.rainLast24HoursMm)
        assertEquals(0.0, wx.rainSinceMidnightMm)
        assertEquals(0.0, decode("_12021000c...s000g...t...").weather?.windSpeedKmh)
    }

    @Test
    fun `missing sensor fields never turn into numeric values or leak from trailing text`() {
        assertEquals(AprsWeather(), decode("!4903.50N/07201.75W_.../...g   t...r___p---P...h..b.....").weather)
        assertEquals(AprsWeather(), decode("=4903.50N/07201.75W_000/000g...t...").weather)
        val partial = requireNotNull(decode("_12021000c...s...g...t...P012 Regen h00 b10132").weather)
        assertEquals(AprsWeather(rainSinceMidnightMm = 3.048), partial)
        assertEquals(AprsWeather(windSpeedKmh = 0.0), decode("!4903.50N/07201.75W_.../000").weather)
        assertNull(decode("_02300000c220s010g000t032h00").weather)
        assertNull(decode("_12021000 Beschreibung h00").weather)
        assertNull(decode("!4903.50N/07201.75W>088/036g050t040h00").weather)
        assertNull(decode("!4903.50N/07201.75W_220/004/TS/030^040/1000").weather)
        assertNull(decode("!4903.50N/07201.75W_h100").weather)
    }

    @Test
    fun `compressed weather reads base 91 wind and keeps GGA range and empty extensions out of wind fields`() {
        for (prefix in listOf("!", "@092345z")) {
            val packet = decode("${prefix}/5L!!<*e7_7P[g005t077s002h00b09900")
            val wx = requireNotNull(packet.weather)
            assertEquals(49.5, packet.position!!.latitude!!, 1e-5)
            assertEquals(-72.75, packet.position.longitude!!, 1e-5)
            assertNull(packet.position.courseDegrees)
            assertNull(packet.position.speedKmh)
            assertEquals(88, wx.windDirectionDegrees)
            assertEquals(67.1, wx.windSpeedKmh!!, 0.2)
            assertEquals(25.0, wx.temperatureCelsius)
            assertEquals(100.0, wx.humidityPercent)
            assertEquals(990.0, wx.pressureHpa)
            assertNull(wx.rainLast24HoursMm)
        }
        for (extension in listOf("   ", "{?!", "S]1")) {
            assertEquals(AprsWeather(temperatureCelsius = 25.0), decode("!/5L!!<*e7_${extension}t077").weather)
        }
    }

    @Test
    fun `named weather objects items and third party frames keep their normal identities`() {
        val objectPacket = decode(";WX-PARK  *092345z4903.50N/07201.75W_360/000t032")
        assertEquals(PacketType.OBJECT, objectPacket.type)
        assertEquals(NamedReport("WX-PARK", true), objectPacket.namedReport)
        assertEquals(360, objectPacket.weather?.windDirectionDegrees)
        assertEquals(0.0, objectPacket.weather?.windSpeedKmh)
        val item = decode(")WX-HILL!/5L!!<*e7_7P[t050")
        assertEquals(PacketType.ITEM, item.type)
        assertEquals(10.0, item.weather?.temperatureCelsius)
        val encapsulated = decode("}WXDEMO-2>APRS:_12021000c090s010g...t032")
        assertEquals("WXDEMO-2", encapsulated.source.displayName)
        assertEquals(90, encapsulated.weather?.windDirectionDegrees)
    }

    @Test
    fun `legacy Ultimeter formats preserve units and leave unspecified rainfall and sensors absent`() {
        val logger = requireNotNull(decode("!!006B005803500000----03E9--------002105140000005D").weather)
        assertEquals(9.3, logger.windSpeedKmh)
        assertEquals(124, logger.windDirectionDegrees)
        assertEquals(29.333333, logger.temperatureCelsius!!, 1e-6)
        assertNull(logger.pressureHpa)
        assertNull(logger.humidityPercent)
        assertNull(logger.rainSinceMidnightMm)
        assertNull(logger.windGustKmh)

        val fields = "00140040FFBA00002794------------03E8000100000012000A"
        val packet = decode("\$ULTW" + fields)
        val wx = requireNotNull(packet.weather)
        assertEquals(PacketType.WEATHER, packet.type)
        assertNull(packet.position)
        assertEquals(-21.6666667, wx.temperatureCelsius!!, 1e-6)
        assertEquals(100.0, wx.humidityPercent)
        assertEquals(1013.2, wx.pressureHpa)
        assertEquals(90, wx.windDirectionDegrees)
        assertEquals(2.0, wx.windGustKmh)
        assertEquals(1.0, wx.windSpeedKmh)
        assertNull(decode("\$ULTW" + fields.dropLast(8)).weather?.windSpeedKmh)
        assertNull(wx.rainSinceMidnightMm)
        assertEquals(11.0, decode("#50B7500820082").weather?.windSpeedKmh)
        assertEquals(9.656064, decode("*7067600000000").weather!!.windSpeedKmh!!, 1e-6)
        assertNull(decode("#50B7500").weather)
        assertNull(decode("\$GPRMC,text").weather)
    }

    private fun decode(payload: String) = requireNotNull(AprsDecoder.decode("N0CALL>APRS:$payload", receivedAt)) { payload }
}
