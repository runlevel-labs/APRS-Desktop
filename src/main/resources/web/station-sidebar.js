import { address, distanceKm, positionAge, stationCoordinates, stationIcon, stationKind, stationName, unit } from "./station-format.js";
import { StationDetails } from "./station-details.js";
import { favoriteKey } from "./map-preferences.js";
import { locale, numeric, t, time } from "./i18n.js";

export class StationSidebar {
    constructor(onSelect, onCenter, onFollow, onFavorite, favorites) {
        this.onSelect = onSelect;
        this.favorites = favorites;
        this.list = document.getElementById("stations");
        this.search = document.getElementById("station-search");
        this.count = document.getElementById("station-count");
        this.empty = document.getElementById("stations-empty");
        this.detail = document.getElementById("station-detail");
        this.detailEmpty = document.getElementById("station-detail-empty");
        this.fullDetails = new StationDetails();
        this.selectedIcon = document.getElementById("selected-icon");
        this.selectedName = document.getElementById("selected-name");
        this.selectedKind = document.getElementById("selected-kind");
        this.centerButton = document.getElementById("center-station");
        this.followButton = document.getElementById("follow-station");
        this.favoriteButton = document.getElementById("favorite-station");
        this.favoriteSearch = document.getElementById("favorite-search");
        this.rows = new Map();
        this.stations = new Map();
        this.selected = null;
        this.stationSignature = "";
        this.detailSignature = "";
        this.search.addEventListener("input", () => this.renderList());
        this.centerButton.addEventListener("click", () => onCenter(this.selected));
        this.followButton.addEventListener("click", () => onFollow(this.stations.get(this.selected)));
        this.favoriteButton.addEventListener("click", () => onFavorite(this.selected));
        this.favoriteSearch.addEventListener("click", () => {
            const key = favoriteKey(this.search.value);
            if (!key || this.favorites.has(key)) return;
            this.search.value = key.slice(8);
            onFavorite(key);
            this.onSelect(key);
            this.rows.get(key)?.button.focus();
        });
    }

    update(stations, followKey, now, origin) {
        this.origin = origin;
        this.now = now;
        this.followKey = followKey;
        const signature = JSON.stringify([Math.floor(now / 60000), stations, followKey, origin, locale]);
        if (signature === this.stationSignature) {
            this.updateFullDetails();
            return;
        }
        this.stationSignature = signature;
        this.stations = new Map(stations.map((station) => [station.key, station]));
        if (this.selected && !this.stations.has(this.selected)) this.onSelect(null);
        this.renderList();
        this.renderDetails();
    }

    select(key) {
        this.rows.get(this.selected)?.button.setAttribute("aria-pressed", "false");
        this.selected = key;
        this.rows.get(key)?.button.setAttribute("aria-pressed", "true");
        this.renderDetails();
    }

    showFavorites(only) {
        this.favoriteOnly = only;
        this.renderList();
    }

