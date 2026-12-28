import { ToolWindows } from "./tool-windows.js";
import { DesktopControls } from "./desktop-controls.js";
import { applyLanguage, errorText, locale, numeric, serverText, t, time } from "./i18n.js";
import { MapView } from "./map-view.js";
import { MessagesView } from "./messages-view.js";
import { SondesView } from "./sondes-view.js";
import { SondeMap } from "./sonde-map.js";
import { favoriteKey, MapPreferences, StationFollow } from "./map-preferences.js";
import { OwnStationView } from "./own-station.js";
import { PlaceSearch } from "./place-search.js";
import { coordinates, stationCategories, stationCoordinates, stationIcon, stationName } from "./station-format.js";
import { StationSidebar } from "./station-sidebar.js";

const statusCopy = {
    DISCONNECTED: ["statusDisconnected", "statusDisconnectedHelp"],
    CONNECTING: ["statusConnecting", "statusConnectingHelp"],
    CONNECTED: ["statusConnected"],
    RETRYING: ["statusRetrying"],
    UNAVAILABLE: ["statusUnavailable", "statusUnavailableHelp"],
};
const elements = Object.fromEntries(
    ["connection-form", "callsign", "watch", "custom-filter", "filter-options", "connect", "disconnect", "reset-filters",
        "radius", "latitude", "longitude", "latitude-field", "longitude-field", "area-hint", "active-filter",
        "settings-toggle", "reception-settings", "active-callsign", "last-packet", "no-filter", "packet-monitor",
        "status", "detail", "warning", "endpoint", "form-error", "count", "empty", "packet-scroll", "packets",
        "stop-follow", "follow-status", "station-category", "symbol-legend", "map-save-warning",
        "selected-place", "saved-area", "saved-extra-filter", "form-feedback", "packet-rate",
        "reception-diagnostics", "tracking-hint", "quit-dialog", "quit-confirm", "quit-error", "info-dialog", "closed-screen",
        "desk", "station-summary", "station-details-view", "station-details-heading", "station-details-body", "open-station-details",
        "station-sidebar", "messages-panel"]
        .map((id) => [id, document.getElementById(id)]),
);
const fields = [elements.callsign, elements.watch, elements["custom-filter"], elements.latitude, elements.longitude];
const diagnosticFields = Object.fromEntries(
    ["tcp", "server", "failover", "error", "login", "login-line", "login-response", "filter", "data", "bytes", "packets", "response", "reconnects"]
        .map((key) => [key, document.getElementById(`diag-${key}`)]),
);
const callsignPattern = /^ *[A-Za-z0-9]{3,6}(?:-(?:[0-9]|1[0-5]))? *$/;
const preferences = new MapPreferences(() => showMessage(elements["map-save-warning"], t("mapSaveWarning")));
const follow = new StationFollow();
const map = new MapView(selectStation, preferences);
const ownStation = new OwnStationView(map, {
    save: saveOwnStation, showMap: () => navigate("map"), showSettings: () => navigate("settings"), stopFollowing,
});
const sidebar = new StationSidebar(selectStation, centerStation, changeFollow, toggleFavorite, preferences.favorites);
const messages = new MessagesView(request, changeWorldwideMessages);
const flights = new SondeMap(map, () => {
    navigate("map");
    if (follow.key) stopFollowing();
    window.focus();
    map.panel.scrollIntoView({ block: "nearest" });
}, renderStations);
const sondes = new SondesView(document.getElementById("sondes-panel"), request, flights, () => latestMonitor?.sessionId);
const tools = new ToolWindows({
    sondes: {
        title: "sondes.title", nodes: [sondes.panel], width: 1120, height: 780,
        onOpen: () => sondes.open(latestMonitor?.sessionId), onClose: () => sondes.close(),
    },
    packets: {
        title: "rawMonitor", nodes: [elements["packet-monitor"]], width: 940, height: 520,
        onOpen: () => showPackets(latestPackets),
    },
    diagnosis: {
        title: "diagnostics", nodes: [elements["reception-diagnostics"]], width: 780, height: 540,
    },
    messages: {
        title: "messages.title", nodes: [elements["messages-panel"]], width: 1120, height: 760,
        onOpen: (doc) => messages.opened(doc), onClose: (doc) => messages.closed(doc),
    },
});
const placeSearch = new PlaceSearch(request, (place) => {
    elements.radius.value ||= "50";
    elements.latitude.value = displayCoordinate(place.latitude);
    elements.longitude.value = displayCoordinate(place.longitude);
    selectedPlace = { name: place.name, postalCode: place.postalCode || "" };
    dirty = true;
    clearFormError();
    showReceptionArea();
    previewReceptionArea();
    elements.radius.focus();
});
let latestMonitor;
let renderedPackets = "";
let latestPackets = [];
let state = "LOADING";
let pending = false;
let dirty = false;
let selectedPlace;
let revision = 0;
let view = "map";
let stopped = false;
let fetchingTimer;
let formError;
let formFeedback;
let modeWatch;
const desktop = new DesktopControls({
    onLanguage: updateLanguage,
    onFont: () => tools.updateFont(),
    onMarkerLabels: (visible) => {
        map.setLabelsVisible(visible);
        ownStation.renderMarker();
    },
    onNavigate: navigate,
});
map.setLabelsVisible(desktop.labels.checked);

