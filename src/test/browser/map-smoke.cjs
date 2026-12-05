/* Run with Node and an installed Playwright. Tiles and APRS responses are local test fixtures. */
const assert = require("node:assert/strict");
const { join } = require("node:path");
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || "playwright");

const origin = new URL(process.env.APRS_TEST_URL || "http://127.0.0.1:8080").origin;
assert.equal(new URL(origin).hostname, "127.0.0.1");

const receivedAt = "2026-11-30T14:58:12Z";
const unsafeComment = "<img src=x onerror='window.aprsInjected=true'> Funkruf";

function station(key, callsign, latitude, longitude, fields = {}) {
    return {
        key, callsign, ssid: null, name: null, type: "POSITION", receivedAt,
        positionReceivedAt: latitude === null ? null : receivedAt,
        latitude, longitude, mappable: latitude !== null, ambiguousDigits: 0,
        symbol: ">", symbolTable: "/", overlay: null, comment: null,
        speedKmh: null, courseDegrees: null, altitudeMeters: null, ...fields,
    };
}

function fixture() {
    return {
        status: "CONNECTED", detail: null, settingsWarning: null, endpoint: "euro.aprs2.net:14580",
        callsign: "DH9RAM", watch: "", customFilter: "", filter: "r/51.51/7.46/50",
        latitude: "51.51", longitude: "7.46", radiusKm: "50", capacity: 200, packetsLastMinute: 123,
        packets: [{ raw: "DL1XYZ-9>APRS:!5130.60N/00727.60E>088/036", receivedAt }],
        stations: [
            station("station:DL1XYZ-9", "DL1XYZ", 51.51, 7.46,
                { ssid: "9", comment: unsafeComment, speedKmh: 66.7, courseDegrees: 88, altitudeMeters: 376 }),
            station("station:DB0RVR-9", "DB0RVR", 51.61, 7.15, { ssid: "9", symbol: "#" }),
            station("station:DL8AIR-15", "DL8AIR", 51.36, 7.89, { ssid: "15", symbol: "^" }),
            station("station:DF7WR-9", "DF7WR", 51.32, 7.21, { ssid: "9", symbolTable: "\\", symbol: "j" }),
            station("object:HAMFEST", "DL3ABC", 51.71, 7.85, { type: "OBJECT", name: "HAMFEST" }),
            station("item:AUFBAU", "DN1AAA", 51.72, 7.1, { type: "ITEM", name: "AUFBAU" }),
            station("station:DO1ABC-7", "DO1ABC", null, null, { ssid: "7", ambiguousDigits: 2 }),
        ],
        map: {
            warning: null, areas: [{ latitude: 51.51, longitude: 7.46, radiusKm: 50 }],
            tiles: {
                url: "https://tile.openstreetmap.org/{z}/{x}/{y}.png", maxZoom: 19,
                attribution: "© OpenStreetMap-Mitwirkende",
                attributionUrl: "https://www.openstreetmap.org/copyright",
                reportUrl: "https://www.openstreetmap.org/fixthemap",
            },
        },
    };
}

async function browserFixtures(page, viewportState) {
    const tileRequests = [];
    const errors = [];
    page.on("pageerror", (failure) => errors.push(failure.message));
    page.on("request", (request) => {
        const url = new URL(request.url());
        if (url.protocol !== "data:" && url.origin !== origin && url.origin !== "https://tile.openstreetmap.org") {
            errors.push(`unexpected origin ${url.origin}`);
        }
    });
    page.on("console", (message) => {
        const tileFailure = message.location().url.startsWith("https://tile.openstreetmap.org/") &&
            message.text().includes("503");
        if (["error", "warning"].includes(message.type()) && !tileFailure) errors.push(message.text());
    });
    await page.route(origin + "/api/monitor", (route) => route.fulfill({ json: viewportState.snapshot }));
    await page.route("https://tile.openstreetmap.org/**", async (route) => {
        tileRequests.push(await route.request().allHeaders());
        if (viewportState.failTiles) {
            await route.fulfill({ status: 503 });
            return;
        }
        await route.fulfill({
            contentType: "image/svg+xml",
            body: '<svg xmlns="http://www.w3.org/2000/svg" width="256" height="256"><rect width="255" height="255" fill="#dbe8df"/></svg>',
        });
    });
    return { tileRequests, errors };
}

