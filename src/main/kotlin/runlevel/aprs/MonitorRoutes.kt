package runlevel.aprs

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.http.content.staticResources
import io.ktor.server.request.contentType
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

private const val SETTINGS_REQUEST_LIMIT = 4096L

internal fun Application.monitorRoutes(
    connection: ConnectionManager,
    packets: PacketStore,
    map: MapConfiguration,
    onQuit: () -> Unit,
) {
    intercept(ApplicationCallPipeline.Plugins) {
        call.response.header(APP_ID_HEADER, monitorAppId)
        call.response.header("Content-Security-Policy", map.contentSecurityPolicy)
        call.response.header("Referrer-Policy", "strict-origin-when-cross-origin")
    }
    routing {
        route("/api") {
            intercept(ApplicationCallPipeline.Plugins) {
                if (call.request.headers[HttpHeaders.Host] != call.localAuthority()) {
                    call.respondError(HttpStatusCode.Forbidden, "Bitte $APP_NAME über 127.0.0.1 öffnen.")
                    finish()
                }
            }
            get("/monitor") {
                call.respondMonitor(connection, packets, map)
            }
            get("/map") {
                call.respondJson(buildJsonObject {
                    put("map", mapSnapshot(connection.snapshot().config, map))
                    putJsonArray("stations") {
                        connection.stations.snapshot().forEach { add(stationSnapshot(it)) }
                    }
                })
            }
            get("/places") {
                val query = call.request.queryParameters["q"].orEmpty()
                val places = try {
                    withContext(Dispatchers.IO) { PlaceCatalog.bundled.search(query) }
                } catch (failure: IllegalArgumentException) {
                    return@get call.respondError(HttpStatusCode.BadRequest, failure.message.orEmpty())
                } catch (_: IOException) {
                    return@get call.respondError(HttpStatusCode.ServiceUnavailable, "Das lokale Ortsverzeichnis ist momentan nicht verfügbar.")
                }
                call.respondJson(buildJsonObject {
                    putJsonArray("places") {
                        for (place in places) {
                            addJsonObject {
                                put("name", place.name)
                                put("country", place.country)
                                put("region", place.region)
                                put("postalCode", place.postalCode)
                                put("latitude", place.latitude)
                                put("longitude", place.longitude)
                            }
                        }
                    }
                })
            }
            post("/connect") {
                if (!call.allowLocalAction()) return@post
                val session = call.request.headers["X-APRS-Session"]
                if (session != connection.sessionId) {
                    return@post call.respondError(
                        HttpStatusCode.Conflict, "Bitte das eigene Rufzeichen nach dem Programmstart erneut eingeben.",
                    )
                }
                if (!call.request.contentType().match(ContentType.Application.Json)) {
                    return@post call.respondError(HttpStatusCode.BadRequest, "Die Verbindungseinstellungen konnten nicht gelesen werden.")
                }
                val body = call.receiveChannel().readBuffer(SETTINGS_REQUEST_LIMIT + 1).readByteArray()
                if (body.size > SETTINGS_REQUEST_LIMIT) {
                    return@post call.respondError(HttpStatusCode.PayloadTooLarge, "Die Verbindungseinstellungen sind zu lang.")
                }
                try {
                    withContext(Dispatchers.IO) { connection.connect(body.decodeToString()) }
                } catch (failure: IllegalArgumentException) {
                    return@post call.respondError(HttpStatusCode.BadRequest, failure.message.orEmpty())
                } catch (failure: IllegalStateException) {
                    return@post call.respondError(HttpStatusCode.Conflict, failure.message.orEmpty())
                } catch (_: IOException) {
                    return@post call.respondError(
                        HttpStatusCode.InternalServerError,
                        "Die Einstellungen konnten nicht gespeichert werden. Bitte den Zugriff auf den lokalen Einstellungsordner prüfen.",
                    )
                }
                call.respondMonitor(connection, packets, map)
            }
            post("/disconnect") {
                if (!call.allowLocalAction()) return@post
                withContext(Dispatchers.IO) { connection.disconnect() }
                call.respondMonitor(connection, packets, map)
            }
            post("/messages/read") {
                call.respondMessageAction(connection, connection.messages::markRead)
            }
            post("/messages/clear") {
                call.respondMessageAction(connection, connection.messages::clear)
            }
            post("/quit") {
                if (!call.allowLocalAction()) return@post
                if (call.request.headers["X-APRS-Session"] != connection.sessionId) {
                    return@post call.respondError(HttpStatusCode.Conflict, "Bitte die Seite neu laden und erneut versuchen.")
                }
                call.respondJson(buildJsonObject { put("quitting", true) }, HttpStatusCode.Accepted)
                onQuit()
            }
            post("/reset-filters") {
                if (!call.allowLocalAction()) return@post
                try {
                    withContext(Dispatchers.IO) { connection.resetFilters() }
                } catch (failure: IllegalStateException) {
                    return@post call.respondError(HttpStatusCode.Conflict, failure.message.orEmpty())
                } catch (_: IOException) {
                    return@post call.respondError(
                        HttpStatusCode.InternalServerError,
                        "Die Empfangsfilter konnten nicht zurückgesetzt werden. Bitte den Zugriff auf den lokalen Einstellungsordner prüfen.",
                    )
                }
                call.respondMonitor(connection, packets, map)
            }
        }
        staticResources("/", "web")
    }
}