function setText(element, value) {
    if (element.textContent !== value) element.textContent = value;
}

function showMessage(element, message) {
    setText(element, message);
    element.hidden = !message;
}

function centerStation(key) {
    // The APRS list retains its original centering target even when the sonde layer covers that report.
    const row = flights.enabled && latestMonitor?.stations.find(station => station.key === key);
    const point = row && flights.represents(row) && stationCoordinates(row);
    if (point) map.map.panTo(point, { animate: false });
    else map.center(key);
}

function selectStation(key, fromList = false) {
    if (ownStation.selecting) return;
    sidebar.select(key);
    map.select(key);
    showTrackingHint();
    if (fromList && view === "details" && window.matchMedia("(max-width: 960px)").matches) {
        elements["station-details-heading"].focus();
    }
}

function changeFollow(station) {
    if (station?.key === follow.key) {
        stopFollowing();
        return;
    }
    const point = follow.start(station);
    if (!point) return;
    renderStations();
    map.follow(point);
}

function stopFollowing() {
    follow.stop();
    renderStations();
}

function toggleFavorite(key) {
    if (!key?.startsWith("station:") || favoriteKey(key.slice(8)) !== key) return;
    preferences.toggle(key);
    renderStations();
}

function renderStations() {
    if (!latestMonitor) return;
    const { stations, point } = follow.update(latestMonitor.stations);
    const category = elements["station-category"].value;
    const favorites = new Set(preferences.favorites);
    const entries = [];
    for (const station of stations) {
        const favorite = favorites.delete(station.key);
        entries.push(favorite ? { ...station, favorite } : station);
    }
    for (const key of favorites) {
        const [callsign, ssid] = key.slice(8).split("-");
        entries.push({ key, callsign, ssid, type: "FAVORITE", favorite: true });
    }
    const visible = category ? entries.filter(station => stationIcon(station) === category) : entries;
    visible.sort((a, b) => Number(Boolean(b.favorite)) - Number(Boolean(a.favorite)));
    const now = Date.now();
    map.update({ ...latestMonitor, stations: flights.enabled ? visible.filter(row => !flights.represents(row)) : visible }, now);
    if (!ownStation.selecting && point && visible.some(station => station.key === follow.key)) map.follow(point);
    updateOwnStation();
    const origin = latestMonitor.radiusKm && latestMonitor.latitude !== "" && latestMonitor.longitude !== ""
        ? coordinates(Number(latestMonitor.latitude), Number(latestMonitor.longitude)) : null;
    sidebar.update(visible, follow.key, now, origin);
    showTrackingHint();
    elements["stop-follow"].hidden = !follow.key;
    const tracked = follow.lastPosition;
    showMessage(elements["follow-status"], tracked
        ? t("following", { station: stationName(tracked), time: time(tracked.positionReceivedAt, true) })
        : "");
}

function updateOwnStation() {
    const callsign = callsignPattern.test(elements.callsign.value) ? elements.callsign.value.trim().toUpperCase().replace(/-0$/, "") : "";
    const reception = latestMonitor?.radiusKm ? { latitude: latestMonitor.latitude, longitude: latestMonitor.longitude } : null;
    ownStation.update(latestMonitor?.ownStation, callsign, reception, ownStationAvailable());
}

