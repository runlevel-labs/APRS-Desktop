import { coordinates, stationCoordinates } from "./station-format.js";

const storageKey = "aprs-desktop.map-preferences.v1";

export function favoriteKey(value) {
    const match = /^([A-Z0-9]{1,6})(?:-([A-Z0-9]{1,2}))?$/.exec(value.trim().toUpperCase());
    if (!match) return null;
    return `station:${match[1]}${match[2] && match[2] !== "0" ? `-${match[2]}` : ""}`;
}

export class MapPreferences {
    constructor(onFailure) {
        this.onFailure = onFailure;
        this.favorites = new Set();
        this.viewport = null;
        try {
            const saved = JSON.parse(window.localStorage.getItem(storageKey));
            const view = saved?.viewport;
            if (view && coordinates(view.latitude, view.longitude) && Number.isInteger(view.zoom) &&
                view.zoom >= 1 && view.zoom <= 19) this.viewport = view;
            if (Array.isArray(saved?.favorites)) {
                for (const key of saved.favorites) {
                    if (typeof key === "string" && key.startsWith("station:") && favoriteKey(key.slice(8)) === key) {
                        this.favorites.add(key);
                    }
                }
            }
        } catch {
            this.onFailure();
        }
    }

    toggle(key) {
        if (this.favorites.has(key)) this.favorites.delete(key);
        else this.favorites.add(key);
        this.save();
    }

    setViewport(latitude, longitude, zoom, areaKey) {
        if (!coordinates(latitude, longitude) || !Number.isInteger(zoom)) return;
        const old = this.viewport;
        if (old?.latitude === latitude && old.longitude === longitude && old.zoom === zoom && old.areaKey === areaKey) return;
        this.viewport = { latitude, longitude, zoom, areaKey };
        this.save();
    }

    save() {
        try {
            window.localStorage.setItem(storageKey, JSON.stringify({
                viewport: this.viewport, favorites: [...this.favorites],
            }));
        } catch {
            this.onFailure();
        }
    }
}

export class StationFollow {
    lastPosition = null;

    get key() {
        return this.lastPosition?.key;
    }

    start(station) {
        const point = station?.key.startsWith("station:") && stationCoordinates(station);
        if (!point) return null;
        this.lastPosition = station;
        return point;
    }

    stop() {
        this.lastPosition = null;
    }

    update(stations) {
        if (!this.lastPosition) return { stations, point: null };
        const previous = this.lastPosition;
        const current = stations.find((station) => station.key === previous.key);
        const point = current && stationCoordinates(current);
        if (point && Date.parse(current.positionReceivedAt) >= Date.parse(previous.positionReceivedAt)) {
            this.lastPosition = current;
            return { stations, point: current.positionReceivedAt !== previous.positionReceivedAt ? point : null };
        }
        const retained = { ...previous, retainedPosition: true };
        if (current) {
            retained.receivedAt = current.receivedAt;
            retained.comment = current.comment;
            retained.weather = current.weather;
        }
        return {
            stations: current ? stations.map((station) => station === current ? retained : station) : [...stations, retained],
            point: null,
        };
    }
}
