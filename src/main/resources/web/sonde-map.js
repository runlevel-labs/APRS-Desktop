import { t } from "./i18n.js";
import { coordinates } from "./station-format.js";
import { measure, motion, nameOf, sourcesOf } from "./sondes-view.js";

// Static original balloon, suspension line and instrument package. All received text uses textContent.
const balloon = `<svg viewBox="0 0 36 44" width="36" height="44" aria-hidden="true">
    <g stroke="#0b1c2a" stroke-width="2" stroke-linejoin="round" fill="currentColor">
        <path d="M18 28C12 25 6 19 6 13a12 12 0 1 1 24 0c0 6-6 12-12 15Z"/>
        <path d="M18 2c-7 6-6 18 0 25 6-7 7-19 0-25Z" fill="none" stroke-width="1.4"/>
        <path d="M18 28v8" stroke-width="4"/><path d="M18 28v8" stroke="currentColor"/>
        <rect x="13" y="35" width="10" height="7" rx="1.5"/>
    </g></svg>`;

function phase(speed, stale) {
    if (stale) return "stale";
    if (!Number.isFinite(speed) || speed === 0) return "neutral";
    return speed > 0 ? "up" : "down";
}

// Group contiguous segments by measured phase. Gaps never become interpolated positions.
function segments(row) {
    const paths = new Map();
    let previous, active, last;
    for (const [lat, lon, speed] of row.trail || []) {
        const point = coordinates(lat, lon);
        if (!point || !previous || Math.abs(previous[1] - lon) > 180) {
            active = null;
        } else {
            const color = phase(speed, row.stale);
            if (!active || color !== last) {
                active = [previous];
                if (!paths.has(color)) paths.set(color, []);
                paths.get(color).push(active);
                last = color;
            }
            active.push(point);
        }
        previous = point;
    }
    return paths;
}

export class SondeMap {
    constructor(view, showMap, refreshStations) {
        this.view = view;
        this.showMap = showMap;
        this.refreshStations = refreshStations;
        this.toggle = document.getElementById("sonde-layer");
        this.toggle.checked = false;
        this.toggle.disabled = !view.map;
        this.info = document.getElementById("sonde-info");
        // Leave space for the map provider attribution as the layout changes.
        new ResizeObserver(() => {
            this.info.style.setProperty("--credit-height", view.source.offsetHeight + "px");
        }).observe(view.source);
        this.entries = new Map();
        this.reports = new Set();
        this.arrange = () => {
            if (!this.entries.size || this.frame) return;
            this.frame = requestAnimationFrame(() => {
                this.frame = null;
                this.arrangeLabels();
            });
        };
        this.sizes = new ResizeObserver(this.arrange);
        this.sizes.observe(view.container);
        this.sizes.observe(this.info);
        this.sizes.observe(view.source);
        view.aprsToggle.addEventListener("change", this.arrange);
        view.map?.on("moveend zoomend", this.arrange);
        this.info.querySelector("button").addEventListener("click", () => this.dismiss());
        view.map?.on("click", () => this.dismiss());
    }

    get enabled() { return this.toggle.checked; }

    canShow(row) {
        return Boolean(this.view.map && coordinates(row.latitude, row.longitude));
    }

    represents(station) {
        return this.reports.has(station.key + "|" + station.positionReceivedAt);
    }

    // Measure first, then place the selected label and fit others around it.
    // Only the label moves. Geographic positions and Leaflet anchors stay intact.
    arrangeLabels() {
        const bounds = this.view.container.getBoundingClientRect();
        if (!bounds.width || !bounds.height) return;
        const visible = box => box.width && box.height && box.right > bounds.left && box.left < bounds.right &&
            box.bottom > bounds.top && box.top < bounds.bottom;
        const pins = [];
        for (const { marker } of this.entries.values()) {
            const node = marker.getElement();
            const box = node.getBoundingClientRect();
            if (!visible(box)) continue;
            const tag = node.querySelector(".sonde-tag");
            pins.push({ node, box, tag, size: tag.getBoundingClientRect(), selected: node.classList.contains("sonde-selected") });
        }
        const occupied = pins.map(pin => pin.box);
        const controls = [this.info, this.view.source, ...this.view.container.querySelectorAll(
            ".leaflet-control, .station-tooltip, .aprs-marker, .own-station-marker")];
        const obstacles = controls.map(node => node.getBoundingClientRect()).filter(visible);
        pins.sort((a, b) => Number(b.selected) - Number(a.selected));
        for (const { node, box, tag, size, selected } of pins) {
            const { width, height } = size;
            const mid = (box.height - height) / 2;
            const center = (box.width - width) / 2;
            const right = box.width + 2, left = -width - 2;
            const above = -height - 4, below = box.height + 4;
            const choices = [[right, mid], [left, mid], [center, above], [center, below],
                [right, above], [left, above], [right, below], [left, below]];
            let best, score = Infinity;
            for (const [x, y] of choices) {
                const l = box.left + x, r = l + width, t = box.top + y, b = t + height;
                const outside = l < bounds.left + 3 || r > bounds.right - 3 || t < bounds.top + 3 || b > bounds.bottom - 3;
                const hits = other => other !== box && l < other.right + 4 && r > other.left - 4 &&
                    t < other.bottom + 4 && b > other.top - 4;
                const cost = (outside ? 100 : 0) + (occupied.some(hits) ? 10 : 0) + (obstacles.some(hits) ? 1 : 0);
                if (cost < score) {
                    score = cost;
                    best = { x, y, left: l, right: r, top: t, bottom: b };
                }
                if (!score) break;
            }
            node.classList.toggle("crowded", score >= 10);
            tag.style.setProperty("--tag-x", best.x + "px");
            tag.style.setProperty("--tag-y", best.y + "px");
            if (selected || score < 10) occupied.push(best);
        }
    }

