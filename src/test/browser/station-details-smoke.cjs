/* Browser checks for station selection, navigation and responsive details. */
const assert = require("node:assert/strict");
const { join } = require("node:path");
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || "playwright");
const { browserFixtures, fixture } = require("./map-smoke.cjs");

const origin = new URL(process.env.APRS_TEST_URL || "http://127.0.0.1:8080").origin;
const weatherKey = "station:DL1XYZ-9";
const secondKey = "station:DB0RVR-9";
const row = (page, key) => page.locator(`button[data-station-key="${key}"]`);
const marker = (page, key) => page.locator(`img[data-station-key="${key}"]`);
const details = (page) => page.locator("#station-details-view");
const summary = (page) => page.locator("#station-summary");

function snapshot() {
    const data = fixture();
    const now = Date.now();
    Object.assign(data.stations[0], {
        symbol: "_", speedKmh: null, courseDegrees: null, altitudeMeters: null,
        receivedAt: new Date(now - 20000).toISOString(),
        positionReceivedAt: new Date(now - 20000).toISOString(),
        comment: "Messwerte der lokalen Teststation.",
        weather: {
            receivedAt: new Date(now - 80000).toISOString(), temperatureCelsius: 1.5, humidityPercent: 100,
            pressureHpa: 1014.3, windDirectionDegrees: 45, windSpeedKmh: 7.4, windGustKmh: 9.7,
            rainLastHourMm: 0, rainLast24HoursMm: 3.2, rainSinceMidnightMm: null,
        },
    });
    Object.assign(data.stations[1], { symbol: "_", comment: "Wettersymbol ohne empfangenen Wetterbericht." });
    data.callsign = "N0CALL";
    data.packets[0].receivedAt = data.stations[0].receivedAt;
    data.packetsLastMinute = 1;
    return data;
}

async function navigation(browser) {
    const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    const state = { snapshot: snapshot() };
    const { errors } = await browserFixtures(page, state);
    await page.goto(origin);
    assert.deepEqual(await page.locator("nav [data-view]").evaluateAll((buttons) => buttons.map((button) => button.dataset.view)),
        ["map", "stations", "details", "tracking", "favorites", "messages", "settings", "diagnosis", "info", "quit"]);
    const detailsMenu = page.getByRole("button", { name: "Stationsdetails", exact: true });
    await detailsMenu.focus();
    await page.keyboard.press("Enter");
    await details(page).getByText("Wähle eine Station aus der Stationsliste.", { exact: true }).waitFor();
    assert.equal(await detailsMenu.getAttribute("aria-current"), "page");
    assert.equal(await page.evaluate(() => document.activeElement.id), "station-details-heading");
    assert.ok(await page.locator("#station-search").isVisible());
    assert.equal(await summary(page).isVisible(), false);
    assert.equal(await page.locator("#map-panel").isVisible(), false);

    await row(page, secondKey).click();
    await details(page).getByText("Wettersymbol ohne empfangenen Wetterbericht.", { exact: true }).waitFor();
    assert.equal(await page.locator("#station-weather").isVisible(), false);
    assert.equal(await row(page, secondKey).getAttribute("aria-pressed"), "true");
    assert.equal(await page.evaluate(() => document.activeElement.dataset.stationKey), secondKey);
    await row(page, weatherKey).click();
    await details(page).getByRole("heading", { name: "Wetterdaten", exact: true }).waitFor();
    assert.equal(await details(page).locator("#details-name").textContent(), "DL1XYZ-9");
    assert.equal(await row(page, secondKey).getAttribute("aria-pressed"), "false");
    assert.equal(await row(page, weatherKey).getAttribute("aria-pressed"), "true");
    await details(page).getByRole("heading", { name: "Stationsinformationen", exact: true }).waitFor();
    await details(page).getByRole("heading", { name: "Bewegungsdaten", exact: true }).waitFor();
    assert.equal(await details(page).locator("#motion-properties dd").first().textContent(), "–");
    assert.equal(await details(page).locator("#weather-properties dd").nth(4).textContent(), "7,4 km/h");

    const mapMenu = page.getByRole("button", { name: "Karte", exact: true });
    await mapMenu.click();
    await marker(page, weatherKey).waitFor();
    assert.ok(await marker(page, weatherKey).evaluate((icon) => icon.classList.contains("is-selected")));
    assert.equal(await summary(page).locator("#selected-name").textContent(), "DL1XYZ-9");
    assert.equal(await summary(page).getByRole("heading", { name: "Wetterdaten", exact: true }).count(), 0);
    await page.getByRole("button", { name: "Vergrößern" }).click();
    const preferences = () => page.evaluate(() => localStorage.getItem("aprs-desktop.map-preferences.v1"));
    const savedViewport = await preferences();
    assert.ok(savedViewport);
    const markerBefore = await marker(page, weatherKey).boundingBox();
    await summary(page).getByRole("button", { name: "Alle Stationsdetails anzeigen", exact: true }).click();
    assert.equal(await details(page).locator("#details-name").textContent(), "DL1XYZ-9");
    assert.equal(await row(page, weatherKey).getAttribute("aria-pressed"), "true");
    await mapMenu.click();
    await marker(page, weatherKey).waitFor();
    assert.equal(await preferences(), savedViewport);
    assert.deepEqual(await marker(page, weatherKey).boundingBox(), markerBefore);

    await marker(page, weatherKey).click();
    await summary(page).getByRole("button", { name: "Alle Stationsdetails anzeigen", exact: true }).click();
    state.snapshot.stations = state.snapshot.stations.filter((station) => station.key !== weatherKey);
    await details(page).getByText("Wähle eine Station aus der Stationsliste.", { exact: true }).waitFor();
    assert.equal(await page.locator("#station-weather").isVisible(), false);
    assert.deepEqual(errors, []);
    await page.close();
}

