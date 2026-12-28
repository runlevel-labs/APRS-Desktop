import { numeric, serverText, t } from "./i18n.js";
import { coordinates, positionAge, stationCoordinates, stationIcon, stationName } from "./station-format.js";

// This view only consumes map snapshots. The desktop controller owns settings and mutations.
export class MapView {
    constructor(onSelect, preferences) {
        this.onSelect = onSelect;
        this.preferences = preferences;
        this.panel = document.getElementById("map-panel");
        this.container = document.getElementById("map");
        this.message = document.getElementById("map-message");
        this.source = document.getElementById("map-source");
        this.attribution = document.getElementById("attribution");
        this.report = document.getElementById("map-report");
        this.areaButton = document.getElementById("show-area");
        this.aprsToggle = document.getElementById("aprs-layer");
        this.aprsToggle.checked = true;
        this.aprsToggle.disabled = !window.L;
        this.aprsToggle.addEventListener("change", () => {
            this.container.classList.toggle("hide-aprs", !this.aprsToggle.checked);
        });
        this.fullscreenButton = document.getElementById("fullscreen");
        this.markers = new Map();
        this.icons = new Map();
        this.selectedKey = null;
        this.initialized = false;
        this.configuredAreas = [];
        this.configuredAreaKey = "";
        this.areaPreview = null;
        this.areaSignature = "";
        this.providerSignature = "";
        this.stationSignature = "";
        this.tileLayer = null;
        this.radii = [];

        this.leaflet = window.L;
        if (this.leaflet) {
            this.map = this.leaflet.map(this.container, {
                attributionControl: false, minZoom: 1, maxZoom: 19, zoomAnimation: false, trackResize: false,
            });
            this.radiusLayers = this.leaflet.featureGroup().addTo(this.map);
            this.leaflet.control.scale({ imperial: false }).addTo(this.map);
            this.relabel();
            new ResizeObserver(() => {
                if (!this.initialized || this.panel.hidden) return;
                this.withoutSaving(() => {
                    const center = this.map.getCenter();
                    const zoom = this.map.getZoom();
                    this.map.invalidateSize({ pan: false });
                    this.map.setView(center, zoom, { reset: true });
                });
            }).observe(this.container);
        } else {
            this.showMessage("mapLibraryFailure");
        }

        this.areaButton.addEventListener("click", () => this.showArea());
        this.fullscreenButton.addEventListener("click", () => this.toggleFullscreen());
        document.addEventListener("fullscreenchange", () => this.syncFullscreen());
        document.addEventListener("keydown", (event) => {
            if (event.key === "Escape" && !event.defaultPrevented && this.panel.classList.contains("expanded")) {
                this.setExpanded(false);
                this.fullscreenButton.focus();
            }
        });
    }

    update(snapshot, now) {
        if (!this.map || (this.panel.hidden && !this.initialized)) return;
        const firstView = !this.initialized;
        const areas = snapshot.map.areas;
        const areaKey = JSON.stringify(areas.map(({ latitude, longitude, radiusKm }) => [latitude, longitude, radiusKm]));
        const areaChanged = this.configuredAreaKey !== areaKey;
        this.configuredAreas = areas;
        this.configuredAreaKey = areaKey;
        const saved = this.preferences.viewport;
        const view = saved && (saved.areaKey === areaKey || (!areas.length && saved.areaKey === undefined))
            ? saved : null;
        if (firstView) {
            this.map.setMaxZoom(snapshot.map.tiles?.maxZoom || 19);
            const point = view ? [view.latitude, view.longitude] : [51.15, 10.1];
            this.map.setView(point, Math.min(view?.zoom ?? 6, this.map.getMaxZoom()), { animate: false });
            this.initialized = true;
        }
        this.updateAreas(this.areaPreview ? [this.areaPreview] : areas);
        if (!this.areaPreview && (firstView ? !view : areaChanged)) {
            const center = snapshot.radiusKm && coordinates(Number(snapshot.latitude), Number(snapshot.longitude));
            const primary = center ? this.radiusLayers.getLayers()[0] : null;
            this.withoutSaving(() => this.showArea(primary));
        }
        this.withoutSaving(() => this.updateProvider(snapshot.map.tiles, snapshot.map.warning));
        if (firstView) this.map.on("moveend", () => this.saveViewport());
        const stations = JSON.stringify([Math.floor(now / 60000), snapshot.stations]);
        if (this.stationSignature !== stations) {
            this.stationSignature = stations;
            this.updateMarkers(snapshot.stations, now);
        }
    }

    saveViewport() {
        if (this.skipSave || this.areaPreview) return;
        const point = this.map.getCenter().wrap();
        const latitude = Math.max(-85.0511287798066, Math.min(85.0511287798066, point.lat));
        this.preferences.setViewport(latitude, point.lng, this.map.getZoom(), this.configuredAreaKey);
    }