function ownStationAvailable() {
    return Boolean(latestMonitor?.sessionId && !pending && state !== "UNAVAILABLE");
}

function showSettings(show) {
    elements["reception-settings"].hidden = !show;
    elements["settings-toggle"].setAttribute("aria-expanded", String(show));
    setText(elements["settings-toggle"], t(show ? "settingsClose" : "settingsOpen"));
    if (!show) {
        if (view === "settings") activateView("map");
    }
}

function syncControls() {
    const active = ["CONNECTING", "CONNECTED", "RETRYING"].includes(state);
    const unavailable = state === "LOADING" || state === "UNAVAILABLE";
    elements.connect.disabled = pending || active || unavailable || !callsignPattern.test(elements.callsign.value);
    elements.disconnect.disabled = pending || !active;
    elements.disconnect.hidden = !active;
    elements["reset-filters"].disabled = pending || unavailable;
    elements.radius.disabled = pending || active || unavailable;
    placeSearch.setDisabled(pending || active || unavailable);
    fields.forEach((field) => {
        field.readOnly = active;
        field.disabled = pending || unavailable;
    });
    ownStation.setReady(ownStationAvailable());
    renderOperatingMode();
}

function showReceptionArea() {
    const show = Boolean(elements.radius.value);
    ["latitude-field", "longitude-field", "area-hint"].forEach((id) => { elements[id].hidden = !show; });
    const place = show && placeLabel(selectedPlace?.postalCode, selectedPlace?.name);
    showMessage(elements["selected-place"], place ? t("selectedPlace", { place }) : "");
}

function placeLabel(postalCode, name) {
    return [postalCode, name].filter(Boolean).join(" ");
}

function displayCoordinate(value) {
    return locale === "de-DE" ? String(value).replace(".", ",") : String(value);
}

function previewReceptionArea() {
    // Connection settings remain authoritative on the server. Validate only the map preview here.
    const decimal = /^[+-]?(?:[0-9]{1,3}(?:[.,][0-9]{1,12})?|[.,][0-9]{1,12})$/;
    const params = [elements.latitude.value.trim(), elements.longitude.value.trim()];
    const point = params.every((value) => decimal.test(value))
        ? coordinates(...params.map((value) => Number(value.replace(",", ".")))) : null;
    const radiusKm = Number(elements.radius.value);
    map.previewArea(point && radiusKm ? { latitude: point[0], longitude: point[1], radiusKm } : null);
}

function showStatus(nextState, detail, diagnostics) {
    state = nextState;
    const [labelKey, fallback] = statusCopy[state];
    let label = t(labelKey);
    const awaitingData = state === "CONNECTED" && diagnostics?.currentConnectionPackets === 0;
    elements.status.dataset.state = awaitingData ? "WAITING_FOR_DATA" : state;
    if (awaitingData) label = t("statusWaitingData");
    if (state === "CONNECTING" && diagnostics?.tcpConnected) label = t("statusTcp");
    setText(elements.status, label);
    const message = state === "RETRYING"
        ? [detail, t("statusRetryingHelp")].filter(Boolean).join(" ")
        : (detail || (fallback ? t(fallback) : ""));
    showMessage(elements.detail, message);
    syncControls();
}

