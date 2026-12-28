import { errorText, locale, t } from "./i18n.js";
import { mercatorLimit } from "./station-format.js";

const decimal = /^[+-]?(?:[0-9]{1,3}(?:[.,][0-9]{1,12})?|[.,][0-9]{1,12})$/;
const byId = (id) => document.getElementById(id);

function coordinate(value, maximum) {
    const text = typeof value === "string" ? value.trim() : "";
    if (!decimal.test(text)) return null;
    const number = Number(text.replace(",", "."));
    return Math.abs(number) <= maximum ? number : null;
}

function position(settings) {
    const latitude = coordinate(settings?.latitude, 90);
    const longitude = coordinate(settings?.longitude, 180);
    return latitude === null || longitude === null ? null : [latitude, longitude];
}

function display(value) {
    return locale === "de-DE" ? value.replace(".", ",") : value;
}

function element(tag, value) {
    const node = document.createElement(tag);
    if (value) node.textContent = value;
    return node;
}

function show(node, value) {
    node.textContent = value;
    node.hidden = !value;
}

export class OwnStationView {
    constructor(view, actions) {
        this.view = view;
        this.map = view.map;
        this.leaflet = view.leaflet;
        this.actions = actions;
        this.region = byId("own-station-settings");
        this.toggle = byId("own-settings-toggle");
        this.fields = byId("own-station-fields");
        this.form = byId("own-station-form");
        this.visible = byId("own-station-visible");
        this.latitude = byId("own-latitude");
        this.longitude = byId("own-longitude");
        this.symbol = byId("own-symbol");
        this.comment = byId("own-comment");
        this.callsignOutput = byId("own-station-callsign");
        this.copyButton = byId("own-copy-reception");
        this.pickButton = byId("own-pick-start");
        this.centerButton = byId("own-center");
        this.picker = byId("own-picker");
        this.pickPoint = byId("own-picker-point");
        this.confirm = byId("own-pick-confirm");
        this.cancel = byId("own-pick-cancel");

        this.toggle.addEventListener("click", () => this.expand(this.region.hidden));

        this.form.addEventListener("submit", (event) => {
            event.preventDefault();
            this.save(this.draft());
        });
        this.form.addEventListener("input", (event) => {
            event.target.removeAttribute("aria-invalid");
            event.target.removeAttribute("aria-errormessage");
            this.feedback();
        });
        this.copyButton.addEventListener("click", () => {
            if (!position(this.reception)) return;
            this.setCoordinates(this.reception);
            this.feedback("own.copied");
            this.latitude.focus();
        });
        this.pickButton.addEventListener("click", () => this.beginPick());
        this.confirm.addEventListener("click", () => {
            if (!this.selectedPoint) return;
            const point = this.selectedPoint;
            this.endPick();
            this.open();
            this.setCoordinates(point);
            this.save(this.draft());
        });
        this.cancel.addEventListener("click", () => this.cancelPick());
        byId("own-reset").addEventListener("click", () => this.save(null));
        this.centerButton.addEventListener("click", () => this.center());

        this.map?.on("click", ({ latlng }) => this.preview(latlng));
        view.container.addEventListener("keydown", (event) => {
            if (this.selecting && event.key === "Enter" && event.target === view.container) {
                event.preventDefault();
                this.preview(this.map.getCenter());
                this.confirm.focus();
            }
        });
        document.addEventListener("keydown", (event) => {
            if (this.selecting && event.key === "Escape" && !event.defaultPrevented) {
                event.preventDefault();
                this.cancelPick();
            }
        }, true);
    }

    update(saved, callsign, reception, ready) {
        this.callsign = callsign;
        this.callsignOutput.textContent = callsign || "–";
        this.reception = reception;
        this.updateSaved(saved);
        this.setReady(ready);
        this.renderMarker();
    }

    updateSaved(saved, force = false) {
        const signature = JSON.stringify(saved ?? null);
        if (!force && signature === this.savedSignature) return;
        this.savedSignature = signature;
        this.saved = saved;
        this.visible.checked = saved?.visible === true;
        this.setCoordinates(saved);
        this.symbol.value = saved?.symbol ?? "station";
        this.comment.value = saved?.comment ?? "";
    }

    setCoordinates(value) {
        this.latitude.value = display(value?.latitude ?? "");
        this.longitude.value = display(value?.longitude ?? "");
        this.latitude.removeAttribute("aria-invalid");
        this.longitude.removeAttribute("aria-invalid");
        this.latitude.removeAttribute("aria-errormessage");
        this.longitude.removeAttribute("aria-errormessage");
    }

    draft() {
        return { visible: this.visible.checked, latitude: this.latitude.value, longitude: this.longitude.value,
            symbol: this.symbol.value, comment: this.comment.value };
    }

    sync() {
        this.fields.disabled = !this.ready || Boolean(this.saving);
        this.copyButton.disabled = !position(this.reception);
        this.pickButton.disabled = !this.view.initialized;
    }

    setReady(ready) {
        this.ready = ready;
        this.sync();
    }

    feedback(key, error) {
        this.feedbackKey = key;
        this.error = error;
        show(byId("own-feedback"), key ? t(key) : "");
        show(byId("own-error"), errorText(error));
    }

