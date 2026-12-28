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
import io.ktor.server.routing.delete
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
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
            get("/sondes") {
                if (call.request.headers[HttpHeaders.Origin] != null && !call.allowLocalAction()) return@get
                if (call.request.headers["X-APRS-Session"] != connection.sessionId) {
                    return@get call.respondError(HttpStatusCode.Conflict, "Bitte die Seite neu laden und erneut versuchen.")
                }
                call.respondSondes(connection)
            }
            get("/operating-mode") {
                if (call.request.headers["X-APRS-Session"] != connection.sessionId) {
                    return@get call.respondError(HttpStatusCode.Conflict, "Bitte die Seite neu laden und erneut versuchen.")
                }
                val previous = call.request.queryParameters["after"]
                val mode = withTimeoutOrNull(20_000) { connection.operatingMode.first { it.name != previous } }
                    ?: connection.operatingMode.value
                call.response.header(HttpHeaders.CacheControl, "no-store")
                call.respondJson(buildJsonObject { put("operatingMode", mode.name) })
            }
            get("/map") {
                call.respondJson(buildJsonObject {
                    put("map", mapSnapshot(connection.snapshot().config, map))
                    putJsonArray("stations") {
                        connection.stations.snapshot().forEach { add(stationSnapshot(it)) }
                    }
                })
            }
            post("/own-station") {
                if (!call.allowSessionAction(connection)) return@post
                if (!call.request.contentType().match(ContentType.Application.Json)) {
                    return@post call.respondError(HttpStatusCode.BadRequest, "Die Einstellungen für die eigene Station sind ungültig.")
                }
                val body = call.receiveChannel().readBuffer(SETTINGS_REQUEST_LIMIT + 1).readByteArray()
                if (body.size > SETTINGS_REQUEST_LIMIT) {
                    return@post call.respondError(HttpStatusCode.PayloadTooLarge, "Die Einstellungen für die eigene Station sind ungültig.")
                }
                val ownStation = try {
                    OwnStation.parse(body.decodeToString(throwOnInvalidSequence = true))
                } catch (_: java.nio.charset.CharacterCodingException) {
                    return@post call.respondError(HttpStatusCode.BadRequest, "Die Einstellungen für die eigene Station sind ungültig.")
                } catch (failure: IllegalArgumentException) {
                    return@post call.respondError(HttpStatusCode.BadRequest, failure.message.orEmpty())
                }
                call.saveOwnStation(connection, ownStation)
            }
            delete("/own-station") {
                if (!call.allowSessionAction(connection)) return@delete
                call.saveOwnStation(connection, null)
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
                try {
                    if (body.size > SETTINGS_REQUEST_LIMIT) {
                        return@post call.respondError(HttpStatusCode.PayloadTooLarge, "Die Verbindungseinstellungen sind zu lang.")
                    }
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
                } finally {
                    body.fill(0)
                }
                call.respondMonitor(connection, packets, map)
            }
            post("/disconnect") {
                if (!call.allowSessionAction(connection)) return@post
                withContext(Dispatchers.IO) { connection.disconnect() }
                call.respondMonitor(connection, packets, map)
            }
            post("/messages/read") {
                call.respondMessageAction(connection, connection.messages::markRead)
            }
            post("/messages/clear") {
                call.respondMessageAction(connection) { through, _ -> connection.clearMessages(through) }
            }
            post("/messages/worldwide") {
                if (!call.allowSessionAction(connection)) return@post
                val enabled = call.request.queryParameters["enabled"]?.toBooleanStrictOrNull()
                    ?: return@post call.respondError(HttpStatusCode.BadRequest, "Bitte den Nachrichtenmonitor ein- oder ausschalten.")
                try {
                    withContext(Dispatchers.IO) { connection.setWorldwideMessages(enabled) }
                } catch (failure: IllegalStateException) {
                    return@post call.respondError(HttpStatusCode.Conflict, failure.message.orEmpty())
                }
                call.respondJson(buildJsonObject {
                    put("worldwideMessages", worldwideMessagesSnapshot(connection.snapshot().worldwideMessages))
                    put("messageInbox", messageInboxSnapshot(connection.messages.snapshot()))
                })
            }
            post("/quit") {
                if (!call.allowSessionAction(connection)) return@post
                call.respondJson(buildJsonObject { put("quitting", true) }, HttpStatusCode.Accepted)
                onQuit()
            }
            post("/reset-filters") {
                if (!call.allowSessionAction(connection)) return@post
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

private suspend fun ApplicationCall.respondSondes(connection: ConnectionManager) {
    val historyId = request.headers.getAll("X-APRS-Sonde-History")?.singleOrNull()?.toLongOrNull()?.takeIf { it > 0 }
    respondJson(connection.sondeData(request.headers["X-APRS-Sonde-Map"] == "1", historyId))
}

private fun ApplicationCall.localAuthority() = "127.0.0.1:${request.local.localPort}"

private suspend fun ApplicationCall.allowLocalAction(): Boolean {
    if (request.headers[HttpHeaders.Origin] == "http://${localAuthority()}") return true
    respondError(HttpStatusCode.Forbidden, "Bitte die Aktion direkt im Programmfenster ausführen.")
    return false
}

private suspend fun ApplicationCall.allowSessionAction(connection: ConnectionManager): Boolean {
    if (!allowLocalAction()) return false
    if (request.headers["X-APRS-Session"] == connection.sessionId) return true
    respondError(HttpStatusCode.Conflict, "Bitte die Seite neu laden und erneut versuchen.")
    return false
}

private suspend fun ApplicationCall.saveOwnStation(connection: ConnectionManager, value: OwnStation?) {
    try {
        withContext(Dispatchers.IO) { connection.saveOwnStation(value) }
    } catch (failure: IllegalStateException) {
        return respondError(HttpStatusCode.Conflict, failure.message.orEmpty())
    } catch (_: IOException) {
        return respondError(HttpStatusCode.InternalServerError, "Der Stationsstandort konnte nicht gespeichert werden.")
    }
    val snapshot = connection.snapshot()
    respondJson(buildJsonObject {
        put("ownStation", snapshot.ownStation?.snapshot() ?: JsonNull)
    })
}

private suspend fun ApplicationCall.respondMessageAction(connection: ConnectionManager, action: (Long, Set<Long>?) -> Unit) {
    if (!allowSessionAction(connection)) return
    val through = request.queryParameters["through"]?.toLongOrNull()?.takeIf { it >= 0 }
        ?: return respondError(HttpStatusCode.BadRequest, "Bitte die Seite neu laden und erneut versuchen.")
    val requested = request.queryParameters.getAll("sequence")
    if (requested != null && requested.size > MessageStore.CAPACITY) {
        return respondError(HttpStatusCode.BadRequest, "Bitte die Seite neu laden und erneut versuchen.")
    }
    val sequences = requested?.map { value ->
        value.toLongOrNull()?.takeIf { it > 0 }
            ?: return respondError(HttpStatusCode.BadRequest, "Bitte die Seite neu laden und erneut versuchen.")
    }?.toSet()
    action(through, sequences)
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
                put("unread", entry.unread)
                put("recipient", entry.message.recipient)
                put("type", when {
                    entry.foreign -> "FOREIGN"
                    entry.ownOutgoing -> "OWN_OUTGOING"
                    else -> entry.message.type.name
                })
                put("direction", if (entry.ownOutgoing) "outgoing" else "incoming")
                put("text", entry.message.text)
                put("id", entry.message.id)
            }
        }
    }
}

