package runlevel.aprs

import kotlinx.serialization.SerializationException

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

internal class SettingsStore(private val file: Path) {
    fun load(defaults: AprsConfig): AprsConfig? {
        val saved = try {
            Files.readString(file)
        } catch (_: NoSuchFileException) {
            return null
        }
        val settings = readSettings(saved)
        if ("callsign" in settings) write(JsonObject(settings - "callsign"))
        return settings.toConfig(defaults, "")
    }

    fun save(config: AprsConfig) {
        write(buildJsonObject { putReceptionSettings(config) })
    }

    private fun write(settings: JsonObject) {
        Files.createDirectories(file.parent)
        val temporary = Files.createTempFile(file.parent, "settings-", ".tmp")
        try {
            Files.writeString(temporary, settings.toString())
            try {
                Files.move(temporary, file, ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, file, REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    companion object {
        val portableDirectory: Path? = System.getProperty("runlevel.aprs.portableDataDir")
            ?.let { Path.of(it).toAbsolutePath().normalize() }

        fun forCurrentUser() = SettingsStore(userDirectory().resolve("settings.json"))

        fun userDirectory(): Path {
            portableDirectory?.let { return it }
            val home = Path.of(System.getProperty("user.home"))
            val directory = if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
                val local = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let(Path::of)
                    ?: home.resolve("AppData/Local")
                local.resolve("Runlevel/APRS Desktop")
            } else {
                val local = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }?.let(Path::of)
                    ?: home.resolve(".config")
                local.resolve("runlevel-aprs-desktop")
            }
            return directory
        }
    }
}

private fun readSettings(text: String): JsonObject {
    val parsed = try {
        Json.parseToJsonElement(text)
    } catch (failure: SerializationException) {
        throw IllegalArgumentException("Die Verbindungseinstellungen haben ein ungültiges Format.", failure)
    }
    return parsed as? JsonObject
        ?: throw IllegalArgumentException("Die Verbindungseinstellungen haben ein ungültiges Format.")
}

internal fun parseConnectionSettings(text: String, endpoint: AprsConfig): AprsConfig {
    val settings = readSettings(text)
    return settings.toConfig(endpoint, settings.read("callsign"))
}

private fun JsonObject.read(name: String): String {
    val value = this[name] ?: return ""
    require(value is JsonPrimitive && value.isString) { "Die Verbindungseinstellungen haben ein ungültiges Format." }
    return value.content
}

private fun JsonObject.toConfig(endpoint: AprsConfig, callsign: String): AprsConfig {
    val area = ReceptionArea.parse(
        read("latitude"), read("longitude"), read("radiusKm"), read("placeName"), read("postalCode"),
    )
    return AprsConfig(callsign, read("watch"), read("customFilter"), endpoint.host, endpoint.port, area)
}

internal fun JsonObjectBuilder.putReceptionSettings(config: AprsConfig) {
    put("watch", config.watch)
    put("customFilter", config.customFilter)
    put("latitude", config.area?.latitude.orEmpty())
    put("longitude", config.area?.longitude.orEmpty())
    put("radiusKm", config.area?.radiusKm?.toString().orEmpty())
    put("placeName", config.area?.placeName.orEmpty())
    put("postalCode", config.area?.postalCode.orEmpty())
}
