package runlevel.aprs

import runlevel.aprs.decoder.SondeObservation
import runlevel.aprs.decoder.SondeSource
import java.time.Instant

/** Immutable snapshot. The ID is local to this store and is never derived from an APRS name. */
internal data class SondeTrack(
    val id: Long,
    val history: List<SondeObservation>,
    val reportingStations: Set<String>,
    val isStale: Boolean,
    val sources: Set<SondeSource> = emptySet(),
    val aprsPositions: Map<String, Instant> = emptyMap(),
) {
    val latest: SondeObservation get() = history.last()
}
