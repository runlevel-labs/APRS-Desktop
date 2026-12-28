package runlevel.aprs

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import runlevel.aprs.decoder.PacketType
import runlevel.aprs.decoder.SondeAprsDecoder
import runlevel.aprs.decoder.SondeObservation
import runlevel.aprs.decoder.SondeSource
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit.MINUTES
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min

/** One bounded, memory-only flight table. No network or station-store dependencies. */
internal class SondeStore(scope: CoroutineScope, private val nanoTime: () -> Long = System::nanoTime) : AutoCloseable {
    private data class Origin(val source: SondeSource, val station: String?, val name: String?, val kind: PacketType?)
    private data class Seen(val time: Instant, val tick: Long, val positionAt: Instant? = null)
    private class Flight(var track: SondeTrack, var tick: Long) {
        val owners = mutableMapOf<Origin, Seen>()
        // A later generic RS41 report must not erase a verified subtype constraint.
        var specificType = track.latest.sondeType?.takeIf { it != "RS41" }

        fun updateReporters() {
            val stations = owners.keys.mapNotNull { it.station }
            // Only replace an APRS marker for the exact position report accepted here.
            val positions = mutableMapOf<String, Instant>()
            for ((origin, seen) in owners) {
                val at = seen.positionAt ?: continue
                val key = if (origin.name == null) "station:${origin.station?.removeSuffix("-0")}"
                    else "${origin.kind?.name?.lowercase()}:${origin.name}"
                if (positions[key]?.let { it >= at } != true) positions[key] = at
            }
            track = track.copy(reportingStations = java.util.Set.copyOf(stations),
                aprsPositions = java.util.Map.copyOf(positions),
                sources = java.util.Set.copyOf(owners.keys.map { it.source }))
        }
    }

    private val flights = mutableListOf<Flight>() // oldest actual update first
    private val retired = linkedMapOf<Origin, Seen>()
    private var sequence = 0L
    private val state = MutableStateFlow<List<SondeTrack>>(emptyList())
    val tracks: StateFlow<List<SondeTrack>> = state.asStateFlow()
    private var closed = false
    private val maintenance = scope.launch {
        while (isActive) {
            delay(1_000)
            refresh()
        }
    }

    /** Source-neutral input. For APRS items and retirements use acceptAprs to retain the namespace. */
    fun accept(sample: SondeObservation) {
        val kind = if (sample.source == SondeSource.APRS && sample.objectId != null) PacketType.OBJECT else null
        update(Origin(sample.source, sample.reportingStation, sample.objectId, kind), sample.time, sample)
    }

    fun acceptAprs(raw: String, receivedAt: Instant) {
        val report = SondeAprsDecoder.decodeReport(raw, receivedAt) ?: return
        val packet = report.packet
        val origin = Origin(SondeSource.APRS, packet.source.displayName, packet.namedReport?.name,
            packet.type.takeIf { packet.namedReport != null })
        update(origin, report.measuredAt ?: receivedAt, report.observation)
    }

    private val SondeObservation.time get() = measuredAt ?: receivedAt

    @Synchronized
    private fun update(origin: Origin, time: Instant, sample: SondeObservation?) {
        if (closed) return
        val tick = nanoTime()
        expire(tick)
        val barrier = retired[origin]
        if (barrier == null || time > barrier.time) {
            if (sample == null) retire(origin, Seen(time, tick))
            else record(origin, sample, tick)
        }
        publish()
    }

    private fun retire(origin: Origin, event: Seen) {
        // A name can be reused. Never retire multiple plausible flights with one kill.
        val matches = flights.filter { origin in it.owners }
        if (matches.size > 1) return
        matches.singleOrNull()?.let { flight ->
            if (event.time < flight.owners.getValue(origin).time) return
            flight.owners.remove(origin)
            if (flight.owners.isEmpty()) flights.remove(flight) else flight.updateReporters()
        }
        // Keep a bounded barrier against delayed reports, even for out-of-order retirements.
        retired.remove(origin)
        if (retired.size == MAX_RETIREMENTS) retired.remove(retired.keys.first())
        retired[origin] = event
    }