    renderList() {
        const search = this.search.value.trim().toLocaleUpperCase(locale);
        const visible = new Set();
        const focused = document.activeElement?.dataset.stationKey;
        let next = this.list.firstElementChild;
        for (const [key, station] of this.stations) {
            const text = `${address(station)} ${station.name || ""}`.toLocaleUpperCase(locale);
            if ((this.favoriteOnly && !station.favorite) || (search && !text.includes(search))) continue;
            visible.add(key);
            const row = this.rows.get(key) || this.createRow(key);
            const icon = `/symbols/${stationIcon(station)}.svg`;
            if (row.image.getAttribute("src") !== icon) row.image.src = icon;
            setText(row.name, stationName(station));
            const age = positionAge(station, this.now);
            setText(row.kind, station.favorite ? t("favoriteKind", { kind: stationKind(station) }) : stationKind(station));
            row.button.classList.toggle("is-favorite", station.favorite === true);
            row.button.classList.toggle("is-stale", age.stale);
            row.time.dateTime = station.positionReceivedAt || station.receivedAt || "";
            row.time.title = t(station.positionReceivedAt ? "positionAge" : "lastReceipt");
            setText(row.time, station.positionReceivedAt ? age.label : time(station.receivedAt));
            const distance = distanceKm(station, this.origin);
            row.distance.title = t("distance");
            setText(row.distance, distance === null ? "" : unit(distance, " km"));
            row.button.setAttribute("aria-pressed", String(this.selected === key));
            if (row.root !== next) this.list.insertBefore(row.root, next);
            next = row.root.nextElementSibling;
        }
        for (const [key, row] of this.rows) {
            if (visible.has(key)) continue;
            row.root.remove();
            this.rows.delete(key);
        }
        if (focused && document.activeElement === document.body) {
            this.rows.get(focused)?.button.focus({ preventScroll: true });
        }
        const total = (this.favoriteOnly ? [...this.stations.values()].filter((station) => station.favorite).length : this.stations.size);
        setText(this.count, search ? t("entriesMatched", { count: numeric(visible.size), total: numeric(total) })
            : t(total === 1 ? "entrySingle" : "entryMultiple", { count: numeric(total) }));
        this.empty.hidden = visible.size > 0;
        setText(this.empty, t(search ? "noMatchingStations" : this.favoriteOnly ? "favoritesEmpty" : "stationsEmpty"));
        const key = visible.size === 0 && favoriteKey(search);
        this.favoriteSearch.hidden = !key || this.favorites.has(key);
        if (!this.favoriteSearch.hidden) setText(this.favoriteSearch, t("saveCallsign", { name: key.slice(8) }));
    }

    createRow(key) {
        const root = document.createElement("li");
        const button = document.createElement("button");
        button.type = "button";
        button.className = "station-row";
        button.dataset.stationKey = key;
        button.addEventListener("click", () => this.onSelect(key, true));
        const image = document.createElement("img");
        image.alt = "";
        const text = document.createElement("span");
        const name = document.createElement("span");
        name.className = "station-row-name";
        const kind = document.createElement("span");
        kind.className = "station-row-kind";
        text.append(name, kind);
        const time = document.createElement("time");
        time.className = "station-row-time";
        const distance = document.createElement("small");
        const meta = document.createElement("span");
        meta.className = "station-row-meta";
        meta.append(time, distance);
        button.append(image, text, meta);
        root.append(button);
        const row = { root, button, image, name, kind, time, distance };
        this.rows.set(key, row);
        return row;
    }

    renderDetails() {
        const station = this.stations.get(this.selected);
        this.updateFullDetails();
        const signature = JSON.stringify([Math.floor(this.now / 60000), station, this.followKey, this.origin, locale]);
        if (signature === this.detailSignature) return;
        this.detailSignature = signature;
        this.detail.hidden = !station;
        this.detailEmpty.hidden = Boolean(station);
        if (!station) return;

        const icon = `/symbols/${stationIcon(station)}.svg`;
        if (this.selectedIcon.getAttribute("src") !== icon) this.selectedIcon.src = icon;
        setText(this.selectedName, stationName(station));
        const distance = distanceKm(station, this.origin);
        const kind = stationKind(station);
        setText(this.selectedKind, distance === null ? kind : `${kind} · ${unit(distance, " km")}`);
        this.centerButton.disabled = !stationCoordinates(station);
        const isStation = station.key.startsWith("station:");
        this.followButton.hidden = !isStation || !stationCoordinates(station);
        const following = this.followKey === station.key;
        labelAction(this.followButton, following ? "stopShort" : "followShort", following ? "stopFollow" : "followStation");
        this.favoriteButton.hidden = !isStation;
        labelAction(this.favoriteButton, station.favorite ? "removeFavoriteShort" : "addFavoriteShort",
            station.favorite ? "removeFavorite" : "addFavorite");
    }

    updateFullDetails() {
        const station = this.stations.get(this.selected);
        this.fullDetails.update(station, this.now, station ? distanceKm(station, this.origin) : null);
    }
}

function labelAction(button, shortLabel, label) {
    setText(button, t(shortLabel));
    button.title = t(label);
    button.setAttribute("aria-label", t(label));
}

function setText(node, value) {
    if (node.textContent !== value) node.textContent = value;
}
