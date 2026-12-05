package runlevel.aprs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class ReceptionAreaTest {
    @Test
    fun `all offered ranges produce an APRS IS range filter with canonical signed decimal degrees`() {
        for (radius in listOf("25", "50", "100", "250", "500")) {
            val area = ReceptionArea.parse(" -51,5100 ", "+007.460", radius)
            assertEquals("r/-51.51/7.46/$radius", area?.filter)
            assertEquals("r/-51.51/7.46/$radius -p/TEST", AprsConfig(filter = "-p/TEST", area = area).filter)
        }
        assertEquals("r/90/-180/500", ReceptionArea.parse("90", "-180", "500")?.filter)
        assertNull(ReceptionArea.parse("", "", ""))
    }

    @Test
    fun `missing values invalid bounds nondecimal values and arbitrary radii are rejected`() {
        for ((lat, lon, radius) in listOf(
            Triple("", "7", "50"), Triple("51", "7", ""), Triple("91", "7", "50"),
            Triple("51", "-181", "50"), Triple("51", "7", "75"), Triple("NaN", "7", "50"),
            Triple("51e0", "7", "50"), Triple("51", "7\r\nfilter t/p", "50"),
        )) {
            assertThrows(IllegalArgumentException::class.java) { ReceptionArea.parse(lat, lon, radius) }
        }
    }
}
