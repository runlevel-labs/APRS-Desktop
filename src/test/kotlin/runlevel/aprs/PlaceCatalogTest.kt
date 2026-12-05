package runlevel.aprs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlaceCatalogTest {
    private val catalog = PlaceCatalog.bundled

    @Test
    fun `place names match accented and transliterated names and include cities outside DACH`() {
        for (spelling in listOf("München", "Muenchen", "Munchen")) {
            assertTrue(catalog.search(spelling).any { it.name == "München" && it.country == "DE" })
        }
        assertTrue(catalog.search("Sydney").any { it.name == "Sydney" && it.country == "AU" })
        assertTrue(catalog.search("einortdengibtesnicht").isEmpty())
    }

    @Test
    fun `postal codes return local coordinates and support country prefixes`() {
        val berlin = catalog.search("DE-10115").first()
        assertEquals("Berlin", berlin.name)
        assertEquals("10115", berlin.postalCode)
        assertTrue(berlin.latitude in 52.51..52.55 && berlin.longitude in 13.35..13.42)
        assertTrue(catalog.search("AT 1010").any { it.name.startsWith("Wien") && it.country == "AT" })
        assertTrue(catalog.search("CH-8001").any { it.name.startsWith("Zürich") && it.country == "CH" })
        assertFalse(catalog.search("1010").isEmpty())
        assertTrue(catalog.search("CH-10115").isEmpty())
    }

    @Test
    fun `input validation and bounded result size keep queries predictable`() {
        assertThrows(IllegalArgumentException::class.java) { catalog.search(" ") }
        assertThrows(IllegalArgumentException::class.java) { catalog.search("a".repeat(81)) }
        assertThrows(IllegalArgumentException::class.java) { catalog.search("ab\u0000c") }
        assertTrue(catalog.search("Bad").size in 1..12)
    }
}
