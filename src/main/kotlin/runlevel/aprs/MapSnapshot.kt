package runlevel.aprs

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import runlevel.aprs.decoder.AprsPosition
import java.time.Instant
import java.util.Locale

private const val WEB_MERCATOR_LIMIT = 85.0511287798066
private val DECIMAL = Regex("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)")

internal fun mapSnapshot(config: AprsConfig, map: MapConfiguration): JsonObject = buildJsonObject {
    put("warning", map.warning)
    map.provider?.let { provider ->
        putJsonObject("tiles") {
            put("url", provider.tileUrl)
            put("attribution", provider.attribution)
            put("attributionUrl", provider.attributionUrl)
            put("maxZoom", provider.maxZoom)
            put("reportUrl", provider.reportUrl)
        }
    }
    putJsonArray("areas") {
        for (rule in config.filter.split(' ')) {
            val area = rule.split('/')
            if (area.size != 4 || area.first() != "r") continue
            if (!area.drop(1).all(DECIMAL::matches)) continue
            val lat = area[1].toDoubleOrNull()?.takeIf { it in -WEB_MERCATOR_LIMIT..WEB_MERCATOR_LIMIT } ?: continue
            val lon = area[2].toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: continue
            val radius = area[3].toDoubleOrNull()?.takeIf { it > 0 && it <= 20_000 } ?: continue
            addJsonObject {
                put("latitude", lat)
                put("longitude", lon)
                put("radiusKm", radius)
            }
        }
    }
}

internal fun stationSnapshot(record: StationRecord): JsonObject = buildJsonObject {
    val type = record.type.name
    val name = record.name
    val position = record.position
    val positionTime = record.positionReceivedAt
    put("key", if (name == null) "station:${record.source.displayName.removeSuffix("-0")}" else "${type.lowercase(Locale.ROOT)}:$name")
    put("callsign", record.source.callsign)
    put("ssid", record.source.ssid)
    put("name", name)
    put("type", type)
    put("receivedAt", record.receivedAt.toString())
    put("positionReceivedAt", positionTime?.toString())
    put("comment", record.comment)
    put("latitude", position?.latitude)
    put("longitude", position?.longitude)
    put("symbol", position?.symbol?.toString())
    put("symbolTable", position?.symbolTable?.toString())
    put("overlay", position?.overlay?.toString())
    put("speedKmh", position?.speedKmh)
    put("courseDegrees", position?.courseDegrees)
    put("altitudeMeters", position?.altitudeMeters)
    put("ambiguousDigits", position?.ambiguousDigits ?: 0)
    put("mappable", isMappable(position, positionTime))
    record.weather?.let { observation ->
        val wx = observation.measurements
        putJsonObject("weather") {
            put("receivedAt", observation.receivedAt.toString())
            put("temperatureCelsius", wx.temperatureCelsius)
            put("humidityPercent", wx.humidityPercent)
            put("pressureHpa", wx.pressureHpa)
            put("windDirectionDegrees", wx.windDirectionDegrees)
            put("windSpeedKmh", wx.windSpeedKmh)
            put("windGustKmh", wx.windGustKmh)
            put("rainLastHourMm", wx.rainLastHourMm)
            put("rainLast24HoursMm", wx.rainLast24HoursMm)
            put("rainSinceMidnightMm", wx.rainSinceMidnightMm)
        }
    }
}

private fun isMappable(position: AprsPosition?, receivedAt: Instant?): Boolean =
    position != null && receivedAt != null && position.ambiguousDigits == 0 &&
        position.latitude?.let { it in -WEB_MERCATOR_LIMIT..WEB_MERCATOR_LIMIT } == true &&
        position.longitude?.let { it in -180.0..180.0 } == true
