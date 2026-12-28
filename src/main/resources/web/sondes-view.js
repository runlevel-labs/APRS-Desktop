import { numeric, t, time } from "./i18n.js";
import { SondeCharts } from "./sonde-charts.js";

const missing = "—";
export const measure = (value, unit, format = "measurement") =>
    Number.isFinite(value) ? numeric(value, format) + unit : missing;
export const nameOf = row => row.serialNumber || row.objectId || row.reportingStation || t("sondes.unnamed", { id: row.id });
const dateOf = stamp => stamp ? time(stamp, true) : missing;
const sourceName = name => name === "APRS" ? "APRS-IS" : missing;

export const sourcesOf = row => [...new Set([row.source, ...(row.sources || [])])].map(sourceName).join(" + ");

export function motion(value) {
    if (!Number.isFinite(value)) return missing;
    const label = value > 0 ? "↑ " + t("sondes.up") : value < 0 ? "↓ " + t("sondes.down") : t("sondes.level");
    return label + " · " + measure(Math.abs(value), " m/s");
}

function child(parent, tag, text, className) {
    const node = parent.ownerDocument.createElement(tag);
    if (text != null) node.textContent = text;
    if (className) node.className = className;
    parent.append(node);
    return node;
}

export class SondesView {
    constructor(panel, request, layer, currentSession) {
        this.panel = panel;
        this.request = request;
        this.rows = [];
        this.layer = layer;
        this.showMap = panel.querySelector("#sonde-show-map");
        layer.onSelect = id => {
            this.select(id);
            this.buttons.get(id)?.scrollIntoView({ block: "nearest" });
        };
        layer.toggle.addEventListener("change", () => {
            if (layer.enabled) {
                this.render();
                this.refresh(currentSession());
            } else {
                layer.update([], null);
                if (!this.active) this.reset();
            }
        });
        this.showMap.addEventListener("click", () => {
            const row = this.rows.find(item => item.id === this.selected);
            if (!row || !layer.canShow(row)) return;
            const wasEnabled = layer.enabled;
            layer.toggle.checked = true;
            layer.update(this.rows, row.id);
            layer.center(row.id);
            if (!wasEnabled) this.refresh(currentSession());
        });
        this.list = panel.querySelector("#sondes-list");
        this.state = panel.querySelector("#sondes-state");
        this.detail = panel.querySelector("#sondes-detail");
        this.fields = panel.querySelector("#sonde-fields");
        this.charts = new SondeCharts(panel.querySelector("#sonde-history"));
        this.tabs = [...panel.querySelectorAll(".sonde-tabs button")];
        this.tabs.forEach((tab, index) => {
            tab.addEventListener("click", () => this.setTab(index));
            tab.addEventListener("keydown", event => {
                const next = { ArrowLeft: 1 - index, ArrowRight: 1 - index, Home: 0, End: 1 }[event.key];
                if (next === undefined) return;
                event.preventDefault();
                this.tabs[next].focus();
                this.setTab(next);
            });
        });
        this.buttons = new Map();
    }

    open(session) {
        this.active = true;
        if (!this.session || session !== this.session) this.reset(session);
        this.render();
        this.refresh(session);
    }

    close() {
        this.active = false;
        this.setTab(0);
        if (!this.layer.enabled) this.reset();
        this.buttons.clear();
        this.list.replaceChildren();
        this.fields.replaceChildren();
    }

    setTab(index) {
        this.tabs.forEach((tab, pos) => {
            tab.setAttribute("aria-selected", String(index === pos));
            tab.tabIndex = index === pos ? 0 : -1;
        });
        this.fields.hidden = index !== 0;
        this.charts.panel.hidden = index !== 1;
        this.detail.scrollTop = 0;
        if (index === 0) this.charts.clear();
        if (!this.active) return;
        this.render();
        if (index === 1) this.refresh(this.session);
    }

    get historyId() {
        return this.active && !this.charts.panel.hidden ? this.selected : null;
    }

    reset(session = null) {
        this.pending = null;
        this.session = session;
        this.status = "loading";
        this.selected = null;
        this.signature = null;
        this.rows = [];
        this.layer.update([], null);
    }

    // Follow the existing monitor refresh. Ignore late responses after close or a backend restart.
    async refresh(session) {
        if ((!this.active && !this.layer.enabled) || !session) return;
        if (this.session !== session) {
            this.reset(session);
            this.render();
        }
        if (this.pending) return;
        const headers = { "X-APRS-Session": session };
        if (this.layer.enabled) headers["X-APRS-Sonde-Map"] = "1";
        const historyId = this.historyId;
        if (historyId != null) headers["X-APRS-Sonde-History"] = String(historyId);
        const pending = this.pending = this.request("/api/sondes", { method: "GET", headers });
        try {
            const { sondes } = await pending;
            if (this.pending !== pending) return;
            if (!Array.isArray(sondes)) throw new Error();
            const signature = JSON.stringify(sondes);
            if (this.signature === signature) return;
            this.signature = signature;
            this.rows = sondes;
            this.status = sondes.length ? null : "sondes.empty";
            this.render();
        } catch {
            if (this.pending === pending) this.failed();
        } finally {
            if (this.pending === pending) {
                this.pending = null;
                // A selection may have changed while the shared request was in flight.
                if (this.historyId != null && this.historyId !== historyId) this.refresh(session);
            }
        }
    }