function renderDiagnostics(diagnostics) {
    const number = (value) => Number.isFinite(value) ? numeric(value) : "–";
    const filter = diagnostics?.requestedFilter;
    const filterState = diagnostics?.filterState;
    const filterValue = filterState === "CONFIRMED" ? diagnostics.activeFilter
        : filterState === "REJECTED" && filter ? filter + " · " : filter;
    const filterLabel = filterState ? t("filter." + filterState, { filter: filterValue }) : "";
    const peer = [diagnostics?.tcpConnected && diagnostics.targetEndpoint, diagnostics?.serverName,
        diagnostics?.remoteEndpoint].filter(Boolean).join(" · ");
    const role = diagnostics?.serverRole ? t("serverRole." + diagnostics.serverRole) : "";
    const values = {
        tcp: t(diagnostics?.tcpConnected ? "statusConnected" : "statusDisconnected"),
        server: peer && !diagnostics?.tcpConnected ? t("previousServer", { value: peer }) : peer,
        failover: role && !diagnostics.tcpConnected
            ? t("serverTarget", { role, endpoint: diagnostics.targetEndpoint }) : role,
        error: diagnostics?.lastError
            ? [diagnostics.failedEndpoint, t("connectionError." + diagnostics.lastError)].join(" · ") : "",
        login: diagnostics?.loginState ? t("login." + diagnostics.loginState) : "",
        "login-line": diagnostics?.loginLine?.replace(/\r\n$/, " [CRLF]"),
        "login-response": diagnostics?.loginResponse,
        filter: filter && !diagnostics?.tcpConnected ? t("previousFilter", { value: filterLabel }) : filterLabel,
        data: t(diagnostics?.tcpConnected
            ? (diagnostics.currentConnectionPackets > 0 ? "dataReceived" : "dataWaiting") : "dataInactive"),
        bytes: number(diagnostics?.receivedBytes),
        packets: number(diagnostics?.receivedPackets),
        response: diagnostics?.lastServerResponse,
        reconnects: number(diagnostics?.reconnectAttempts),
    };
    for (const [key, element] of Object.entries(diagnosticFields)) setText(element, values[key] || "–");
}

function render(monitor) {
    if (latestMonitor?.sessionId && latestMonitor.sessionId !== monitor.sessionId) {
        elements.callsign.value = "";
    }
    if (!dirty) {
        elements.callsign.value = monitor.callsign;
        const filter = elements["custom-filter"];
        if ((monitor.customFilter && filter.value !== monitor.customFilter) ||
            (monitor.watch && elements.watch.value !== monitor.watch)) elements["filter-options"].open = true;
        elements.watch.value = monitor.watch;
        filter.value = monitor.customFilter;
        elements.radius.value = monitor.radiusKm;
        elements.latitude.value = displayCoordinate(monitor.latitude);
        elements.longitude.value = displayCoordinate(monitor.longitude);
        selectedPlace = { name: monitor.placeName || "", postalCode: monitor.postalCode || "" };
        showReceptionArea();
    }
    const detail = monitor.status === "DISCONNECTED" && monitor.callsign
        ? t("statusReconnectHelp")
        : serverText(monitor.detail);
    showStatus(monitor.status, detail, monitor.diagnostics);
    renderDiagnostics(monitor.diagnostics);
    showMessage(elements.warning, serverText(monitor.settingsWarning));
    setText(elements.endpoint, monitor.endpoint);
    setText(elements["active-callsign"], monitor.callsign || "–");
    const lastPacket = monitor.packets[0]?.receivedAt;
    setText(elements["last-packet"], time(lastPacket));
    setText(elements["packet-rate"], Number.isFinite(monitor.packetsLastMinute) ? numeric(monitor.packetsLastMinute) : "–");
    showMessage(elements["active-filter"], monitor.filter);
    elements["no-filter"].hidden = Boolean(monitor.filter);
    const place = placeLabel(monitor.postalCode, monitor.placeName) || t("area");
    showMessage(elements["saved-area"], monitor.radiusKm ? `${place} · ${numeric(Number(monitor.radiusKm))} km` : "");
    showMessage(elements["saved-extra-filter"], monitor.watch ? t("savedWatch", { watch: monitor.watch })
        : monitor.customFilter ? t("savedManual") : "");

    latestPackets = monitor.packets;
    setText(elements.count, t("packetCount", { count: numeric(latestPackets.length), capacity: numeric(monitor.capacity) }));
    if (elements["packet-monitor"].isConnected) showPackets(latestPackets);
    latestMonitor = monitor;
    sondes.refresh(monitor.sessionId);
    if (monitor.sessionId && monitor.operatingMode && modeWatch?.session !== monitor.sessionId) {
        modeWatch = { session: monitor.sessionId, mode: monitor.operatingMode };
        watchOperatingMode(modeWatch);
    }
    renderOperatingMode();
    messages.update(monitor.messageInbox, monitor.sessionId, monitor.callsign, monitor.status, monitor.worldwideMessages);
    renderStations();
}