private fun worldwideMessagesSnapshot(status: WorldwideMessagesStatus) = buildJsonObject {
    put("enabled", status.enabled)
    put("state", status.state.name)
    put("filterRejected", status.filterRejected)
}

private suspend fun ApplicationCall.respondMonitor(connection: ConnectionManager, packets: PacketStore, map: MapConfiguration) {
    val (config, status, settingsWarning, diagnostics, worldwideMessages, ownStation, operatingMode) =
        connection.snapshot()
    val packetSnapshot = packets.monitorSnapshot()
    respondJson(buildJsonObject {
        putReceptionSettings(config)
        put("callsign", config.callsign)
        put("ownStation", ownStation?.snapshot() ?: JsonNull)
        put("operatingMode", operatingMode.name)
        put("sessionId", connection.sessionId)
        put("status", status.state.name)
        put("detail", status.detail)
        put("settingsWarning", settingsWarning)
        put("endpoint", diagnostics.target?.endpoint ?: config.endpoint)
        put("filter", config.filter)
        put("capacity", PacketStore.CAPACITY)
        put("packetsLastMinute", packetSnapshot.packetsLastMinute)
        putJsonObject("diagnostics") {
            put("targetEndpoint", diagnostics.target?.endpoint)
            put("serverRole", diagnostics.target?.role?.name)
            put("lastError", diagnostics.lastError?.cause?.name)
            put("failedEndpoint", diagnostics.lastError?.endpoint)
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
        put("worldwideMessages", worldwideMessagesSnapshot(worldwideMessages))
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
