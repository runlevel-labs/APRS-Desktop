package runlevel.aprs.decoder

import java.time.Instant

enum class SondeSource { APRS, SONDEHUB }

/**
 * One observation, never merged with earlier reports. Missing measurements stay null.
 * The reporting station identifies the uploader, not necessarily the physical RF receiver.
 * Neither the source-local object ID nor a reported serial alone identifies a flight.
 */
data class SondeObservation(
    val source: SondeSource,
    val reportingStation: String?,
    val receivedAt: Instant,
    val measuredAt: Instant?,
    val objectId: String?,
    val serialNumber: String?,
    val sondeType: String?,
    val latitude: Double?,
    val longitude: Double?,
    val altitudeMeters: Double?,
    val horizontalSpeedMps: Double?,
    val courseDegrees: Int?,
    val verticalSpeedMps: Double?,
    val temperatureCelsius: Double?,
    val humidityPercent: Double?,
    val pressureHpa: Double?,
    val frequencyMhz: Double?,
)