    withoutSaving(action) {
        this.skipSave = true;
        try {
            action();
        } finally {
            this.skipSave = false;
        }
    }

    follow(point) {
        if (point && this.initialized) {
            this.withoutSaving(() => this.map.panTo(point, { animate: false }));
        }
    }

    updateProvider(provider, warning) {
        const signature = JSON.stringify([provider, warning]);
        if (this.providerSignature === signature) return;
        this.providerSignature = signature;
        this.provider = provider;
        this.tileLayer?.remove();
        this.tileLayer = null;
        this.source.hidden = !provider;
        this.attribution.hidden = !provider;
        this.report.hidden = !provider?.reportUrl;
        if (!provider) {
            this.showMessage(warning ? "" : "noBasemap", warning);
            return;
        }

        this.labelAttribution();
        this.attribution.href = provider.attributionUrl;
        if (provider.reportUrl) this.report.href = provider.reportUrl;
        this.map.setMaxZoom(provider.maxZoom);
        this.showMessage("basemapLoading");

        const layer = this.leaflet.tileLayer(provider.url, {
            maxZoom: provider.maxZoom,
            updateWhenIdle: true,
            updateWhenZooming: false,
            keepBuffer: 0,
            detectRetina: false,
            referrerPolicy: "strict-origin-when-cross-origin",
        });
        this.tileLayer = layer;
        let failed = false;
        layer.on("loading", () => { failed = false; });
        layer.on("tileerror", () => {
            failed = true;
            if (this.tileLayer === layer) this.showMessage("basemapFailure");
        });
        layer.on("load", () => {
            if (!failed && this.tileLayer === layer) this.showMessage("");
        });
        layer.addTo(this.map);
    }

    updateAreas(areas) {
        const signature = JSON.stringify(areas);
        if (signature === this.areaSignature) return;
        this.areaSignature = signature;
        this.radiusLayers.clearLayers();
        const radii = [];
        for (const area of areas) {
            const point = coordinates(area.latitude, area.longitude);
            if (!point || !Number.isFinite(area.radiusKm) || area.radiusKm <= 0 || area.radiusKm > 20000) continue;
            radii.push(area.radiusKm);
            this.leaflet.circle(point, {
                radius: area.radiusKm * 1000, color: "#087edd", weight: 2,
                fillColor: "#168ce3", fillOpacity: 0.14, interactive: false, className: "reception-radius",
            }).addTo(this.radiusLayers);
        }
        this.radii = radii;
        this.areaButton.disabled = radii.length === 0;
        this.labelArea();
    }

    previewArea(area) {
        if (!this.initialized) return;
        this.areaPreview = area;
        this.updateAreas(area ? [area] : this.configuredAreas);
        if (area) this.showArea();
    }

    finishAreaPreview() {
        this.areaPreview = null;
    }

    showArea(primary = null) {
        if (!this.map || this.areaButton.disabled) return;
        const layers = this.radiusLayers.getLayers();
        const circle = primary || (layers.length === 1 ? layers[0] : null);
        if (circle) {
            // Fit the extent symmetrically around the selected coordinates in Mercator pixels.
            const center = circle.getLatLng();
            const bounds = circle.getBounds();
            const origin = this.map.project(center, 0);
            const northWest = this.map.project(bounds.getNorthWest(), 0);
            const southEast = this.map.project(bounds.getSouthEast(), 0);
            const extent = this.leaflet.point(
                Math.max(origin.x - northWest.x, southEast.x - origin.x),
                Math.max(origin.y - northWest.y, southEast.y - origin.y),
            );
            const symmetric = this.leaflet.latLngBounds(
                this.map.unproject(origin.subtract(extent), 0), this.map.unproject(origin.add(extent), 0),
            );
            const zoom = this.map.getBoundsZoom(symmetric, false, [48, 48]);
            this.map.setView(center, Math.min(zoom, 12), { animate: false, reset: true });
            return;
        }
        const bounds = this.radiusLayers.getBounds();
        if (bounds.isValid()) this.map.fitBounds(bounds, { padding: [24, 24], maxZoom: 12, animate: false });
    }

    icon(kind) {
        if (!this.icons.has(kind)) {
            this.icons.set(kind, this.leaflet.icon({
                iconUrl: `/symbols/${kind}.svg`, iconSize: [40, 40], iconAnchor: [20, 20],
                className: "aprs-marker",
            }));
        }
        return this.icons.get(kind);
    }