    update(rows, selected) {
        const { map, leaflet } = this.view;
        if (!map) return;
        const remaining = new Set(this.entries.keys());
        const reports = new Set();
        for (const row of rows) {
            if (!this.canShow(row)) continue;
            const id = row.id;
            remaining.delete(id);
            for (const [key, at] of Object.entries(row.aprsPositions || {})) reports.add(key + "|" + at);
            const point = [row.latitude, row.longitude];
            let entry = this.entries.get(id);
            if (!entry) {
                const icon = leaflet.divIcon({
                    className: "sonde-marker", iconSize: [36, 44], iconAnchor: [18, 22],
                    html: balloon + '<span class="sonde-tag"></span>',
                });
                const marker = leaflet.marker(point, { icon, autoPanOnFocus: false, zIndexOffset: 500 })
                    .on("click", () => {
                        if (this.view.panel.classList.contains("own-picking")) return;
                        this.openId = id;
                        this.onSelect(id);
                    }).addTo(map);
                entry = { marker, lines: new Map() };
                this.entries.set(id, entry);
                this.sizes.observe(marker.getElement().querySelector(".sonde-tag"));
            }
            const { marker, lines } = entry;
            if (!marker.getLatLng().equals(point)) marker.setLatLng(point);
            const html = marker.getElement();
            const state = phase(row.verticalSpeedMps, row.stale);
            const hint = ({ up: "↑ ", down: "↓ ", stale: t("sondes.stale") + " · " })[state] || "";
            const label = nameOf(row) + " · " + hint + measure(row.altitudeMeters, " m");
            html.dataset.sondeId = id;
            html.dataset.phase = state;
            html.classList.toggle("sonde-selected", id === selected);
            html.setAttribute("aria-label", label);
            html.setAttribute("aria-pressed", String(id === selected));
            html.querySelector(".sonde-tag").textContent = label;
            const trailKey = JSON.stringify([row.stale, row.trail]);
            if (entry.trailKey !== trailKey) {
                const paths = segments(row);
                for (const [color, line] of lines) {
                    if (paths.has(color)) continue;
                    line.remove();
                    lines.delete(color);
                }
                for (const [color, path] of paths) {
                    if (lines.has(color)) lines.get(color).setLatLngs(path);
                    else lines.set(color, leaflet.polyline(path, {
                        className: "sonde-trail trail-" + color, interactive: false, weight: 3.5,
                        opacity: .95, smoothFactor: 0,
                    }).addTo(map));
                }
                entry.trailKey = trailKey;
            }
        }
        for (const id of remaining) {
            const { marker, lines } = this.entries.get(id);
            this.sizes.unobserve(marker.getElement().querySelector(".sonde-tag"));
            marker.remove();
            for (const line of lines.values()) line.remove();
            this.entries.delete(id);
        }
        if (this.entries.has(this.openId) && this.entries.has(selected)) {
            this.showInfo(rows.find(row => row.id === selected));
        } else this.dismiss();
        if (reports.size !== this.reports.size || [...reports].some(key => !this.reports.has(key))) {
            this.reports = reports;
            this.refreshStations();
        }
        this.arrange();
    }

    center(id) {
        const marker = this.entries.get(id)?.marker;
        if (!marker) return;
        this.showMap();
        this.view.map.panTo(marker.getLatLng(), { animate: false });
    }

    dismiss() {
        this.openId = null;
        this.info.hidden = true;
    }

    showInfo(row) {
        this.openId = row.id;
        const point = this.view.map.latLngToContainerPoint(this.entries.get(row.id).marker.getLatLng());
        this.info.classList.toggle("sonde-info-bottom", point.y < this.view.map.getSize().y / 2);
        this.info.hidden = false;
        this.info.querySelector("h3").textContent = nameOf(row) + (row.stale ? " · " + t("sondes.stale") : "");
        const fields = this.info.querySelector("dl");
        fields.replaceChildren();
        for (const [label, value] of [
            ["sondes.type", row.sondeType],
            ["altitude", measure(row.altitudeMeters, " m")],
            ["weather.temperature", measure(row.temperatureCelsius, " °C")],
            ["speed", measure(row.horizontalSpeedMps, " m/s")],
            ["sondes.phase", motion(row.verticalSpeedMps)],
            ["sondes.frequency", measure(row.frequencyMhz, " MHz", "number")],
            ["sondes.source", sourcesOf(row)],
        ]) {
            for (const [tag, text] of [["dt", t(label)], ["dd", value || "—"]]) {
                const node = document.createElement(tag);
                node.textContent = text;
                if (tag === "dd" && label === "sondes.phase") {
                    node.className = row.verticalSpeedMps > 0 ? "sonde-up" : row.verticalSpeedMps < 0 ? "sonde-down" : "sonde-neutral";
                }
                fields.append(node);
            }
        }
    }
}