function renderOperatingMode() {
    const mode = state === "UNAVAILABLE" ? "DISCONNECTED" : modeWatch?.mode ?? latestMonitor?.operatingMode ?? "DISCONNECTED";
    const label = document.getElementById("operating-mode");
    label.dataset.mode = mode;
    setText(label, t("operating." + mode));
}

async function watchOperatingMode(watch) {
    while (!stopped && modeWatch === watch) {
        try {
            const response = await fetch("/api/operating-mode?after=" + watch.mode, {
                headers: { "X-APRS-Session": watch.session }, signal: AbortSignal.timeout(25000), cache: "no-store",
            });
            if (!response.ok) throw new Error();
            const { operatingMode } = await response.json();
            if (modeWatch !== watch || stopped) return;
            if (watch.mode !== operatingMode) {
                watch.mode = operatingMode;
                renderOperatingMode();
            }
        } catch {
            if (modeWatch !== watch || stopped) return;
            watch.mode = "DISCONNECTED";
            renderOperatingMode();
            await new Promise((resolve) => setTimeout(resolve, 1000));
        }
    }
}

function showPackets(packets) {
    const signature = JSON.stringify([locale, packets]);
    if (signature === renderedPackets) return;
    renderedPackets = signature;

    const rows = packets.map((packet) => {
        const row = document.createElement("tr");
        const timestamp = document.createElement("time");
        timestamp.dateTime = packet.receivedAt;
        timestamp.textContent = time(packet.receivedAt);
        row.insertCell().append(timestamp);
        row.insertCell().textContent = packet.raw;
        return row;
    });
    elements.packets.replaceChildren(...rows);
    elements.empty.hidden = rows.length > 0;
    elements["packet-scroll"].hidden = rows.length === 0;
}

async function refresh() {
    const requestedRevision = revision;
    try {
        if (pending || stopped) return;
        const monitor = await request("/api/monitor");
        if (!stopped && requestedRevision === revision) render(monitor);
    } catch {
        if (!stopped && requestedRevision === revision) {
            showStatus("UNAVAILABLE");
            renderDiagnostics();
            messages.loadFailed();
            sondes.failed();
            updateOwnStation();
        }
    } finally {
        if (!stopped) fetchingTimer = window.setTimeout(refresh, 2000);
    }
}

async function request(path, options) {
    let response;
    let data;
    try {
        response = await fetch(path, { ...options, signal: AbortSignal.timeout(5000) });
        data = await response.json();
    } catch {
        throw Object.assign(new Error(), { labelKey: "requestUnavailable" });
    }
    if (!response.ok) {
        if (data.error) throw new Error(data.error);
        throw Object.assign(new Error(), { labelKey: "requestFailed" });
    }
    return data;
}

async function changeWorldwideMessages(enabled, session) {
    revision += 1;
    try {
        return await request("/api/messages/worldwide?enabled=" + enabled, {
            method: "POST",
            headers: { "X-APRS-Session": session },
        });
    } finally {
        revision += 1;
    }
}

async function saveOwnStation(draft) {
    if (pending) throw Object.assign(new Error(), { labelKey: "requestUnavailable" });
    const session = latestMonitor?.sessionId;
    pending = true;
    revision++;
    syncControls();
    try {
        const headers = { "X-APRS-Session": session || "" };
        if (draft) headers["Content-Type"] = "application/json";
        const result = await request("/api/own-station", {
            method: draft ? "POST" : "DELETE", headers, body: draft ? JSON.stringify(draft) : undefined,
        });
        if (latestMonitor?.sessionId !== session) throw Object.assign(new Error(), { labelKey: "requestUnavailable" });
        latestMonitor.ownStation = result.ownStation;
        // A saved change can revoke consent before the next monitor poll.
        renderOperatingMode();
        return result.ownStation;
    } finally {
        pending = false;
        revision++;
        syncControls();
    }
}

function clearFormError() {
    formError = undefined;
    formFeedback = undefined;
    showMessage(elements["form-error"], "");
    showMessage(elements["form-feedback"], "");
    [...fields, elements.radius].forEach((field) => {
        field.removeAttribute("aria-invalid");
        field.removeAttribute("aria-errormessage");
    });
}