async function desktop(browser) {
    const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    const state = { snapshot: fixture(), failTiles: false };
    const { tileRequests, errors } = await browserFixtures(page, state);
    await page.goto(origin);
    assert.equal(page.url(), origin + "/");
    assert.equal(await page.title(), "RUNLEVEL LABS Packet Monitor");
    await page.getByRole("heading", { name: "RUNLEVEL LABS Packet Monitor", exact: true }).waitFor();
    assert.equal(await page.getByRole("link", { name: "RUNLEVEL LABS", exact: true }).getAttribute("href"), "https://www.runlevel-labs.com");
    await page.getByText("© 2026 Runlevel Labs · DH9RAM · Apache-2.0", { exact: true }).waitFor();
    assert.equal(await page.locator("link[rel=icon]").getAttribute("href"), "/branding/runlevel-labs-logo.png");
    await page.waitForFunction(() => document.querySelector(".brand-mark").naturalWidth === 360);
    await page.getByRole("heading", { name: "Live-Karte" }).waitFor();
    await page.locator(".leaflet-tile-loaded").first().waitFor();
    assert.ok(tileRequests.length > 0 && tileRequests.every((headers) => headers.referer === origin + "/"));

    const attribution = page.getByRole("link", { name: "© OpenStreetMap-Mitwirkende" });
    assert.equal(await attribution.getAttribute("href"), "https://www.openstreetmap.org/copyright");
    await page.locator(".reception-radius").waitFor();
    await page.getByRole("button", { name: "Empfangsgebiet · 50 km" }).waitFor();
    assert.equal(await page.getByRole("button", { name: "Vergrößern" }).evaluate((node) => getComputedStyle(node).color), "rgb(24, 50, 75)");
    const marker = page.locator("img[data-station-key='station:DL1XYZ-9']");
    await marker.click();
    await page.getByRole("button", { name: "Alle Stationsdetails anzeigen" }).click();
    await page.getByText(unsafeComment, { exact: true }).waitFor();
    assert.equal(await page.locator("#station-properties img").count(), 0);
    assert.equal(await page.evaluate(() => window.aprsInjected), undefined);
    await page.getByText("66,7 km/h", { exact: true }).waitFor();
    await page.getByText("376 m", { exact: true }).waitFor();
    await page.getByRole("button", { name: "Karte", exact: true }).click();
    assert.equal(await page.locator("img[data-station-key='station:DO1ABC-7']").count(), 0);
    assert.equal(await page.locator("img[data-station-key='object:HAMFEST']").count(), 1);
    assert.equal(await page.locator("img[data-station-key='item:AUFBAU']").count(), 1);

    const search = page.getByRole("searchbox", { name: "Rufzeichen oder Name suchen" });
    await search.fill("do1abc");
    assert.equal(await page.locator(".station-row").count(), 1);
    await page.locator(".station-row").click();
    assert.ok(await page.getByRole("button", { name: "Auf Karte zentrieren" }).isDisabled());
    await search.clear();
    await marker.click();
    await page.getByRole("button", { name: "Auf Karte zentrieren" }).click();
    await page.getByRole("button", { name: "Vergrößern" }).click();
    await page.locator(".leaflet-tile-loaded").first().waitFor();

    const fixed = page.locator("img[data-station-key='station:DB0RVR-9']");
    const before = await Promise.all([marker.boundingBox(), fixed.boundingBox(), marker.elementHandle()]);
    state.snapshot.stations[0] = {
        ...state.snapshot.stations[0], latitude: 51.55, comment: "Position aktualisiert",
    };
    state.snapshot.stations = state.snapshot.stations.filter((entry) => entry.key !== "object:HAMFEST");
    await page.waitForFunction(() => document.getElementById("station-properties").textContent.includes("Position aktualisiert"));
    assert.deepEqual(await fixed.boundingBox(), before[1], "the manually chosen map viewport changed during polling");
    assert.notEqual((await marker.boundingBox()).y, before[0].y);
    assert.equal(await marker.evaluate((node, previous) => node === previous, before[2]), true);
    assert.equal(await page.locator("img[data-station-key='object:HAMFEST']").count(), 0);

    const full = page.getByRole("button", { name: "Vollbild", exact: true });
    await full.click();
    await page.getByRole("button", { name: "Vollbild beenden" }).waitFor();
    assert.ok(await attribution.isVisible());
    await page.getByRole("button", { name: "Vollbild beenden" }).click();
    await full.waitFor();
    assert.equal(await page.locator("#packet-monitor").getAttribute("open"), null);
    await page.getByText("Rohpaketmonitor", { exact: true }).click();
    await page.getByText(state.snapshot.packets[0].raw, { exact: true }).waitFor();
    assert.deepEqual(errors, []);
    await page.close();
}

