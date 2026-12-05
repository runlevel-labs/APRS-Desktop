/* Browser checks for received APRS messages. All fixture messages stay in this browser test. */
const assert = require("node:assert/strict");
const { join } = require("node:path");
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || "playwright");
const { browserFixtures, fixture } = require("./map-smoke.cjs");

const origin = new URL(process.env.APRS_TEST_URL || "http://127.0.0.1:8080").origin;
const sessionId = "test-message-session";
const unsafe = "<img src=x onerror='window.aprsInjected=true'> & Funkruf";
const longText = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ01234";

function message(sequence, type, text, recipient = null, id = null) {
    return {
        sequence, type, text, recipient, id, sender: "DL1ABC-7",
        receivedAt: new Date(Date.now() - (10 - sequence) * 1000).toISOString(),
    };
}

function feed() {
    const snapshot = fixture();
    snapshot.sessionId = sessionId;
    snapshot.callsign = "N0CALL-5";
    const inbox = {
        through: 6, revision: 7, unread: 6,
        entries: [
            message(6, "BROADCAST", "Ortsrunde an alle", "ALL"),
            message(5, "BULLETIN", "Hinweis fuer WX", "BLN2WX", "2"),
            message(4, "STATUS", "Empfang bereit"),
            message(3, "ANNOUNCEMENT", "Termin der Ortsrunde", "BLNA", "A"),
            message(2, "BULLETIN", longText, "BLN2", "2"),
            message(1, "PERSONAL", unsafe, "N0CALL-5", "a9"),
        ],
    };
    snapshot.messageInbox = inbox;
    return { snapshot, inbox };
}

async function setup(page, state, { addDuringRead = false } = {}) {
    const { errors } = await browserFixtures(page, state);
    const reads = [];
    const clears = [];
    for (const [action, requests] of [["read", reads], ["clear", clears]]) {
        await page.route((url) => url.origin === origin && url.pathname === `/api/messages/${action}`, async (route) => {
            const request = route.request();
            const headers = await request.allHeaders();
            const through = Number(new URL(request.url()).searchParams.get("through"));
            assert.equal(request.method(), "POST");
            assert.equal(headers.origin, origin);
            assert.equal(headers["x-aprs-session"], sessionId);
            requests.push(through);
            const inbox = state.inbox;
            if (action === "read" && addDuringRead && requests.length === 1) {
                inbox.through++;
                inbox.entries.unshift(message(inbox.through, "STATUS", "Neuer Status beim Lesen"));
            }
            if (action === "clear") inbox.entries = inbox.entries.filter((entry) => entry.sequence > through);
            inbox.unread = inbox.entries.filter((entry) => entry.sequence > through).length;
            inbox.revision++;
            await route.fulfill({ json: inbox });
        });
    }
    return { errors, reads, clears };
}