    async save(draft) {
        if (!this.ready || this.saving) return;
        this.feedback();
        for (const [field, maximum, key] of [[this.latitude, 90, "own.invalidLatitude"], [this.longitude, 180, "own.invalidLongitude"]]) {
            if (draft && coordinate(field.value, maximum) === null) {
                field.setAttribute("aria-invalid", "true");
                field.setAttribute("aria-errormessage", "own-error");
                this.feedback(undefined, { labelKey: key });
                field.focus();
                return;
            }
        }
        const focused = document.activeElement;
        this.saving = true;
        this.sync();
        try {
            const saved = await this.actions.save(draft);
            this.updateSaved(saved, true);
            this.renderMarker();
            this.feedback(draft ? "own.saved" : "own.cleared");
        } catch (failure) {
            this.feedback(undefined, failure);
        } finally {
            this.saving = false;
            this.sync();
            if (document.activeElement === document.body && this.form.contains(focused)) focused.focus();
        }
    }

    open() {
        this.actions.showSettings();
        this.expand(true);
        this.latitude.focus();
    }

    expand(visible) {
        this.region.hidden = !visible;
        this.toggle.setAttribute("aria-expanded", String(visible));
    }

    beginPick() {
        if (!this.view.initialized) return;
        this.actions.showMap();
        this.marker?.closePopup();
        this.selecting = true;
        this.view.panel.classList.add("own-picking");
        this.picker.hidden = false;
        this.confirm.disabled = true;
        this.view.container.focus({ preventScroll: true });
    }

    preview(latlng) {
        if (!this.selecting) return;
        const point = latlng.wrap();
        const latitude = Math.max(-90, Math.min(90, point.lat)).toFixed(7);
        const longitude = point.lng.toFixed(7);
        this.selectedPoint = { latitude, longitude };
        const projected = [Math.max(-mercatorLimit, Math.min(mercatorLimit, point.lat)), point.lng];
        if (this.previewMarker) this.previewMarker.setLatLng(projected);
        else this.previewMarker = this.leaflet.circleMarker(projected, {
            pane: "tooltipPane", radius: 11, color: "#68e6d5", fillOpacity: .38, weight: 3, interactive: false,
        }).addTo(this.map);
        show(this.pickPoint, `${display(latitude)} / ${display(longitude)}`);
        this.confirm.disabled = false;
    }

    endPick() {
        this.selecting = false;
        this.view.panel.classList.remove("own-picking");
        this.picker.hidden = true;
        this.previewMarker?.remove();
        this.previewMarker = null;
        this.selectedPoint = null;
        show(this.pickPoint, "");
    }

    cancelPick() {
        this.endPick();
        this.open();
        this.pickButton.focus();
    }

    renderMarker() {
        const saved = this.saved;
        const point = this.view.initialized && saved?.visible ? position(saved) : null;
        this.centerButton.hidden = !point;
        this.centerButton.disabled = !point;
        if (!point) {
            this.marker?.remove();
            this.marker = null;
            this.markerSignature = null;
            return;
        }
        const signature = JSON.stringify([saved, this.callsign, this.view.labelsVisible, locale]);
        if (this.markerSignature === signature) return;
        this.markerSignature = signature;
        const [latitude, longitude] = point;
        const projected = [Math.max(-mercatorLimit, Math.min(mercatorLimit, latitude)), longitude];
        if (!this.marker) {
            this.marker = this.leaflet.marker(projected, {
                icon: this.icon(), zIndexOffset: 500, autoPanOnFocus: false,
            }).bindPopup(this.popup(), { className: "own-station-popup", maxWidth: 250 }).addTo(this.map);
        } else {
            this.marker.setLatLng(projected);
            if (this.markerSymbol !== saved.symbol) this.marker.setIcon(this.icon());
            this.marker.setPopupContent(this.popup());
        }
        const marker = this.marker.getElement();
        const name = this.callsign ? `${this.callsign} · ${t("own.local")}` : t("own.local");
        marker.setAttribute("aria-label", name);
        marker.title = name;
        const tooltip = this.marker.getTooltip();
        if (this.view.labelsVisible && this.callsign) {
            if (tooltip) tooltip.getContent().textContent = this.callsign;
            else this.marker.bindTooltip(element("span", this.callsign), {
                permanent: true, direction: "right", offset: [21, 0], className: "station-tooltip own-station-tooltip",
            }).openTooltip();
        } else if (tooltip) this.marker.unbindTooltip();
    }

    icon() {
        this.markerSymbol = this.saved.symbol;
        const image = element("img");
        image.src = `/symbols/${this.markerSymbol}.svg`;
        image.alt = "";
        return this.leaflet.divIcon({ html: image, className: "own-station-marker", iconSize: [42, 42], iconAnchor: [21, 21] });
    }

    popup() {
        const details = element("section");
        details.append(element("h3", this.callsign || t("own.title")), element("p", t("own.local")),
            element("p", t("own.symbol." + this.saved.symbol)),
            element("p", `${display(this.saved.latitude)} / ${display(this.saved.longitude)}`));
        if (this.saved.comment) details.append(element("p", this.saved.comment));
        for (const [label, action] of [["own.centerPopup", () => this.center()], ["own.edit", () => {
            this.marker.closePopup();
            this.open();
        }]]) {
            const button = element("button", t(label));
            button.type = "button";
            button.addEventListener("click", action);
            details.append(button);
        }
        return details;
    }

    center() {
        if (!this.marker) return;
        this.actions.stopFollowing();
        this.map.panTo(this.marker.getLatLng(), { animate: false });
    }

    relabel() {
        if (this.saved && this.latitude.value.replace(",", ".") === this.saved.latitude &&
            this.longitude.value.replace(",", ".") === this.saved.longitude) this.setCoordinates(this.saved);
        this.feedback(this.feedbackKey, this.error);
        this.renderMarker();
    }
}
