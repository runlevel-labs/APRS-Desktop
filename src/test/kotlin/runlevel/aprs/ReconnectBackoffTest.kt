package runlevel.aprs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ReconnectBackoffTest {
    @Test
    fun `delays increase exponentially with bounded random spread until the cap`() {
        val ranges = mutableListOf<LongRange>()
        val backoff = ReconnectBackoff(random = { low, high ->
            ranges += low..high
            high
        })
        assertEquals(5_000L, backoff.nextDelay(0))
        repeat(8) { backoff.nextDelay(0) }
        assertEquals(listOf(8_000L..12_000L, 16_000L..24_000L, 32_000L..48_000L,
            64_000L..96_000L, 128_000L..192_000L, 240_000L..300_000L,
            240_000L..300_000L, 240_000L..300_000L), ranges)
    }

    @Test
    fun `only a stable logged in connection resets the delay`() {
        val backoff = ReconnectBackoff(random = { low, _ -> low })
        assertEquals(5_000L, backoff.nextDelay(0))
        assertEquals(8_000L, backoff.nextDelay(59_999))
        assertEquals(5_000L, backoff.nextDelay(60_000))
        assertEquals(8_000L, backoff.nextDelay(0))
    }
}