private fun ApplicationCall.localAuthority() = "127.0.0.1:${request.local.localPort}"

private suspend fun ApplicationCall.allowLocalAction(): Boolean {
    if (request.headers[HttpHeaders.Origin] == "http://${localAuthority()}") return true
    respondError(HttpStatusCode.Forbidden, "Bitte die Aktion direkt im Programmfenster ausführen.")
    return false
}

private suspend fun ApplicationCall.respondMessageAction(connection: ConnectionManager, action: (Long) -> Unit) {
    if (!allowLocalAction()) return
    if (request.headers["X-APRS-Session"] != connection.sessionId) {
        return respondError(HttpStatusCode.Conflict, "Bitte die Seite neu laden und erneut versuchen.")
    }
    val through = request.queryParameters["through"]?.toLongOrNull()?.takeIf { it >= 0 }
        ?: return respondError(HttpStatusCode.BadRequest, "Bitte die Seite neu laden und erneut versuchen.")
    action(through)
    respondJson(messageInboxSnapshot(connection.messages.snapshot()))
}

private fun messageInboxSnapshot(inbox: MessageInbox) = buildJsonObject {
    put("revision", inbox.revision)
    put("through", inbox.through)
    put("unread", inbox.unread)
    putJsonArray("entries") {
        for (entry in inbox.entries) {
            addJsonObject {
                put("sequence", entry.sequence)
                put("receivedAt", entry.receivedAt.toString())
                put("sender", entry.sender)
                put("recipient", entry.message.recipient)
                put("type", entry.message.type.name)
                put("text", entry.message.text)
                put("id", entry.message.id)
            }
        }
    }
}

private suspend fun ApplicationCall.respondMonitor(connection: ConnectionManager, packets: PacketStore, map: MapConfiguration) {
    val (config, status, settingsWarning, diagnostics) = connection.snapshot()
    val packetSnapshot = packets.monitorSnapshot()
    respondJson(buildJsonObject {
        putReceptionSettings(config)
        put("callsign", config.callsign)
        put("sessionId", connection.sessionId)
        put("status", status.state.name)
        put("detail", status.detail)
        put("settingsWarning", settingsWarning)
        put("endpoint", config.endpoint)
        put("filter", config.filter)
        put("capacity", PacketStore.CAPACITY)
        put("packetsLastMinute", packetSnapshot.packetsLastMinute)
        putJsonObject("diagnostics") {
            put("tcpConnected", diagnostics.tcpConnected)
            put("remoteEndpoint", diagnostics.remoteEndpoint)
            put("serverName", diagnostics.serverName)
            put("loginState", diagnostics.loginState.name)
            put("loginLine", diagnostics.loginLine)
            put("loginResponse", diagnostics.loginResponse)
            put("requestedFilter", diagnostics.requestedFilter)
            put("activeFilter", diagnostics.activeFilter)
            put("filterState", diagnostics.filterState.name)
            put("receivedBytes", diagnostics.receivedBytes)
            put("receivedPackets", diagnostics.receivedPackets)
            put("currentConnectionPackets", diagnostics.currentConnectionPackets)
            put("lastServerResponse", diagnostics.lastServerResponse)
            put("reconnectAttempts", diagnostics.reconnectAttempts)
        }
        put("map", mapSnapshot(config, map))
        put("messageInbox", messageInboxSnapshot(connection.messages.snapshot()))
        putJsonArray("stations") {
            connection.stations.snapshot().forEach { add(stationSnapshot(it)) }
        }
        putJsonArray("packets") {
            for (packet in packetSnapshot.packets) {
                addJsonObject {
                    put("receivedAt", packet.receivedAt.toString())
                    put("raw", packet.raw)
                }
            }
        }
    })
}

private suspend fun ApplicationCall.respondError(status: HttpStatusCode, message: String) =
    respondJson(buildJsonObject { put("error", message) }, status)

private suspend fun ApplicationCall.respondJson(data: JsonObject, status: HttpStatusCode = HttpStatusCode.OK) {
    response.header(HttpHeaders.CacheControl, "no-store")
    respondText(data.toString(), ContentType.Application.Json, status)
}
