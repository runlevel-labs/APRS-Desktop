package runlevel.aprs

import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import runlevel.aprs.decoder.SondeObservation

private fun JsonObjectBuilder.putTelemetry(sample: SondeObservation) {
    put("receivedAt", sample.receivedAt.toString())
    put("measuredAt", sample.measuredAt?.toString())
    put("altitudeMeters", sample.altitudeMeters)
    put("horizontalSpeedMps", sample.horizontalSpeedMps)
    put("verticalSpeedMps", sample.verticalSpeedMps)
    put("temperatureCelsius", sample.temperatureCelsius)
    put("humidityPercent", sample.humidityPercent)
    put("pressureHpa", sample.pressureHpa)
}

/** Project only the requested track's measurements. Map trails remain independent. */
internal fun sondeSnapshot(
    tracks: List<SondeTrack>,
    withMap: Boolean = false, historyId: Long? = null,
) = buildJsonObject {
    putJsonArray("sondes") {
        for (track in tracks.sortedBy { it.id }) {
            val sample = track.latest
            addJsonObject {
                put("id", track.id)
                if (track.id == historyId) {
                    putJsonArray("history") {
                        for (point in track.history) addJsonObject { putTelemetry(point) }
                    }
                }
                if (withMap) {
                    putJsonObject("aprsPositions") {
                        track.aprsPositions.forEach { (key, at) -> put(key, at.toString()) }
                    }
                    putJsonArray("trail") {
                        for (point in track.history) addJsonArray {
                            add(JsonPrimitive(point.latitude))
                            add(JsonPrimitive(point.longitude))
                            add(JsonPrimitive(point.verticalSpeedMps))
                        }
                    }
                }
                put("stale", track.isStale)
                put("source", sample.source.name)
                putJsonArray("sources") { track.sources.sortedBy { it.name }.forEach { add(it.name) } }
                put("reportingStation", sample.reportingStation)
                putJsonArray("reportingStations") { track.reportingStations.sorted().forEach { add(it) } }
                putTelemetry(sample)
                put("serialNumber", sample.serialNumber)
                put("objectId", sample.objectId)
                put("sondeType", sample.sondeType)
                put("latitude", sample.latitude)
                put("longitude", sample.longitude)
                put("courseDegrees", sample.courseDegrees)
                put("frequencyMhz", sample.frequencyMhz)
            }
        }
    }
}