async function mobileWithoutTiles(browser) {
    const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
    const state = { snapshot: fixture(), failTiles: true };
    const { errors } = await browserFixtures(page, state);
    await page.goto(origin);
    await page.getByText(/Kartengrundlage nicht vollständig erreichbar/).waitFor();
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 390);
    assert.ok(await page.getByRole("link", { name: "© OpenStreetMap-Mitwirkende" }).isVisible());
    await page.locator(".station-row").first().click();
    await page.getByRole("button", { name: "Alle Stationsdetails anzeigen" }).click();
    await page.getByText(unsafeComment, { exact: true }).waitFor();
    await page.getByRole("button", { name: "Karte", exact: true }).click();
    await page.getByRole("button", { name: "Empfang einstellen" }).click();
    assert.equal(await page.getByLabel("Empfangsradius").inputValue(), "50");
    assert.equal(await page.getByLabel("Breitengrad").inputValue(), "51,51");
    await page.getByText("Filter und Legende").click();
    assert.ok(await page.getByLabel("Stationsart").isVisible());
    const sources = await page.locator("#map-source").boundingBox();
    const scale = await page.locator(".leaflet-control-scale").boundingBox();
    assert.ok(sources.y + sources.height < scale.y, "the mobile map scale must leave the attribution readable");
    const legend = page.getByRole("list", { name: "Symbollegende" });
    const mobileFilter = await page.locator(".filter-content").boundingBox();
    const lastLegendRow = await legend.getByText("Sonstige").boundingBox();
    assert.ok(lastLegendRow.y + lastLegendRow.height <= mobileFilter.y + mobileFilter.height);
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 390);
    assert.deepEqual(errors, []);
    if (process.env.APRS_QA_SCREENSHOTS) await page.screenshot({
        path: join(process.env.APRS_QA_SCREENSHOTS, "empfang-mobil.png"), fullPage: true,
    });
    await page.close();
}