async function layout(browser, { width, height, font, language, capture }) {
    const page = await browser.newPage({ viewport: { width, height } });
    const { errors } = await browserFixtures(page, { snapshot: snapshot() });
    await page.addInitScript(({ font, language }) => {
        localStorage.setItem("aprs-desktop.display", JSON.stringify({ font, language }));
    }, { font, language });
    await page.goto(origin);
    const title = language === "en" ? "Station Details" : "Stationsdetails";
    await page.getByRole("button", { name: title, exact: true }).click();
    await row(page, weatherKey).click();
    await details(page).getByRole("heading", { name: language === "en" ? "Weather data" : "Wetterdaten", exact: true }).waitFor();
    const geometry = await page.evaluate(() => {
        const element = (id) => document.getElementById(id);
        const panel = element("station-details-view").getBoundingClientRect();
        const sidebar = element("station-sidebar").getBoundingClientRect();
        const body = element("station-details-body");
        return {
            panelRight: panel.right, panelBottom: panel.bottom, panelWidth: panel.width,
            sidebarLeft: sidebar.left, sidebarTop: sidebar.top, sidebarWidth: sidebar.width,
            pageWidth: document.documentElement.scrollWidth, pageHeight: document.documentElement.scrollHeight,
            detailWidth: body.clientWidth, detailScrollWidth: body.scrollWidth,
            detailHeight: body.clientHeight, detailScrollHeight: body.scrollHeight,
            font: document.documentElement.dataset.font,
        };
    });
    assert.equal(geometry.font, font);
    assert.ok(geometry.pageWidth <= width + 1);
    assert.ok(geometry.detailScrollWidth <= geometry.detailWidth + 1);
    assert.ok(await page.locator("#station-search").isVisible());
    if (width >= 1280) {
        assert.ok(geometry.panelWidth > geometry.sidebarWidth && geometry.sidebarLeft > geometry.panelRight);
        assert.ok(geometry.pageHeight <= height + 1, "desktop page should leave scrolling to the panels");
        if (font === "normal" || width >= 1920) {
            assert.ok(geometry.detailScrollHeight <= geometry.detailHeight + 1,
                `detail groups at ${width} × ${height} (${font}) need ${geometry.detailScrollHeight}px for ${geometry.detailHeight}px`);
        }
    } else {
        assert.ok(geometry.sidebarTop > geometry.panelBottom);
        assert.equal(await page.evaluate(() => document.activeElement.id), "station-details-heading");
    }
    if (capture && process.env.APRS_QA_DETAILS_DIR) {
        await page.screenshot({ path: join(process.env.APRS_QA_DETAILS_DIR, capture), fullPage: width < 960 });
    }
    assert.deepEqual(errors, []);
    await page.close();
}

async function main() {
    const browser = await chromium.launch({ executablePath: process.env.APRS_CHROME || undefined });
    try {
        await navigation(browser);
        for (const [width, height] of [[1280, 720], [1920, 1080], [390, 844]]) {
            for (const font of ["normal", "large", "largest"]) {
                const language = font === "large" ? "en" : "de";
                const capture = width === 1920 && font === "normal" ? "stationsdetails-0.7.0.png"
                    : width === 390 && font === "largest" ? "stationsdetails-0.7.0-mobil.png" : undefined;
                await layout(browser, { width, height, font, language, capture });
            }
        }
        console.log("Stationsdetails: Navigation und 9 Layoutkombinationen bestanden.");
    } finally {
        await browser.close();
    }
}

main().catch((error) => { console.error(error); process.exitCode = 1; });