async function interaction(browser) {
    const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    const state = feed();
    const { errors, reads, clears } = await setup(page, state, { addDuringRead: true });
    const dialogs = [];
    page.on("dialog", async (dialog) => {
        dialogs.push(dialog.type());
        await dialog.dismiss();
    });
    await page.goto(origin);
    const menu = page.locator("#messages-nav");
    const badge = page.locator("#messages-unread");
    await page.getByRole("button", { name: "Meldungen, ungelesen 6", exact: true }).waitFor();
    assert.equal(await badge.textContent(), "6");
    assert.equal(await page.locator("#messages-panel").isVisible(), false);
    const station = page.locator("button[data-station-key='station:DL1XYZ-9']");
    await station.click();
    await menu.focus();
    await page.keyboard.press("Enter");
    const panel = page.getByRole("region", { name: "Meldungen", exact: true });
    await panel.waitFor();
    await page.getByText("Neuer Status beim Lesen", { exact: true }).waitFor();
    await badge.waitFor({ state: "hidden" });
    assert.deepEqual(reads, [6, 7]);
    assert.equal(await page.evaluate(() => document.activeElement.id), "messages-heading");
    const rows = panel.locator("tbody tr");
    assert.equal(await rows.count(), 7);
    assert.equal(await rows.first().locator("td").last().textContent(), "Neuer Status beim Lesen");
    await panel.getByLabel("Meldungen filtern").selectOption("personal");
    assert.equal(await rows.count(), 1);
    assert.equal(await rows.first().locator("td").last().evaluate((cell) => cell.firstChild.textContent), unsafe);
    assert.equal(await panel.locator("img, script").count(), 0);
    assert.equal(await page.evaluate(() => window.aprsInjected), undefined);
    await panel.getByText("An N0CALL-5 · ID a9", { exact: true }).waitFor();
    await panel.getByLabel("Meldungen filtern").selectOption("public");
    assert.equal(await rows.count(), 6);
    await panel.getByText("Rundmeldung", { exact: true }).waitFor();
    await panel.getByText("An BLN2WX · ID 2", { exact: true }).waitFor();
    assert.equal(await rows.last().locator("td").last().evaluate((cell) => cell.firstChild.textContent), longText);
    assert.equal(await page.locator("input[type=password]").count(), 0);
    assert.equal(await page.evaluate(() => JSON.stringify(localStorage).includes("Ortsrunde an alle")), false);

    await panel.getByRole("button", { name: "Meldungsliste leeren" }).click();
    await panel.getByText("Alle bisherigen Meldungen leeren?", { exact: true }).waitFor();
    assert.equal(await page.evaluate(() => document.activeElement.id), "messages-cancel");
    await panel.getByRole("button", { name: "Abbrechen" }).click();
    assert.deepEqual(clears, []);
    assert.equal(await rows.count(), 6);
    await panel.getByRole("button", { name: "Meldungsliste leeren" }).click();
    await panel.getByRole("button", { name: "Jetzt leeren" }).click();
    await panel.getByText("Noch keine Meldungen empfangen.", { exact: true }).waitFor();
    assert.deepEqual(clears, [7]);
    await page.getByRole("button", { name: "Karte", exact: true }).click();
    assert.equal(await station.getAttribute("aria-pressed"), "true");
    assert.equal(await page.locator("#map-panel").isVisible(), true);
    assert.deepEqual(errors, []);
    assert.deepEqual(dialogs, []);
    await page.close();
}

async function layout(browser, { width, height, font, language, capture }) {
    const page = await browser.newPage({ viewport: { width, height } });
    const state = feed();
    const { errors } = await setup(page, state);
    await page.addInitScript(({ font, language }) => {
        localStorage.setItem("aprs-desktop.display", JSON.stringify({ font, language }));
    }, { font, language });
    await page.goto(origin);
    const title = language === "en" ? "Messages" : "Meldungen";
    await page.getByRole("button", { name: new RegExp(`^${title},`) }).click();
    const table = page.getByRole("table", { name: title, exact: true });
    await table.waitFor();
    assert.deepEqual(await table.getByRole("columnheader").allTextContents(),
        language === "en" ? ["Received", "Sender", "Type", "Message"] : ["Empfangszeit", "Absender", "Typ", "Meldung"]);
    assert.equal(await page.locator("html").getAttribute("data-font"), font);
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1));
    if (width > 640) {
        const headers = await table.getByRole("columnheader").evaluateAll((cells) =>
            cells.map((cell) => cell.getBoundingClientRect().width));
        assert.ok(headers[3] > headers[0] + headers[1], "the text column gets the largest share");
    }
    const rows = table.locator("tbody tr");
    assert.equal(await rows.nth(4).locator("td").last().evaluate((cell) => cell.firstChild.textContent), longText);
    await table.getByText(language === "en" ? "Broadcast" : "Rundmeldung", { exact: true }).waitFor();
    if (capture && process.env.APRS_QA_MESSAGES_DIR) {
        await page.screenshot({ path: join(process.env.APRS_QA_MESSAGES_DIR, capture), fullPage: width < 960 });
    }
    assert.deepEqual(errors, []);
    await page.close();
}

async function main() {
    const browser = await chromium.launch({ executablePath: process.env.APRS_CHROME || undefined });
    try {
        await interaction(browser);
        for (const settings of [
            { width: 1280, height: 720, font: "normal", language: "de", capture: "meldungen-0.9.0.png" },
            { width: 1920, height: 1080, font: "large", language: "en" },
            { width: 390, height: 844, font: "largest", language: "de", capture: "meldungen-0.9.0-mobil.png" },
        ]) await layout(browser, settings);
        console.log("Meldungen: Interaktion und drei Sprach-/Schrift-/Layoutkombinationen bestanden.");
    } finally {
        await browser.close();
    }
}

main().catch((error) => { console.error(error); process.exitCode = 1; });