async function localPlaceSearch(browser) {
    const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
    const state = { snapshot: { ...fixture(), status: "DISCONNECTED", radiusKm: "", latitude: "", longitude: "" } };
    state.snapshot.map.areas = [];
    const { tileRequests, errors } = await browserFixtures(page, state);
    await observeMap(page);
    const requests = [];
    page.on("request", (request) => {
        if (new URL(request.url()).pathname === "/api/places" || request.method() !== "GET") requests.push(request);
    });
    await page.goto(origin);
    await page.locator(".leaflet-tile-loaded").first().waitFor();
    await page.getByRole("button", { name: "Empfang einstellen" }).click();
    const query = page.getByLabel("Ort oder Postleitzahl");
    await query.pressSequentially("DE-10115");
    assert.equal(requests.length, 0, "typing must stay inside the browser");
    await query.press("Enter");
    const berlin = page.getByRole("button", { name: /10115 Berlin.*DE/ }).first();
    await berlin.waitFor();
    assert.equal(requests.length, 1);
    assert.equal(requests[0].url(), origin + "/api/places?q=DE-10115");
    await page.waitForFunction(() => document.querySelectorAll(".leaflet-tile:not(.leaflet-tile-loaded)").length === 0);
    const tileCount = tileRequests.length;
    await berlin.click();
    await page.getByText("Koordinaten für 10115 Berlin übernommen.").waitFor();
    assert.equal(await page.getByLabel("Empfangsradius").inputValue(), "50");
    assert.equal(await page.getByLabel("Breitengrad").inputValue(), "52,5323");
    assert.equal(await page.getByLabel("Längengrad").inputValue(), "13,3846");
    await assertReceptionArea(page, 52.5323, 13.3846);
    await page.getByRole("button", { name: "Empfangsgebiet · 50 km" }).waitFor();
    await page.getByLabel("Empfangsradius").selectOption("100");
    await page.getByLabel("Breitengrad").fill("51,50");
    await page.getByLabel("Breitengrad").press("Tab");
    await assertReceptionArea(page, 51.5, 13.3846);
    await page.getByRole("button", { name: "Empfangsgebiet · 100 km" }).waitFor();
    await page.waitForFunction(() => document.querySelectorAll(".leaflet-tile:not(.leaflet-tile-loaded)").length === 0);
    assert.ok(tileRequests.length > tileCount, "the selected area should display its visible tiles");
    const tilesAfterSelection = tileRequests.length;
    await query.fill("einortdengibtesnicht");
    await page.getByRole("button", { name: "Suchen", exact: true }).click();
    await page.getByText(/Kein Ort gefunden/).waitFor();
    assert.equal(await page.getByLabel("Breitengrad").inputValue(), "51,50");
    assert.equal(await page.getByLabel("Empfangsradius").inputValue(), "100");
    assert.equal(tileRequests.length, tilesAfterSelection, "searching alone must not trigger map tiles");
    assert.equal(requests.length, 2, "searching or choosing a place must not connect to APRS-IS");
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 390);
    assert.deepEqual(errors, []);
    await page.close();
}

async function receptionDiagnostics(browser) {
    const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
    const snapshot = fixture();
    snapshot.status = "CONNECTING";
    snapshot.packets = [];
    snapshot.diagnostics = {
        tcpConnected: true, serverName: null, remoteEndpoint: "[::1]:14580", loginState: "SENT",
        loginLine: "user DH9RAM pass -1 vers RunlevelAPRSDesktop 0.9.1 filter b/DL0POR-10\r\n",
        loginResponse: null, requestedFilter: "b/DL0POR-10", activeFilter: null, filterState: "REQUESTED",
        currentConnectionPackets: 0, receivedBytes: 27, receivedPackets: 0, reconnectAttempts: 1,
        lastServerResponse: "# aprsc <b>TEST</b>",
    };
    const { errors } = await browserFixtures(page, { snapshot });
    await page.goto(origin);
    await page.getByText("TCP verbunden · Anmeldung läuft").waitFor();
    const panel = page.locator("#reception-diagnostics");
    assert.equal(await panel.getAttribute("open"), null);
    await page.getByText("Empfangsdiagnose", { exact: true }).click();
    await panel.getByText("# aprsc <b>TEST</b>", { exact: true }).waitFor();
    assert.equal(await panel.locator("b").count(), 0, "server lines must remain plain text");
    await panel.getByText(/b\/DL0POR-10 \[CRLF\]/).waitFor();

    snapshot.status = "CONNECTED";
    Object.assign(snapshot.diagnostics, {
        loginState: "RECEIVE_ONLY", serverName: "T2TEST", receivedBytes: 70,
        loginResponse: "# logresp DH9RAM unverified, server T2TEST",
    });
    await page.getByText("Angemeldet · wartet auf APRS-Daten").waitFor();
    await panel.getByText("Noch keine APRS-Pakete auf dieser Verbindung").waitFor();
    await panel.getByText(/b\/DL0POR-10 · gesendet/).waitFor();
    assert.equal(await panel.locator("#diag-packets").textContent(), "0");
    Object.assign(snapshot.diagnostics, { currentConnectionPackets: 1, receivedPackets: 1, receivedBytes: 121 });
    await page.locator('#status[data-state="CONNECTED"]').waitFor();
    await panel.getByText("APRS-Pakete empfangen", { exact: true }).waitFor();
    assert.equal(await panel.locator("#diag-bytes").textContent(), "121");
    assert.equal(await panel.locator("#diag-packets").textContent(), "1");
    assert.equal(await panel.locator("#diag-reconnects").textContent(), "1");
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 390);
    assert.deepEqual(errors, []);
    await page.close();
}

