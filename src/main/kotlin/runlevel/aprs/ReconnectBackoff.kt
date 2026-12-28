package runlevel.aprs

import java.util.concurrent.ThreadLocalRandom

internal class ReconnectBackoff(
    private val initialMillis: Long = 5_000,
    private val maximumMillis: Long = 300_000,
    private val random: (Long, Long) -> Long = { low, high -> ThreadLocalRandom.current().nextLong(low, high + 1) },
) {
    init {
        require(initialMillis in 1..maximumMillis && maximumMillis < Long.MAX_VALUE / 2)
    }

    private var nextBase = initialMillis

    fun nextDelay(connectedMillis: Long): Long {
        if (connectedMillis >= STABLE_CONNECTION_MILLIS) nextBase = initialMillis
        val base = nextBase
        nextBase = (base * 2).coerceAtMost(maximumMillis)
        if (base == initialMillis) return base
        val spread = base / 5
        return random((base - spread).coerceAtLeast(initialMillis), (base + spread).coerceAtMost(maximumMillis))
    }

    companion object {
        const val STABLE_CONNECTION_MILLIS = 60_000L
    }
}
