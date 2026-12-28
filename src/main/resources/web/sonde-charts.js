import { locale, t, time } from "./i18n.js";

const series = [
    ["altitudeMeters", "altitude", "m", "--measurement-text"],
    ["verticalSpeedMps", "sondes.vertical", "m/s", "--muted"],
    ["horizontalSpeedMps", "sondes.horizontal", "m/s", "--callsign-text"],
    ["temperatureCelsius", "weather.temperature", "°C", "--warning-text"],
    ["humidityPercent", "weather.humidity", "%", "--measurement-text"],
    ["pressureHpa", "weather.pressure", "hPa", "--blue"],
];

function element(parent, tag) {
    const node = parent.ownerDocument.createElement(tag);
    parent.append(node);
    return node;
}

// A constant series still needs a nonzero scale. Axis ticks are never observations.
function scale(values, key) {
    if (key === "humidityPercent") return [0, 25, 50, 75, 100];
    const low = Math.min(...values);
    const high = Math.max(...values);
    const raw = Math.max(.1, high === low ? Math.abs(low) / 100 : (high - low) / 3);
    const power = 10 ** Math.floor(Math.log10(raw));
    const step = ([1, 2, 5].find(n => n * power >= raw) ?? 10) * power;
    const ticks = [];
    const start = Math.floor(low / step) - (low === high ? 1 : 0);
    const end = Math.ceil(high / step) + (low === high ? 1 : 0);
    for (let i = start; i <= end; i++) ticks.push(Number((i * step).toPrecision(13)));
    return ticks;
}

class Plot {
    constructor(container, [key, title, unit, color]) {
        this.key = key;
        this.vertical = key === "verticalSpeedMps";
        this.color = color;
        this.title = title;
        this.unit = unit;
        const figure = element(container, "figure");
        figure.dataset.metric = key;
        const caption = element(figure, "figcaption");
        this.label = element(caption, "span");
        this.value = element(caption, "strong");
        this.canvas = element(figure, "canvas");
        this.canvas.setAttribute("role", "img");
        this.dot = element(figure, "span");
        this.dot.className = "sonde-cursor";
        this.tip = element(figure, "div");
        this.tip.className = "sonde-reading";
        this.dot.hidden = this.tip.hidden = true;
        this.canvas.addEventListener("pointermove", event => {
            this.pointer = event.offsetX;
            this.inspect();
        });
        this.canvas.addEventListener("pointerleave", () => {
            this.pointer = null;
            this.dot.hidden = this.tip.hidden = true;
        });
    }

    tone(value) {
        if (this.vertical && Number.isFinite(value)) {
            if (value > 0) return "--success-text";
            if (value < 0) return "--warning-text";
        }
        return this.color;
    }

    update(samples, format) {
        this.samples = samples;
        this.format = format;
        this.label.textContent = t(this.title);
        const latest = samples.at(-1)?.sample[this.key];
        this.canvas.parentElement.style.setProperty("--series", "var(" + this.tone(latest) + ")");
        this.value.textContent = (Number.isFinite(latest) ? format.format(latest) : "—") + " " + this.unit;
        this.draw();
    }