    private fun record(origin: Origin, sample: SondeObservation, tick: Long) {
        // A label or frequency alone is not a new flight measurement.
        if ((sample.latitude == null || sample.longitude == null) && sample.altitudeMeters == null &&
            sample.horizontalSpeedMps == null && sample.courseDegrees == null && sample.verticalSpeedMps == null &&
            sample.temperatureCelsius == null && sample.humidityPercent == null && sample.pressureHpa == null
        ) return
        val identified = !sample.serialNumber.isNullOrBlank() && !sample.sondeType.isNullOrBlank()
        if (!identified && (origin.name.isNullOrBlank() || origin.station.isNullOrBlank())) return
        val candidates = flights.filter { flight ->
            val last = flight.track.latest
            val differentFeed = sample.source != last.source || sample.sondeType != last.sondeType ||
                sample.serialNumber != last.serialNumber
            if (differentFeed) return@filter corroborated(last, sample, flight.specificType) ||
                historicalMatch(flight, sample)
            when {
                origin in flight.owners -> true
                identified -> compatible(last, sample)
                else -> origin.name == last.objectId && sample.latitude != null && sample.longitude != null &&
                    sample.measuredAt == last.measuredAt && samePayload(last, sample)
            }
        }
        // One receiver may report several flights. It cannot resolve a cross-feed ambiguity.
        if (candidates.size > 1 && candidates.any { it.track.latest.source != sample.source }) return
        val local = candidates.filter { origin in it.owners }
        val matches = local.ifEmpty { candidates }
        if (matches.size > 1) return
        val flight = matches.singleOrNull()
        val positionAt = sample.receivedAt.takeIf {
            sample.source == SondeSource.APRS && sample.latitude != null && sample.longitude != null
        }
        if (flight == null) {
            if (flights.size == MAX_TRACKS) flights.removeAt(0)
            val added = Flight(SondeTrack(++sequence, listOf(sample), emptySet(), false), tick)
            added.owners[origin] = Seen(sample.time, tick, positionAt)
            added.updateReporters()
            flights.add(added)
            return
        }

        val track = flight.track
        val sameSecond = sample.measuredAt != null && track.latest.measuredAt != null &&
            sample.time.epochSecond == track.latest.time.epochSecond &&
            (sample.source != track.latest.source || sample.sondeType != track.latest.sondeType)
        if (sample.time < track.latest.time && !sameSecond) {
            // A delayed copy can corroborate an existing point, but cannot advance the flight.
            if (sample.measuredAt == null) return
            if (track.history.none { it.measuredAt == sample.measuredAt && samePayload(it, sample) } &&
                !historicalMatch(flight, sample)) return
        }
        val duplicate = sameSecond || sample.time <= track.latest.time ||
            (sample.measuredAt == null && track.history.any { samePayload(it, sample) })
        val previous = flight.owners[origin]
        if (previous == null) {
            if (flight.owners.size == MAX_OWNERS) return
            flight.owners[origin] = Seen(sample.time, tick, positionAt)
            flight.updateReporters()
        } else if (sample.time > previous.time && (!duplicate || sample.measuredAt != null)) {
            flight.owners[origin] = Seen(sample.time, tick, positionAt ?: previous.positionAt)
            if (positionAt != null) flight.updateReporters()
        } else if (positionAt != null && (previous.positionAt == null || positionAt > previous.positionAt)) {
            flight.owners[origin] = previous.copy(positionAt = positionAt)
            flight.updateReporters()
        }
        if (sample.sondeType != "RS41") flight.specificType = sample.sondeType
        if (duplicate) return

        val points = track.history.takeLast(MAX_POINTS - 1) + sample
        flight.track = flight.track.copy(history = java.util.List.copyOf(points), isStale = false)
        flight.tick = tick
        flights.remove(flight)
        flights.add(flight)
    }

    // A delayed report may describe an earlier point in the same flight.
    // Only attach provenance to one corroborated point in the original measurement
    // second. Never replace the point, adjust either clock, or renew flight freshness.
    private fun historicalMatch(flight: Flight, sample: SondeObservation): Boolean {
        val measured = sample.measuredAt ?: return false
        val latest = flight.track.latest
        if (measured >= latest.time || (sample.serialNumber ?: sample.objectId) !=
            (latest.serialNumber ?: latest.objectId)) return false
        return flight.track.history.singleOrNull { previous ->
            previous.source != sample.source && previous.measuredAt?.epochSecond == measured.epochSecond &&
                corroborated(previous, sample, flight.specificType)
        } != null
    }

