/* Browser checks for APRS weather details with local fixture data. */
const assert = require("node:assert/strict");
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || "playwright");
const { fixture, browserFixtures } = require("./map-smoke.cjs");

const origin = new URL(process.env.APRS_TEST_URL || "http://127.0.0.1:8080").origin;
const positioned = "station:DL1XYZ-9";
const positionless = "station:DB0RVR-9";

function value(section, label) {
    return section.locator("dl > div").filter({ has: section.page().getByText(label, { exact: true }) }).locator("dd");
}

async function weatherDetails(browser, viewport) {
    const snapshot = fixture();
    const first = snapshot.stations[0];
    const second = snapshot.stations[1];
    const now = Date.now();
    Object.assign(first, {
        symbol: "_", speedKmh: null, courseDegrees: null,
        receivedAt: new Date(now - 1000).toISOString(),
        weather: {
            receivedAt: new Date(now - 190000).toISOString(), temperatureCelsius: -21.6667, humidityPercent: 100,
            pressureHpa: 1013.2, windDirectionDegrees: 90, windSpeedKmh: 7.408, windGustKmh: 8.04672,
            rainLastHourMm: 0.508, rainLast24HoursMm: 6.35, rainSinceMidnightMm: 3.048,
        },
    });
    Object.assign(second, {
        type: "WEATHER", latitude: null, longitude: null, mappable: false, symbol: null,
        positionReceivedAt: null, weather: { receivedAt: new Date(now).toISOString(), rainLastHourMm: 0 },
    });
    const page = await browser.newPage({ viewport });
    const { errors } = await browserFixtures(page, { snapshot });
    await page.goto(origin);

    await page.locator(`img[data-station-key="${positioned}"]`).click();
    await page.getByRole("button", { name: "Alle Stationsdetails anzeigen" }).click();
    const german = page.getByRole("region", { name: "Wetterdaten" });
    await german.waitFor();
    assert.equal(await value(german, "Temperatur").textContent(), "-21,7 °C");
    assert.equal(await value(german, "Relative Luftfeuchtigkeit").textContent(), "100 %");
    assert.equal(await value(german, "Luftdruck").textContent(), "1.013,2 hPa");
    assert.equal(await value(german, "Windrichtung").textContent(), "90° · O");
    assert.equal(await value(german, "Windgeschwindigkeit").textContent(), "7,4 km/h");
    assert.equal(await value(german, "Windböen").textContent(), "8 km/h");
    assert.equal(await value(german, "Niederschlag letzte Stunde").textContent(), "0,5 mm");
    assert.equal(await value(german, "Niederschlag letzte 24 Stunden").textContent(), "6,4 mm");
    assert.equal(await value(german, "Niederschlag seit Mitternacht").textContent(), "3 mm");
    assert.equal(await value(german, "Alter des Wetterberichts").textContent(), "3 Min.");
    assert.notEqual(await value(german, "Wetterbericht empfangen").textContent(), "–");
    const movement = page.locator("#motion-properties div").filter({ has: page.getByText("Geschwindigkeit", { exact: true }) });
    assert.equal(await movement.locator("dd").textContent(), "–");

    const row = page.locator(`button[data-station-key="${positionless}"]`);
    await row.click();
    assert.equal(await page.locator(`img[data-station-key="${positionless}"]`).count(), 0);
    assert.equal(await value(german, "Temperatur").textContent(), "–");
    assert.equal(await value(german, "Niederschlag letzte Stunde").textContent(), "0 mm");

    second.weather = { receivedAt: new Date(now + 1000).toISOString(), humidityPercent: 55, windDirectionDegrees: 112 };
    await german.getByText("55 %", { exact: true }).waitFor();
    assert.equal(await value(german, "Niederschlag letzte Stunde").textContent(), "–");
    assert.equal(await value(german, "Windrichtung").textContent(), "112° · OSO");

    await page.getByRole("button", { name: "Einstellungen", exact: true }).click();
    await page.getByLabel("Sprache").selectOption("en");
    await page.getByRole("button", { name: "Close settings" }).click();
    await page.getByRole("button", { name: "Station Details", exact: true }).click();
    const english = page.getByRole("region", { name: "Weather data" });
    await english.waitFor();
    assert.equal(await value(english, "Wind direction").textContent(), "112° · ESE");
    assert.equal(await value(english, "Wind gusts").textContent(), "–");
    await page.locator('button[data-station-key="station:DL8AIR-15"]').click();
    assert.equal(await english.count(), 0);
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), viewport.width);
    assert.deepEqual(errors, []);
    await page.close();
}

async function main() {
    const browser = await chromium.launch({ executablePath: process.env.APRS_CHROME || undefined });
    try {
        await weatherDetails(browser, { width: 1440, height: 900 });
        await weatherDetails(browser, { width: 390, height: 844 });
        console.log("2 Wetter-Browser-Szenarien bestanden (Desktop und Mobilansicht).");
    } finally {
        await browser.close();
    }
}

main().catch((error) => { console.error(error); process.exitCode = 1; });