// Observe Leaflet's public camera API without exposing the map in the production page.
async function observeMap(page) {
    await page.route(origin + "/vendor/leaflet/leaflet.js", async (route) => {
        const response = await route.fetch();
        await route.fulfill({ response, body: await response.text() + `
;(() => {
    const createMap = L.map;
    L.map = (...args) => window.testMap = createMap(...args);
})();
` });
    });
}

async function camera(page) {
    return page.evaluate(() => {
        const { lat, lng } = window.testMap.getCenter();
        return [lat, lng, window.testMap.getZoom()];
    });
}

async function assertReceptionArea(page, latitude, longitude) {
    await page.locator(".reception-radius").waitFor();
    await assertCameraCenter(page, latitude, longitude);
    const map = await page.locator("#map").boundingBox();
    const circle = await page.locator(".reception-radius").boundingBox();
    assert.ok(circle?.width > 0 && circle.height > 0, "the radius must be drawn");
    assert.ok(circle.x > map.x && circle.y > map.y && circle.x + circle.width < map.x + map.width &&
        circle.y + circle.height < map.y + map.height, "the reception circle must fit inside the map");
}

async function assertCameraCenter(page, latitude, longitude) {
    const offset = await page.evaluate((point) => {
        const map = window.testMap;
        return map.latLngToContainerPoint(point).distanceTo(map.getSize().divideBy(2));
    }, [latitude, longitude]);
    assert.ok(offset <= 1.5, `expected center [${latitude}, ${longitude}], got ${await camera(page)} (${offset} px)`);
}

async function receptionAreaPriority(browser) {
    const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    const state = { snapshot: { ...fixture(), status: "DISCONNECTED" } };
    const storageKey = "aprs-desktop.map-preferences.v1";
    await page.addInitScript((key) => {
        if (localStorage.getItem(key) === null) {
            localStorage.setItem(key, JSON.stringify({
                viewport: { latitude: 53.55, longitude: 10, zoom: 9 }, favorites: ["station:DL1XYZ-9"],
            }));
        }
    }, storageKey);
    const { errors } = await browserFixtures(page, state);
    await observeMap(page);
    const submissions = [];
    await page.route(origin + "/api/connect", async (route) => {
        const data = route.request().postDataJSON();
        submissions.push(data);
        state.snapshot = {
            ...state.snapshot, status: "CONNECTING", filter: "r/48.1345/11.571/500",
            latitude: "48.1345", longitude: "11.571", radiusKm: "500", placeName: "München", postalCode: "80331",
            map: { ...state.snapshot.map, areas: [{ latitude: 48.1345, longitude: 11.571, radiusKm: 500 }] },
        };
        await route.fulfill({ json: state.snapshot });
    });
    await page.goto(origin);
    await assertReceptionArea(page, 51.51, 7.46);
    await page.getByRole("button", { name: "Vergrößern" }).click();
    const priorView = await page.evaluate((key) => JSON.parse(localStorage.getItem(key)).viewport, storageKey);
    await page.getByRole("button", { name: "Empfang einstellen" }).click();
    await page.getByLabel("Ort oder Postleitzahl").fill("DE-80331");
    await page.getByRole("button", { name: "Suchen", exact: true }).click();
    await page.getByRole("button", { name: /80331 München/ }).click();
    await page.getByLabel("Empfangsradius").selectOption("500");
    await assertReceptionArea(page, 48.1345, 11.571);
    assert.equal(submissions.length, 0);
    const preview = await camera(page);
    await page.locator("summary").filter({ hasText: "Rohpaketmonitor" }).click();
    state.snapshot.packets = [{ raw: "DL1XYZ>APRS:>Vorschau", receivedAt }];
    await page.getByText("DL1XYZ>APRS:>Vorschau", { exact: true }).waitFor();
    assert.deepEqual(await camera(page), preview);
    await assertReceptionArea(page, 48.1345, 11.571);
    await page.getByRole("button", { name: "Verbinden", exact: true }).click();
    await page.getByText("Verbindet", { exact: true }).waitFor();
    await assertReceptionArea(page, 48.1345, 11.571);
    assert.deepEqual(submissions, [{
        callsign: "DH9RAM", watch: "", customFilter: "", radiusKm: "500", latitude: "48,1345", longitude: "11,571",
        placeName: "München", postalCode: "80331",
    }]);

    // The old manual viewport must no longer override the now persisted area on startup.
    assert.deepEqual(await page.evaluate((key) => JSON.parse(localStorage.getItem(key)).viewport, storageKey), priorView);
    state.snapshot.status = "DISCONNECTED";
    await page.reload();
    await assertReceptionArea(page, 48.1345, 11.571);
    if (process.env.APRS_QA_SCREENSHOTS) await page.screenshot({
        path: join(process.env.APRS_QA_SCREENSHOTS, "empfangsgebiet-500-km.png"),
    });
    await page.getByRole("button", { name: "Vergrößern" }).click();
    const manual = await camera(page);
    await page.locator("summary").filter({ hasText: "Rohpaketmonitor" }).click();
    state.snapshot.packets = [{ raw: "DL1XYZ>APRS:>Neue Meldung", receivedAt }];
    await page.getByText("DL1XYZ>APRS:>Neue Meldung", { exact: true }).waitFor();
    assert.deepEqual(await camera(page), manual);
    await page.reload();
    await page.locator(".leaflet-tile-loaded").first().waitFor();
    await assertCameraCenter(page, manual[0], manual[1]);
    assert.equal((await camera(page))[2], manual[2], "manual zoom for the same area must survive reload");
    assert.deepEqual(errors, []);
    await page.close();
}