async function perform(path, options, nextControl) {
    if (pending) return;
    const moveFocus = document.activeElement?.matches("button, #connection-form input, #radius");
    pending = true;
    revision += 1;
    clearFormError();
    syncControls();
    let invalidField;
    try {
        const headers = { ...options.headers, "X-APRS-Session": latestMonitor?.sessionId || "" };
        const monitor = await request(path, { ...options, headers });
        if (path === "/api/reset-filters") {
            elements.watch.value = "";
            elements["custom-filter"].value = "";
            elements["filter-options"].open = false;
        } else {
            dirty = false;
        }
        if (path === "/api/connect") map.finishAreaPreview();
        render(monitor);
        if (path === "/api/connect") showSettings(false);
        if (path === "/api/reset-filters") {
            formFeedback = monitor.status !== "DISCONNECTED" ? "regionalContinues"
                : elements.radius.value ? "filtersCleared" : "selectArea";
            showMessage(elements["form-feedback"], t(formFeedback));
        }
    } catch (failure) {
        formError = failure;
        showMessage(elements["form-error"], errorText(formError));
        if (failure.message.startsWith("Eigenes Rufzeichen") || failure.message.startsWith("Bitte das eigene")) {
            invalidField = elements.callsign;
        } else if (failure.message.startsWith("Zielrufzeichen")) {
            invalidField = elements.watch;
        } else if (failure.message.startsWith("Breitengrad")) {
            invalidField = elements.latitude;
        } else if (failure.message.startsWith("Längengrad")) {
            invalidField = elements.longitude;
        } else if (failure.message.startsWith("Bitte einen Radius")) {
            invalidField = elements.radius;
        } else if (failure.message.startsWith("Für das Empfangsgebiet")) {
            invalidField = elements.latitude.value.trim() ? elements.longitude : elements.latitude;
        }
        if (invalidField) {
            invalidField.setAttribute("aria-invalid", "true");
            invalidField.setAttribute("aria-errormessage", "form-error");
        }
    } finally {
        pending = false;
        syncControls();
        if (invalidField) invalidField.focus();
        else if (moveFocus && document.activeElement === document.body && !nextControl.disabled) nextControl.focus();
    }
}

elements["connection-form"].addEventListener("input", (event) => {
    if (event.target === placeSearch.input) return;
    dirty = true;
    if (event.target === elements.latitude || event.target === elements.longitude) {
        selectedPlace = null;
        showReceptionArea();
    }
    clearFormError();
    if (event.target === elements.callsign) {
        syncControls();
        updateOwnStation();
    }
});
elements["settings-toggle"].addEventListener("click", () => {
    if (elements["reception-settings"].hidden) navigate("settings");
    else showSettings(false);
});
elements.radius.addEventListener("change", () => {
    showReceptionArea();
    previewReceptionArea();
});
elements.latitude.addEventListener("change", previewReceptionArea);
elements.longitude.addEventListener("change", previewReceptionArea);
elements["connection-form"].addEventListener("submit", (event) => {
    event.preventDefault();
    if (elements.connect.disabled) return;
    const headers = { "Content-Type": "application/json" };
    perform("/api/connect", {
        method: "POST",
        headers,
        body: JSON.stringify({
            callsign: elements.callsign.value,
            watch: elements.watch.value,
            customFilter: elements["custom-filter"].value,
            radiusKm: elements.radius.value,
            latitude: elements.radius.value ? elements.latitude.value : "",
            longitude: elements.radius.value ? elements.longitude.value : "",
            placeName: elements.radius.value ? selectedPlace?.name || "" : "",
            postalCode: elements.radius.value ? selectedPlace?.postalCode || "" : "",
        }),
    }, elements.disconnect);
});
elements.disconnect.addEventListener("click", () => perform("/api/disconnect", { method: "POST" }, elements["settings-toggle"]));
elements["reset-filters"].addEventListener("click", () => perform("/api/reset-filters", { method: "POST" }, elements.connect));
elements["stop-follow"].addEventListener("click", () => {
    stopFollowing();
    document.getElementById("fullscreen").focus();
});
elements["station-category"].addEventListener("change", renderStations);

function renderLegend() {
    const category = elements["station-category"];
    const selected = category.value;
    elements["symbol-legend"].replaceChildren();
    category.replaceChildren(new Option(t("allStations"), ""));
    for (const kind of stationCategories) {
        const label = t("kind." + kind);
        category.add(new Option(label, kind));
        const row = document.createElement("li");
        const icon = document.createElement("img");
        icon.src = `/symbols/${kind}.svg`;
        icon.alt = "";
        row.append(icon, document.createTextNode(label));
        elements["symbol-legend"].append(row);
    }
    category.value = selected;
}

