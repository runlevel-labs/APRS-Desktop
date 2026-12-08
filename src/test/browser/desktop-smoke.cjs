/* Desktop browser checks with the local UI and simulated APRS and map responses. */
const assert = require("node:assert/strict");
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || "playwright");
const { fixture, browserFixtures } = require("./map-smoke.cjs");

const origin = new URL(process.env.APRS_TEST_URL || "http://127.0.0.1:8080").origin;
const station = "station:DL1XYZ-9";
const row = (page, key = station) => page.locator(`button[data-station-key="${key}"]`);
const nav = (page, view) => page.locator(`nav button[data-view="${view}"]`);

async function open(page) {
    const snapshot = { ...fixture(), sessionId: "desktop-browser-test" };
    const check = await browserFixtures(page, { snapshot, failTiles: false });
    await page.goto(origin);
    await row(page).waitFor();
    return { ...check, snapshot };
}

async function navigation(browser) {
    const page = await browser.newPage({ viewport: { width: 1280, height: 720 } });
    const { errors } = await open(page);
    assert.equal(await nav(page, "map").getAttribute("aria-current"), "page");
    assert.equal(await page.locator("#packet-monitor").getAttribute("open"), null);
    assert.equal(await page.locator("#packet-rate").textContent(), "123");
    await nav(page, "stations").focus();
    await page.keyboard.press("Enter");
    assert.equal(await nav(page, "stations").getAttribute("aria-current"), "page");
    assert.equal(await page.evaluate(() => document.activeElement.id), "station-search");
    await nav(page, "tracking").click();
    assert.ok(await page.locator("#tracking-hint").isVisible());
    await row(page).click();
    await nav(page, "tracking").click();
    assert.equal(await page.evaluate(() => document.activeElement.id), "follow-station");
    await page.keyboard.press("Enter");
    await page.getByText(/^DL1XYZ-9 wird verfolgt/).waitFor();
    await page.locator("#stop-follow").click();
    await page.locator("#favorite-station").click();
    await nav(page, "favorites").click();
    assert.equal(await page.locator("button.station-row").count(), 1);
    assert.ok(await row(page).isVisible());
    assert.equal(await page.locator("img[data-station-key]").count(), 6);
    await nav(page, "diagnosis").click();
    assert.ok(await page.locator("#reception-diagnostics").evaluate((node) => node.open));
    await nav(page, "map").click();
    assert.equal(await page.locator("#reception-diagnostics").getAttribute("open"), null);
    await nav(page, "info").click();
    const info = page.getByRole("dialog", { name: "Info" });
    await info.getByText("v0.9.1").waitFor();
    const signature = info.locator('p:has(strong)').filter({ hasText: 'Powered by Heart ❤️' });
    assert.ok(await signature.isVisible());
    assert.equal(await signature.innerText(), "Powered by Heart ❤️\nTom + Gina + Sir Codi 👻");
    await page.keyboard.press("Escape");
    await page.locator('nav [data-view="map"][aria-current="page"]').waitFor();
    const toggle = page.getByRole("button", { name: "Navigation einklappen" });
    await toggle.click();
    assert.equal(await page.locator("#navigation-toggle").getAttribute("aria-expanded"), "false");
    assert.equal(Math.round((await page.locator("nav").boundingBox()).width), 62);
    await page.reload();
    await page.getByRole("button", { name: "Navigation ausklappen" }).waitFor();
    await page.getByRole("button", { name: "Stationen" }).click();
    assert.equal(await page.locator("button.station-row").count(), 7);
    assert.deepEqual(errors, []);
    await page.close();
}

async function displaySettings(browser) {
    const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } });
    const { errors, snapshot } = await open(page);
    await nav(page, "settings").click();
    await page.getByLabel("Sprache").selectOption("en");
    await page.getByRole("heading", { name: "Live map" }).waitFor();
    assert.equal(await page.locator("html").getAttribute("lang"), "en");
    await page.getByRole("button", { name: "Zoom in" }).waitFor();
    await page.getByRole("link", { name: "© OpenStreetMap contributors" }).waitFor();
    await page.getByRole("button", { name: "Reception area · 50 km" }).waitFor();
    await page.getByLabel("Text size").selectOption("largest");
    await page.getByLabel("Callsigns on map markers").check();
    assert.equal(await page.locator("html").getAttribute("data-font"), "largest");
    assert.equal(await page.locator(".station-tooltip").count(), 6);
    await nav(page, "stations").click();
    await row(page).click();
    await page.getByRole("button", { name: "Show all station details" }).click();
    await page.getByText("Distance from reception location", { exact: true }).waitFor();
    assert.equal(await page.locator("#station-properties div").filter({ hasText: "Distance from reception location" })
        .locator("dd").textContent(), "0 km");
    await row(page, "station:DB0RVR-9").click();
    const detailDistance = page.locator("#station-properties div").filter({ hasText: "Distance from reception location" }).locator("dd");
    assert.ok(Math.abs(parseFloat(await detailDistance.textContent()) - 24.2) < 0.5);
    await row(page, "station:DO1ABC-7").click();
    assert.equal(await detailDistance.textContent(), "–");
    await nav(page, "diagnosis").click();
    await page.getByText("Received APRS packets", { exact: true }).waitFor();
    snapshot.status = "RETRYING";
    snapshot.detail = "Der APRS-IS-Server antwortet momentan nicht.";
    await page.getByText(/The APRS-IS server is not responding/).waitFor();
    await page.reload();
    await page.getByRole("heading", { name: "Live map" }).waitFor();
    assert.equal(await page.locator("html").getAttribute("data-font"), "largest");
    await page.locator(".station-tooltip").first().waitFor();
    assert.equal(await page.locator(".station-tooltip").count(), 6);
    await nav(page, "settings").click();
    await page.getByLabel("Callsigns on map markers").uncheck();
    await page.waitForFunction(() => document.querySelectorAll(".station-tooltip").length === 0);
    await page.getByLabel("Text size").selectOption("large");
    assert.equal(await page.locator("html").getAttribute("data-font"), "large");
    await page.getByLabel("Language").selectOption("de");
    await page.getByText(/Der APRS-IS-Server antwortet momentan nicht/).waitFor();
    assert.deepEqual(errors, []);
    await page.close();
}

