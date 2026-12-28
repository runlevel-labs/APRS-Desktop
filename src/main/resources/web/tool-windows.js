import { t, translate } from "./i18n.js";

const key = (name) => "aprs-desktop.window." + name;
const clamp = (value, min, max) => Math.max(min, Math.min(value, max));

function savedBounds(name) {
    try {
        const box = JSON.parse(localStorage.getItem(key(name)));
        if (box && [box.left, box.top, box.width, box.height].every(Number.isSafeInteger) &&
            box.width >= 100 && box.height >= 100) return box;
    } catch { /* Browser storage is optional. */ }
}

function containsCenter(screen, box) {
    const x = box.left + box.width / 2;
    const y = box.top + box.height / 2;
    return x >= screen.availLeft && x < screen.availLeft + screen.availWidth &&
        y >= screen.availTop && y < screen.availTop + screen.availHeight;
}

// Chromium app-mode popups use outer bounds, including the native frame.
function placement(screen, preferred) {
    const width = clamp(preferred.width, 320, screen.availWidth);
    const height = clamp(preferred.height, 240, screen.availHeight);
    const x = screen.availLeft || 0;
    const y = screen.availTop || 0;
    const restore = containsCenter(screen, preferred);
    const left = restore ? clamp(preferred.left, x, x + screen.availWidth - width)
        : Math.round(x + (screen.availWidth - width) / 2);
    const top = restore ? clamp(preferred.top, y, y + screen.availHeight - height)
        : Math.round(y + (screen.availHeight - height) / 2);
    return { left, top, width, height };
}

function remember(entry) {
    const w = entry.window;
    if (w.closed || entry.placing || w.innerWidth < 100 || w.innerHeight < 100 ||
        w.screenX <= -30000 || w.screenY <= -30000) return;
    // Keep the last normal bounds while minimized or maximized.
    if (w.outerWidth >= w.screen.availWidth && w.outerHeight >= w.screen.availHeight) return;
    const box = { left: w.screenX, top: w.screenY, width: w.outerWidth, height: w.outerHeight };
    const value = JSON.stringify(box);
    if (value === entry.last) return;
    entry.last = value;
    try { localStorage.setItem(key(entry.name), value); } catch { /* Session only. */ }
}

async function restoreOtherScreen(entry, saved) {
    try {
        const { screens } = await window.getScreenDetails();
        const w = entry.window;
        if (w.closed || entry.document !== w.document) return;
        const target = screens.find(screen => containsCenter(screen, saved)) ||
            screens.find(screen => screen.isPrimary);
        if (!target) return;
        const box = placement(target, saved);
        w.moveTo(box.left, box.top);
        w.resizeTo(box.width, box.height);
    } catch {
        // Permission denied: keep the visible placement on the opener's display.
    } finally {
        entry.placing = false;
    }
}

// One owner for polling, API requests, drafts and event handlers. Move the actual
// controls into a same-origin popup; never load another instance of app.js.
export class ToolWindows {
    constructor(tools) {
        this.tools = tools;
        this.opened = new Map();
        this.parking = document.getElementById("tool-panels");
        this.parking.remove();
        for (const tool of Object.values(tools)) this.parking.append(...tool.nodes);
        this.warning = document.getElementById("window-warning");
        window.addEventListener("pagehide", () => this.closeAll());
    }

    open(name) {
        const tool = this.tools[name];
        const existing = this.opened.get(name);
        if (existing) {
            if (!existing.window.closed) {
                this.warning.hidden = true;
                existing.window.focus();
                return true;
            }
            this.release(existing);
        }
        const saved = savedBounds(name);
        const box = placement(window.screen, saved || tool);
        const features = Object.entries(box).map(([k, v]) => k + "=" + v).join(",");
        const w = window.open("", "_blank", "popup=yes,resizable=yes,scrollbars=yes," + features);
        this.warning.hidden = Boolean(w);
        if (!w) return false;

        const doc = w.document;
        const entry = { name, window: w, document: doc };
        this.opened.set(name, entry);
        doc.body.className = "tool-window";
        // Use the already loaded local stylesheet, including on an offline about:blank document.
        const sheet = new w.CSSStyleSheet();
        const source = document.querySelector('link[href="/style.css"]').sheet;
        sheet.replaceSync(Array.from(source.cssRules, rule => rule.cssText).join("\n"));
        doc.adoptedStyleSheets = [sheet];
        doc.body.append(...tool.nodes);
        this.sync(entry);
        w.addEventListener("resize", () => remember(entry));
        w.addEventListener("pagehide", () => this.release(entry), { once: true });
        if (saved && !containsCenter(window.screen, saved) && window.screen.isExtended && window.getScreenDetails) {
            entry.placing = true;
            restoreOtherScreen(entry, saved);
        }
        // Moving a window without resizing it does not dispatch a resize event.
        entry.timer = window.setInterval(() => {
            if (w.closed) this.release(entry);
            else remember(entry);
        }, 750);
        tool.onOpen?.(doc);
        return true;
    }

    sync(entry) {
        const doc = entry.document;
        doc.documentElement.lang = document.documentElement.lang;
        doc.documentElement.dataset.font = document.documentElement.dataset.font;
        doc.title = t(this.tools[entry.name].title) + " – " + document.title;
        translate(doc);
    }

    updateLanguage() {
        for (const entry of this.opened.values()) this.sync(entry);
    }

    updateFont() {
        for (const entry of this.opened.values()) {
            entry.document.documentElement.dataset.font = document.documentElement.dataset.font;
        }
    }

    release(entry) {
        if (this.opened.get(entry.name) !== entry) return;
        this.opened.delete(entry.name);
        window.clearInterval(entry.timer);
        remember(entry);
        const tool = this.tools[entry.name];
        tool.onClose?.(entry.document);
        this.parking.append(...tool.nodes);
    }

    closeAll() {
        for (const entry of this.opened.values()) {
            this.release(entry);
            entry.window.close();
        }
    }
}