async function resetReceptionFilters(browser) {
    const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
    const snapshot = { ...fixture(), status: "DISCONNECTED", watch: "DL0POR-10", filter: "b/DL0POR-10",
        radiusKm: "", latitude: "", longitude: "" };
    snapshot.map.areas = [];
    const { errors } = await browserFixtures(page, { snapshot });
    let resets = 0;
    await page.route(origin + "/api/reset-filters", async (route) => {
        assert.equal(route.request().method(), "POST");
        resets += 1;
        Object.assign(snapshot, { watch: "", customFilter: "", filter: "" });
        await route.fulfill({ json: snapshot });
    });
    await page.goto(origin);
    await page.getByRole("button", { name: "Empfang einstellen", exact: true }).click();
    await page.getByText("Zielrufzeichen gespeichert: DL0POR-10").waitFor();
    assert.equal(await page.getByLabel("Zielrufzeichen (optional)").inputValue(), "DL0POR-10");
    await page.getByLabel("Ort oder Postleitzahl").fill("94099");
    await page.getByRole("button", { name: "Suchen", exact: true }).click();
    await page.getByRole("button", { name: /94099 Ruhstorf an der Rott/ }).click();
    await page.getByLabel("Empfangsradius").selectOption("100");
    await page.getByRole("button", { name: "Empfangsfilter zurücksetzen" }).click();
    await page.getByText(/Zusatzfilter gelöscht/).waitFor();
    assert.equal(resets, 1);
    assert.equal(await page.locator("#watch").inputValue(), "");
    assert.equal(await page.locator("#custom-filter").inputValue(), "");
    assert.equal(await page.getByLabel("Empfangsradius").inputValue(), "100");
    assert.equal(await page.getByLabel("Breitengrad").inputValue(), "48,4333");
    assert.equal(await page.getByLabel("Längengrad").inputValue(), "13,3333");
    await page.getByText("Empfangsort: 94099 Ruhstorf an der Rott").waitFor();
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 390);
    assert.deepEqual(errors, []);
    await page.close();
}