async function quit(browser) {
    const page = await browser.newPage();
    const { errors } = await open(page);
    const requests = [];
    await page.route(origin + "/api/quit", async (route) => {
        requests.push({ method: route.request().method(), headers: await route.request().allHeaders() });
        await route.fulfill({ status: 202, json: { quitting: true } });
    });
    await nav(page, "quit").click();
    const dialog = page.getByRole("dialog", { name: "RUNLEVEL LABS Packet Monitor beenden?" });
    assert.equal(await page.evaluate(() => document.activeElement.textContent), "Abbrechen");
    await dialog.getByRole("button", { name: "Abbrechen" }).click();
    assert.equal(requests.length, 0);
    await nav(page, "quit").click();
    await dialog.getByRole("button", { name: "Beenden", exact: true }).click();
    await page.getByRole("heading", { name: "RUNLEVEL LABS Packet Monitor wurde beendet." }).waitFor();
    assert.equal(requests.length, 1);
    assert.equal(requests[0].method, "POST");
    assert.equal(requests[0].headers["x-aprs-session"], "desktop-browser-test");
    assert.equal(requests[0].headers.origin, origin);
    const monitorRequests = [];
    page.on("request", (request) => {
        if (request.url() === origin + "/api/monitor") monitorRequests.push(request.url());
    });
    await page.waitForTimeout(2200);
    assert.equal(monitorRequests.length, 0);
    assert.deepEqual(errors, []);
    await page.close();
}

async function layouts(browser) {
    for (const [width, height] of [[1280, 720], [1920, 1080], [2560, 1440], [390, 844]]) {
        const page = await browser.newPage({ viewport: { width, height } });
        const { errors } = await open(page);
        const values = await page.evaluate(() => {
            const rect = (selector) => document.querySelector(selector).getBoundingClientRect().toJSON();
            return {
                viewport: [innerWidth, innerHeight],
                content: [document.documentElement.scrollWidth, document.documentElement.scrollHeight],
                map: rect("#map-panel"), sidebar: rect("#station-sidebar"), nav: rect("nav"),
            };
        });
        assert.ok(values.content[0] <= values.viewport[0] + 1, `horizontal overflow at ${width}`);
        assert.ok(values.map.height >= 380, `map height at ${width}: ${values.map.height}`);
        if (width >= 1280) {
            assert.ok(values.content[1] <= values.viewport[1] + 1, `outer scrolling at ${width}`);
            assert.equal(values.nav.width, 180);
            assert.ok(values.map.right < values.sidebar.left);
            assert.ok(Math.abs(values.map.bottom - values.sidebar.bottom) <= 1);
            assert.ok(values.sidebar.right >= width - 18);
        } else {
            assert.ok(values.sidebar.top >= values.map.bottom);
        }
        assert.ok(await page.locator("#attribution").isVisible());
        assert.deepEqual(errors, []);
        await page.close();
    }
}

async function browserZoom() {
    const context = await chromium.launchPersistentContext("", {
        executablePath: process.env.APRS_CHROME || undefined, viewport: { width: 1440, height: 900 },
        args: ["--lang=en-US"],
    });
    try {
        const page = await context.newPage();
        await open(page);
        const settings = await context.newPage();
        await settings.goto("chrome://settings/appearance");
        const zoom = settings.getByRole("combobox", { name: /Page zoom|Seitenzoom/ });
        for (const factor of [125, 150, 200]) {
            await zoom.selectOption({ label: `${factor}%` });
            await page.reload();
            await page.waitForFunction((percent) => Math.round(devicePixelRatio * 100) === percent, factor);
            assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1));
            await page.getByRole("button", { name: "Einstellungen" }).focus();
            await page.keyboard.press("Enter");
            await page.getByLabel("Sprache").waitFor();
        }
    } finally {
        await context.close();
    }
}

async function main() {
    const browser = await chromium.launch({ executablePath: process.env.APRS_CHROME || undefined });
    try {
        await navigation(browser);
        await displaySettings(browser);
        await quit(browser);
        await layouts(browser);
    } finally {
        await browser.close();
    }
    await browserZoom();
    console.log("5 Desktop-Prüfgruppen bestanden (4 Fenstergrößen, 3 echte Browserzoomstufen).");
}

main().catch((error) => { console.error(error); process.exitCode = 1; });