    failed() {
        if (!this.active && !this.layer.enabled) return;
        this.pending = null;
        this.signature = null;
        this.rows = [];
        this.status = "sondes.error";
        this.render();
    }

    select(id) {
        this.selected = id;
        this.detail.scrollTop = 0;
        this.render();
        if (this.historyId != null) this.refresh(this.session);
    }

    render() {
        const ids = new Set(this.rows.map(row => row.id));
        if (!ids.has(this.selected)) this.selected = this.active ? this.rows[0]?.id : null;
        if (this.layer.enabled) this.layer.update(this.rows, this.selected);
        if (!this.active) return;
        for (const [id, button] of this.buttons) {
            if (!ids.has(id)) {
                button.remove();
                this.buttons.delete(id);
            }
        }
        this.panel.querySelector("#sondes-count").textContent = this.rows.length ? numeric(this.rows.length) : "";
        this.state.hidden = !this.status;
        this.detail.hidden = Boolean(this.status);
        if (this.status) {
            this.charts.clear();
            this.state.classList.toggle("error", this.status === "sondes.error");
            this.state.textContent = t(this.status);
            return;
        }
        const current = this.rows.find(row => row.id === this.selected);
        for (const row of this.rows) {
            const id = row.id;
            let button = this.buttons.get(id);
            if (!button) {
                button = child(this.list, "button", null, "message-conversation sonde-entry");
                button.type = "button";
                button.addEventListener("click", () => this.select(id));
                this.buttons.set(id, button);
            }
            button.setAttribute("aria-current", String(row.id === current.id));
            button.replaceChildren();
            const top = child(button, "span", null, "message-preview-heading");
            child(top, "strong", nameOf(row));
            child(top, "time", row.receivedAt ? time(row.receivedAt) : missing);
            const line = child(button, "span", null, "message-preview-heading");
            child(line, "span", row.sondeType || missing);
            child(line, "span", measure(row.altitudeMeters, " m"), "sonde-value");
            child(button, "span", sourcesOf(row), "sonde-source");
            if (row.stale) child(button, "span", t("sondes.stale"), "sonde-stale");
        }
        this.show(current);
    }

    show(row) {
        this.showMap.disabled = !this.layer.canShow(row);
        this.detail.querySelector("#sonde-name").textContent = nameOf(row);
        const freshness = this.detail.querySelector("#sonde-freshness");
        freshness.classList.toggle("sonde-stale", row.stale);
        freshness.textContent = t(row.stale ? "sondes.stale" : "sondes.current");
        if (!this.charts.panel.hidden) {
            this.charts.show(row.history);
            return;
        }
        this.fields.replaceChildren();
        const section = (title, items) => {
            const group = child(this.fields, "section", null, "details-group");
            child(group, "h3", t(title));
            const list = child(group, "dl");
            for (const [label, value, style = "sonde-value"] of items) {
                const cell = child(list, "div");
                child(cell, "dt", t(label));
                child(cell, "dd", value || missing, !value || value === missing ? "sonde-missing" : style);
            }
        };
        const v = row.verticalSpeedMps;
        section("sondes.flight", [
            ["altitude", measure(row.altitudeMeters, " m")],
            ["sondes.vertical", motion(v), v > 0 ? "sonde-up" : v < 0 ? "sonde-down" : "sonde-neutral"],
            ["sondes.horizontal", measure(row.horizontalSpeedMps, " m/s")],
            ["latitude", measure(row.latitude, "°", "coordinate")],
            ["longitude", measure(row.longitude, "°", "coordinate")],
            ["course", measure(row.courseDegrees, "°")],
        ]);
        section("weather.title", [
            ["weather.temperature", measure(row.temperatureCelsius, " °C")],
            ["weather.humidity", measure(row.humidityPercent, " %")],
            ["weather.pressure", measure(row.pressureHpa, " hPa")],
        ]);
        section("sondes.reception", [
            ["sondes.serial", row.serialNumber, "sonde-id"],
            ["sondes.object", row.objectId, "sonde-id"],
            ["sondes.type", row.sondeType, ""],
            ["sondes.frequency", measure(row.frequencyMhz, " MHz", "number")],
            ["sondes.source", sourceName(row.source), ""],
            ["sondes.reporter", row.reportingStation, "sonde-id"],
            ["sondes.measured", dateOf(row.measuredAt), ""],
            ["sondes.receptionTime", dateOf(row.receivedAt), ""],
            ["sondes.stations", row.reportingStations.join(", "), "sonde-id"],
        ]);
    }
}