async function callsignEntryAfterStartup(browser) {
    const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    const snapshot = { ...fixture(), status: "DISCONNECTED", callsign: "", sessionId: "first-session" };
    const { errors } = await browserFixtures(page, { snapshot });
    const connectionRequests = [];
    page.on("request", (request) => {
        if (new URL(request.url()).pathname === "/api/connect") connectionRequests.push(request);
    });
    await page.goto(origin);
    await page.getByRole("button", { name: "Empfang einstellen", exact: true }).click();
    const input = page.getByLabel("Eigenes Rufzeichen");
    const connect = page.getByRole("button", { name: "Verbinden", exact: true });
    await page.waitForFunction(() => !document.getElementById("callsign").disabled);
    assert.equal(await input.inputValue(), "");
    assert.ok(await connect.isDisabled());
    for (const invalid of ["DE", "DH9RAM-16", "DH9RAM-", "DH9RAMX", "DH9 RAM"]) {
        await input.fill(invalid);
        assert.ok(await connect.isDisabled());
    }
    await input.press("Enter");
    await input.fill(" dh9ram-15 ");
    assert.ok(await connect.isEnabled());
    await input.fill(" de1swl-5 ");
    assert.ok(await connect.isEnabled());
    snapshot.sessionId = "second-session";
    await page.waitForFunction(() => document.getElementById("callsign").value === "");
    assert.ok(await connect.isDisabled());
    assert.equal(await page.getByLabel("Empfangsradius").inputValue(), "50");
    await input.fill("DH9RAM-0");
    assert.ok(await connect.isEnabled());
    assert.deepEqual(connectionRequests, []);
    assert.deepEqual(errors, []);
    await page.close();
}