function updateLanguage(language) {
    applyLanguage(language);
    tools.updateLanguage();
    sondes.render();
    syncControls();
    messages.render();
    desktop.renderNavigation();
    renderLegend();
    map.relabel();
    ownStation.relabel();
    placeSearch.relabel();
    sidebar.renderList();
    showSettings(!elements["reception-settings"].hidden);
    if (!elements["map-save-warning"].hidden) {
        showMessage(elements["map-save-warning"], t("mapSaveWarning"));
    }
    showMessage(elements["form-feedback"], formFeedback ? t(formFeedback) : "");
    showMessage(elements["form-error"], errorText(formError));
    if (latestMonitor && state !== "UNAVAILABLE") render(latestMonitor);
    else if (state === "UNAVAILABLE") {
        showStatus("UNAVAILABLE");
        renderDiagnostics();
    }
}

function showTrackingHint() {
    elements["tracking-hint"].hidden = view !== "tracking" ||
        Boolean(follow.key) || !sidebar.followButton.hidden;
}

function activateView(next) {
    const wasMapHidden = map.panel.hidden;
    view = next;
    const details = view === "details";
    elements.desk.classList.toggle("show-station-details", details);
    elements["station-details-view"].hidden = !details;
    elements["station-summary"].hidden = details;
    map.panel.hidden = details;
    if (wasMapHidden && !map.panel.hidden) renderStations();
    desktop.select(view);
    sidebar.showFavorites(view === "favorites");
    showTrackingHint();
}

function navigate(next) {
    if (next === "packets" || next === "diagnosis" || next === "messages" || next === "sondes") {
        tools.open(next);
        return;
    }
    if (ownStation.selecting) ownStation.endPick();
    if (next === "info" || next === "quit") {
        const dialog = elements[next + "-dialog"];
        desktop.select(next);
        dialog.showModal();
        return;
    }
    activateView(next);
    showSettings(next === "settings");
    if (next === "stations" || next === "favorites") {
        sidebar.search.focus();
    } else if (next === "details") {
        elements["station-details-body"].scrollTop = 0;
        elements["station-details-heading"].focus();
    } else if (next === "tracking") {
        const focus = follow.key ? elements["stop-follow"] : !sidebar.followButton.hidden
            ? sidebar.followButton : document.getElementById("station-detail-title");
        focus.focus();
    } else if (next === "settings") {
        (elements.callsign.disabled || elements.callsign.readOnly ? desktop.language : elements.callsign).focus();
    }
}

elements["open-station-details"].addEventListener("click", () => navigate("details"));
for (const name of ["info", "quit"]) {
    elements[name + "-dialog"].addEventListener("close", () => desktop.select(view));
}
elements["reception-settings"].addEventListener("keydown", (event) => {
    if (event.key !== "Escape" || event.defaultPrevented) return;
    showSettings(false);
    elements["settings-toggle"].focus();
});
elements["quit-dialog"].addEventListener("cancel", (event) => {
    if (elements["quit-confirm"].disabled) event.preventDefault();
});
elements["quit-confirm"].addEventListener("click", async () => {
    const button = elements["quit-confirm"];
    if (button.disabled) return;
    button.disabled = true;
    const cancel = elements["quit-dialog"].querySelector("form button");
    cancel.disabled = true;
    showMessage(elements["quit-error"], "");
    try {
        await request("/api/quit", {
            method: "POST",
            headers: { "X-APRS-Session": latestMonitor?.sessionId || "" },
        });
        stopped = true;
        tools.closeAll();
        window.clearTimeout(fetchingTimer);
        elements["quit-dialog"].close();
        desktop.shell.hidden = true;
        elements["closed-screen"].hidden = false;
        elements["closed-screen"].querySelector("h2").focus();
    } catch (failure) {
        showMessage(elements["quit-error"], errorText(failure));
        button.disabled = false;
        cancel.disabled = false;
        button.focus();
    }
});

updateLanguage(desktop.language.value);
refresh();