    updateMarkers(stations, now) {
        const visible = new Set();
        for (const station of stations) {
            const point = stationCoordinates(station);
            if (!point) continue;
            const { key } = station;
            visible.add(key);
            const name = stationName(station);
            const kind = stationIcon(station);
            const opacity = positionAge(station, now).stale ? 0.55 : 1;
            const existing = this.markers.get(key);
            if (existing) {
                const current = existing.marker.getLatLng();
                if (current.lat !== point[0] || current.lng !== point[1]) existing.marker.setLatLng(point);
                if (existing.kind !== kind) {
                    existing.marker.setIcon(this.icon(kind));
                    existing.kind = kind;
                }
                if (existing.label.textContent !== name) existing.label.textContent = name;
                existing.marker.setOpacity(opacity);
                this.mark(existing.marker, name, key);
                continue;
            }
            const label = document.createElement("span");
            label.textContent = name;
            const marker = this.leaflet.marker(point, {
                icon: this.icon(kind), title: name, alt: name, autoPanOnFocus: false, opacity,
            }).on("click", () => this.onSelect(key)).addTo(this.map);
            this.bindLabel(marker, label, key);
            this.markers.set(key, { marker, kind, label });
            this.mark(marker, name, key);
        }
        for (const [key, { marker }] of this.markers) {
            if (visible.has(key)) continue;
            marker.remove();
            this.markers.delete(key);
        }
    }

    mark(marker, name, key) {
        const image = marker.getElement();
        image.dataset.stationKey = key;
        image.alt = name;
        image.title = name;
        image.setAttribute("aria-label", name);
        image.classList.toggle("is-selected", this.selectedKey === key);
    }

    select(key) {
        if (this.selectedKey === key) return;
        const before = this.markers.get(this.selectedKey)?.marker;
        before?.getElement().classList.remove("is-selected");
        if (!this.labelsVisible) before?.closeTooltip();
        this.selectedKey = key;
        const marker = this.markers.get(key)?.marker;
        marker?.getElement().classList.add("is-selected");
        marker?.openTooltip();
    }

    center(key) {
        const marker = this.markers.get(key)?.marker;
        if (marker) this.map.panTo(marker.getLatLng(), { animate: false });
    }

    setLabelsVisible(visible) {
        this.labelsVisible = visible;
        for (const [key, { marker, label }] of this.markers) this.bindLabel(marker, label, key);
    }

    bindLabel(marker, label, key) {
        marker.unbindTooltip().bindTooltip(label, {
            direction: "right", offset: [18, 0], className: "station-tooltip aprs-tooltip", opacity: 1,
            permanent: Boolean(this.labelsVisible),
        });
        if (this.labelsVisible || this.selectedKey === key) marker.openTooltip();
    }

    labelArea() {
        this.areaButton.textContent = this.radii.length === 1
            ? t("areaKm", { radius: numeric(this.radii[0]) }) : t("area");
    }

    labelAttribution() {
        const attribution = this.provider?.attribution;
        this.attribution.textContent = attribution === "© OpenStreetMap-Mitwirkende" &&
            this.provider.attributionUrl === "https://www.openstreetmap.org/copyright"
            ? t("osmAttribution") : (attribution ?? "");
    }

    relabel() {
        const zoomActions = this.container.querySelectorAll(".leaflet-control-zoom a");
        ["zoomIn", "zoomOut"].forEach((key, index) => {
            if (!zoomActions[index]) return;
            zoomActions[index].title = t(key);
            zoomActions[index].setAttribute("aria-label", t(key));
        });
        this.labelArea();
        this.labelAttribution();
        this.syncFullscreen();
        this.showMessage(this.messageKey ?? "mapLoading", this.providerWarning);
    }

    showMessage(key, warning) {
        this.messageKey = key;
        this.providerWarning = warning;
        const text = warning ? serverText(warning) : key ? t(key) : "";
        if (this.message.textContent !== text) this.message.textContent = text;
        this.message.hidden = !text;
    }

    async toggleFullscreen() {
        if (document.fullscreenElement === this.panel) {
            await document.exitFullscreen();
        } else if (this.panel.classList.contains("expanded")) {
            this.setExpanded(false);
        } else {
            try {
                if (!this.panel.requestFullscreen) this.setExpanded(true);
                else await this.panel.requestFullscreen();
            } catch {
                this.setExpanded(true);
            }
        }
    }

    setExpanded(active) {
        this.panel.classList.toggle("expanded", active);
        document.body.classList.toggle("map-expanded", active);
        this.syncFullscreen();
    }

    syncFullscreen() {
        const active = document.fullscreenElement === this.panel || this.panel.classList.contains("expanded");
        this.fullscreenButton.textContent = t(active ? "exitFullscreen" : "fullscreen");
        this.fullscreenButton.setAttribute("aria-pressed", String(active));
    }
}