    draw() {
        const canvas = this.canvas;
        const win = canvas.ownerDocument.defaultView;
        const width = canvas.clientWidth, height = canvas.clientHeight;
        if (!width || !height || !win) return;
        const style = win.getComputedStyle(canvas);
        const ratio = win.devicePixelRatio || 1;
        canvas.width = Math.round(width * ratio);
        canvas.height = Math.round(height * ratio);
        const ctx = canvas.getContext("2d");
        ctx.scale(canvas.width / width, canvas.height / height);
        ctx.font = style.fontSize + " " + style.fontFamily;
        ctx.fillStyle = style.color;
        ctx.textBaseline = "middle";
        const values = this.samples.map(p => p.sample[this.key]).filter(Number.isFinite);
        const description = values.length ? this.value.textContent : t("sondes.noSeries");
        canvas.setAttribute("aria-label", this.label.textContent + " · " + description);
        this.points = [];
        this.dot.hidden = this.tip.hidden = true;
        if (!values.length) {
            ctx.textAlign = "center";
            ctx.fillText(description, width / 2, height / 2);
            return;
        }

        const ticks = scale(values, this.key);
        const labels = ticks.map(v => this.format.format(v));
        const font = parseFloat(style.fontSize);
        const left = Math.max(...labels.map(s => ctx.measureText(s).width)) + 9;
        const right = width - 5, top = font * .65, bottom = height - 2 * font;
        const start = this.samples[0].stamp, end = this.samples.at(-1).stamp;
        const x = stamp => start === end ? (left + right) / 2 :
            left + (stamp - start) / (end - start) * (right - left);
        const y = value => bottom - (value - ticks[0]) / (ticks.at(-1) - ticks[0]) * (bottom - top);
        ctx.strokeStyle = style.getPropertyValue("--border").trim();
        ctx.beginPath();
        ctx.textAlign = "right";
        ticks.forEach((v, i) => {
            ctx.moveTo(left, y(v));
            ctx.lineTo(right, y(v));
            ctx.fillText(labels[i], left - 7, y(v));
        });
        const fine = end - start < 4000 && start !== end;
        const clock = stamp => time(stamp) + (fine ? "." + String(stamp % 1000).padStart(3, "0") : "");
        const intervals = start === end ? 0 : Math.max(1, Math.min(4,
            Math.floor((right - left) / (1.5 * ctx.measureText(clock(start)).width + font * .7))));
        for (let i = 0; i <= intervals; i++) {
            const stamp = intervals ? start + Math.round((end - start) * i / intervals) : start;
            const tx = x(stamp);
            ctx.moveTo(tx, top);
            ctx.lineTo(tx, bottom);
            ctx.textAlign = !intervals ? "center" : i === 0 ? "left" : i === intervals ? "right" : "center";
            ctx.fillText(clock(stamp), tx, height - font * .65);
        }
        ctx.stroke();

        const color = value => style.getPropertyValue(this.tone(value)).trim();
        ctx.strokeStyle = color(values[0]);
        if (this.vertical && ticks[0] <= 0 && ticks.at(-1) >= 0) {
            // Change colour at the zero axis without inserting any new measurement.
            const zero = y(0);
            const gradient = ctx.createLinearGradient(0, zero - 1.5, 0, zero + 1.5);
            gradient.addColorStop(0, color(1));
            gradient.addColorStop(.1, color(0));
            gradient.addColorStop(.9, color(0));
            gradient.addColorStop(1, color(-1));
            ctx.strokeStyle = gradient;
        }
        ctx.lineWidth = 1.8;
        ctx.lineJoin = "round";
        ctx.beginPath();
        let connected = false;
        for (const { sample, stamp } of this.samples) {
            const value = sample[this.key];
            const px = x(stamp);
            this.points.push({ px, py: Number.isFinite(value) ? y(value) : null, value, sample, stamp });
            if (!Number.isFinite(value)) {
                connected = false;
                continue;
            }
            if (connected) ctx.lineTo(px, y(value));
            else ctx.moveTo(px, y(value));
            connected = true;
        }
        ctx.stroke();
        const radius = this.samples.length > 50 ? 1.5 : 2.6;
        for (const { px, value } of this.points) {
            if (!Number.isFinite(value)) continue;
            ctx.fillStyle = color(value);
            ctx.beginPath();
            ctx.arc(px, y(value), radius, 0, 2 * Math.PI);
            ctx.fill();
        }
        this.inspect();
    }

    inspect() {
        this.dot.hidden = this.tip.hidden = true;
        if (this.pointer == null || !this.points.length) return;
        // Include missing samples in hit testing so a gap never borrows a neighbour's value.
        const distance = p => Math.abs(this.pointer - p.px);
        const point = this.points.reduce((best, p) => distance(p) < distance(best) ? p : best);
        if (distance(point) > 16 || !Number.isFinite(point.value)) return;
        const kind = point.sample.measuredAt ? "sondes.measured" : "sondes.receptionTime";
        const tone = "var(" + this.tone(point.value) + ")";
        this.dot.style.setProperty("--series", tone);
        this.tip.style.setProperty("--series", tone);
        this.tip.textContent = this.format.format(point.value) + " " + this.unit + "\n" +
            t(kind) + "\n" + time(point.stamp, true);
        this.dot.hidden = this.tip.hidden = false;
        this.dot.style.left = this.canvas.offsetLeft + point.px + "px";
        this.dot.style.top = this.canvas.offsetTop + point.py + "px";
        const width = this.canvas.clientWidth;
        const left = point.px < width / 2 ? width - this.tip.offsetWidth : 0;
        this.tip.style.left = this.canvas.offsetLeft + left + "px";
        this.tip.style.top = this.canvas.offsetTop + "px";
    }
}

export class SondeCharts {
    constructor(panel) {
        this.panel = panel;
    }

    clear() {
        this.resize?.disconnect();
        this.resize = null;
        this.plots = null;
        this.panel.replaceChildren();
    }

    show(history) {
        if (!Array.isArray(history)) {
            this.clear();
            this.panel.textContent = t("loading");
            return;
        }
        if (!this.plots) {
            this.panel.replaceChildren();
            this.plots = series.map(def => new Plot(this.panel, def));
            const win = this.panel.ownerDocument.defaultView;
            this.resize = new win.ResizeObserver(entries => {
                for (const entry of entries) this.plots?.find(p => p.canvas === entry.target)?.draw();
            });
            for (const plot of this.plots) this.resize.observe(plot.canvas);
        }
        const samples = history.map(sample => ({
            sample, stamp: Date.parse(sample.measuredAt ?? sample.receivedAt),
        })).filter(p => Number.isFinite(p.stamp));
        const format = new Intl.NumberFormat(locale, { maximumFractionDigits: 1, signDisplay: "negative" });
        for (const plot of this.plots) plot.update(samples, format);
    }
}