    // Cross-feed matches need independent evidence. A valid RS41-style object name
    // may corroborate an explicit serial, but never becomes a serial in the model.
    private fun corroborated(a: SondeObservation, b: SondeObservation, specific: String?): Boolean {
        val first = a.sondeType ?: return false
        val second = b.sondeType ?: return false
        if (a.serialNumber == null && b.serialNumber == null) return false
        if (first != second && (first !in RS41_TYPES || second !in RS41_TYPES)) return false
        if (specific != null && second != "RS41" && specific != second) return false
        if (first != second && first != "RS41" && second != "RS41") return false
        fun identity(s: SondeObservation) = s.serialNumber ?: s.objectId?.takeIf {
            s.sondeType in RS41_TYPES && RS41_ID.matches(it)
        }
        val id = identity(a) ?: return false
        if (id != identity(b) || id.length < 5 || id.none { it.isDigit() }) return false
        if (first in RS41_TYPES && !RS41_ID.matches(id)) return false
        val delta = Duration.between(a.measuredAt ?: return false, b.measuredAt ?: return false).abs()
        if (delta > Duration.ofSeconds(120) || a.latitude == null || b.latitude == null || a.longitude == null || b.longitude == null) return false
        val seconds = delta.seconds
        val lat = requireNotNull(a.latitude)
        val lon = requireNotNull(a.longitude)
        val north = requireNotNull(b.latitude)
        val east = requireNotNull(b.longitude)
        val haversine = sin(Math.toRadians(north - lat) / 2).pow(2) +
            cos(Math.toRadians(lat)) * cos(Math.toRadians(north)) * sin(Math.toRadians(east - lon) / 2).pow(2)
        if (12_742 * asin(sqrt(haversine.coerceIn(0.0, 1.0))) > 0.3 + seconds * 0.2) return false
        val frequencyDelta = a.frequencyMhz?.let { x -> b.frequencyMhz?.let { y -> abs(x - y) } }
        val altitudeDelta = a.altitudeMeters?.let { x -> b.altitudeMeters?.let { y -> abs(x - y) } }
        if (frequencyDelta != null && frequencyDelta > 0.025) return false
        if (altitudeDelta != null && altitudeDelta > 100 + 100 * seconds) return false
        if (a.serialNumber == null || b.serialNumber == null) {
            if (frequencyDelta == null || altitudeDelta == null || delta > Duration.ofSeconds(10)) return false
        }
        return true
    }

    // Without measurement time, compare actual payloads, excluding relay metadata.
    private fun samePayload(a: SondeObservation, b: SondeObservation): Boolean =
        a.copy(source = b.source, reportingStation = b.reportingStation, objectId = b.objectId,
            receivedAt = b.receivedAt, measuredAt = b.measuredAt) == b

    // A serial and model shared by different stations need spatial corroboration.
    // Allow coordinate rounding and the decoder's 200 m/s upper speed bound.
    private fun compatible(a: SondeObservation, b: SondeObservation): Boolean {
        val lat1 = a.latitude ?: return samePayload(a, b)
        val lat2 = b.latitude ?: return false
        val lon1 = a.longitude ?: return false
        val lon2 = b.longitude ?: return false
        val dx = abs(lon1 - lon2)
        val degrees = hypot(lat1 - lat2, min(dx, 360 - dx) * cos(Math.toRadians((lat1 + lat2) / 2)))
        val seconds = abs(Duration.between(a.time, b.time).seconds)
        return degrees * 111_000 <= 1_000 + 200.0 * min(seconds, 1800)
    }

    @Synchronized
    fun refresh() {
        if (closed) return
        expire(nanoTime())
        publish()
    }

    private fun expire(tick: Long) {
        while (retired.isNotEmpty() && tick - retired.values.first().tick >= EXPIRY) {
            retired.remove(retired.keys.first())
        }
        flights.removeAll { flight ->
            val age = tick - flight.tick
            if (age >= EXPIRY) return@removeAll true
            if (age >= STALE && !flight.track.isStale) flight.track = flight.track.copy(isStale = true)
            if (flight.owners.entries.removeIf { tick - it.value.tick >= EXPIRY }) flight.updateReporters()
            flight.owners.isEmpty()
        }
    }

    private fun publish() {
        state.value = java.util.List.copyOf(flights.map { it.track })
    }

    @Synchronized
    override fun close() {
        closed = true
        maintenance.cancel()
        retired.clear()
        flights.clear()
        state.value = emptyList()
    }

    private companion object {
        val RS41_TYPES = setOf("RS41", "RS41-SGP", "RS41-SG", "RS41-SGM")
        val RS41_ID = Regex("[A-Z][0-9]{7}")
        const val MAX_TRACKS = 100
        const val MAX_POINTS = 120 // 100 × 120 = 12,000 observations, including the latest
        const val MAX_OWNERS = 32
        const val MAX_RETIREMENTS = 512
        val STALE = MINUTES.toNanos(2)
        val EXPIRY = MINUTES.toNanos(30)
    }
}