async function followFavoritesFiltersAndView(browser) {
    const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    const state = { snapshot: fixture() };
    const now = Date.now();
    const old = new Date(now - 35 * 60_000).toISOString();
    const fresh = new Date(now).toISOString();
    state.snapshot.stations[0] = { ...state.snapshot.stations[0], positionReceivedAt: old };
    const { errors } = await browserFixtures(page, state);
    const writes = [];
    page.on("request", (request) => { if (request.method() !== "GET") writes.push(request.url()); });
    const marker = page.locator("img[data-station-key='station:DL1XYZ-9']");
    const trackedRow = page.locator("button[data-station-key='station:DL1XYZ-9']");
    const unknownRow = page.locator("button[data-station-key='station:DF7WR-9']");
    const fixed = page.locator("img[data-station-key='station:DB0RVR-9']");
    const preferences = () => page.evaluate(() => JSON.parse(localStorage.getItem("aprs-desktop.map-preferences.v1")));
    const zoom = () => page.locator(".leaflet-tile-loaded").first().evaluate((tile) => Number(new URL(tile.src).pathname.split("/")[1]));
    const offsetFromMapCenter = async (target) => {
        const [view, point] = await Promise.all([page.locator("#map").boundingBox(), target.boundingBox()]);
        return [point.x + point.width / 2 - view.x - view.width / 2, point.y + point.height / 2 - view.y - view.height / 2];
    };
    const isCentered = async () => {
        assert.ok((await offsetFromMapCenter(marker)).every((offset) => Math.abs(offset) <= 2));
    };

    await page.goto(origin);
    await marker.waitFor();
    assert.equal(await marker.evaluate((node) => getComputedStyle(node).opacity), "0.55");
    await trackedRow.getByText("35 Min.").waitFor();
    await page.getByText("Filter und Legende").click();
    await page.getByRole("list", { name: "Symbollegende" }).getByText("Sonstige").waitFor();
    await page.getByLabel("Stationsart").selectOption("vehicle");
    assert.ok(await unknownRow.isVisible());
    assert.equal(await fixed.count(), 0);
    assert.equal(await page.locator("img[data-station-key='object:HAMFEST']").count(), 0);
    await page.getByLabel("Stationsart").selectOption("");
    await page.getByText("Filter und Legende").click();
    await page.getByRole("button", { name: "Vergrößern" }).click();
    const saved = (await preferences()).viewport;
    const initialFixed = await fixed.boundingBox();
    await trackedRow.click();
    await page.getByRole("button", { name: "Als Favorit speichern" }).click();
    assert.deepEqual((await preferences()).favorites, ["station:DL1XYZ-9"]);
    assert.ok(await trackedRow.getByText(/Favorit/).isVisible());
    await page.getByRole("button", { name: "Station verfolgen", exact: true }).click();
    await isCentered();
    assert.equal(await zoom(), saved.zoom);
    await page.getByText(/DL1XYZ-9 wird verfolgt/).waitFor();
    state.snapshot.stations[0] = { ...state.snapshot.stations[0], latitude: 51.6, longitude: 7.56, positionReceivedAt: fresh };
    await trackedRow.getByText("unter 1 Min.").waitFor();
    await isCentered();
    assert.equal(await zoom(), saved.zoom);
    if (process.env.APRS_QA_SCREENSHOTS) await page.screenshot({
        path: join(process.env.APRS_QA_SCREENSHOTS, "verfolgung.png"),
    });
    const beforeMissing = await marker.boundingBox();
    const positionTime = await page.locator("#station-properties div").filter({ hasText: "Position empfangen" }).locator("dd").textContent();
    state.snapshot.stations[0] = { ...state.snapshot.stations[0], mappable: false, ambiguousDigits: 2,
        positionReceivedAt: new Date(now + 1000).toISOString(), latitude: null, longitude: null };
    await page.waitForFunction(() => document.getElementById("station-properties").textContent.includes("Letzte bekannte Position"));
    assert.deepEqual(await marker.boundingBox(), beforeMissing);
    assert.equal(await page.locator("#station-properties div").filter({ hasText: "Position empfangen" }).locator("dd").textContent(), positionTime);
    assert.deepEqual((await preferences()).viewport, saved);

    await page.locator("#stop-follow").click();
    assert.equal(await marker.count(), 0);
    await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
    const afterStop = await offsetFromMapCenter(fixed);
    state.snapshot.stations[0] = { ...state.snapshot.stations[0], mappable: true, ambiguousDigits: 0,
        positionReceivedAt: new Date(now + 2000).toISOString(), latitude: 51.49, longitude: 7.43, comment: "Nach Verfolgungsende" };
    await page.waitForFunction(() => document.getElementById("station-properties").textContent.includes("Nach Verfolgungsende"));
    assert.ok((await offsetFromMapCenter(fixed)).every((offset, index) => Math.abs(offset - afterStop[index]) <= 1));

    state.snapshot.stations = state.snapshot.stations.filter((station) => station.key !== "station:DL1XYZ-9");
    await page.reload();
    await trackedRow.getByText("Favorit · Noch kein Empfang").waitFor();
    assert.equal(await marker.count(), 0);
    assert.deepEqual((await preferences()).viewport, saved);
    const reloaded = await fixed.boundingBox();
    assert.ok(Math.abs(reloaded.x - initialFixed.x) <= 1 && Math.abs(reloaded.y - initialFixed.y) <= 1);
    await trackedRow.click();
    await page.getByRole("button", { name: "Favorit entfernen" }).click();
    assert.deepEqual((await preferences()).favorites, []);
    await page.reload();
    await fixed.waitFor();
    assert.equal(await trackedRow.count(), 0);
    await page.getByRole("searchbox", { name: "Rufzeichen oder Name suchen" }).fill("dl2xyz-11");
    await page.getByRole("button", { name: "DL2XYZ-11 als Favorit speichern" }).click();
    await page.getByText("Favorit · Noch kein Empfang").waitFor();
    assert.deepEqual((await preferences()).favorites, ["station:DL2XYZ-11"]);
    assert.deepEqual(writes, []);
    assert.deepEqual(errors, []);
    await page.close();
}

async function main() {
    const browser = await chromium.launch({ executablePath: process.env.APRS_CHROME || undefined });
    try {
        await desktop(browser);
        await mobileWithoutTiles(browser);
        await localPlaceSearch(browser);
        await receptionDiagnostics(browser);
        await receptionAreaPriority(browser);
        await resetReceptionFilters(browser);
        await callsignEntryAfterStartup(browser);
        await followFavoritesFiltersAndView(browser);
        console.log("8 Browser-Szenarien bestanden (1440 × 900 und 390 × 844).");
    } finally {
        await browser.close();
    }
}

if (require.main === module) main().catch((error) => { console.error(error); process.exitCode = 1; });

module.exports = { fixture, browserFixtures };
