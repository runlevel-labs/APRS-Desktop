import { numeric, t } from "./i18n.js";

// APRS primary and alternate symbols have different meanings.
const symbolKinds = {
    "/": { vehicle: "*<=>FRUVabfjkuv", aircraft: "'^gX", weather: "_W", digipeater: "#", boat: "CsY" },
    "\\": { vehicle: ">kuv", aircraft: "^", weather: "_W", digipeater: "#", boat: "s" },
};

export const stationCategories = ["vehicle", "aircraft", "weather", "digipeater", "boat", "object", "item", "station"];

export function address(station) {
    return station.ssid ? `${station.callsign}-${station.ssid}` : station.callsign;
}

export function stationName(station) {
    return station.name || address(station);
}

export function unit(value, suffix) {
    return Number.isFinite(value) ? `${numeric(value, "measurement")}${suffix}` : "–";
}

export function stationKind(station) {
    const key = "type." + station.type;
    const translation = t(key);
    const type = translation === key ? t("type.other") : translation;
    return station.name ? `${type} · ${address(station)}` : type;
}

export function stationIcon(station) {
    if (station.type === "OBJECT") return "object";
    if (station.type === "ITEM") return "item";
    if (station.type === "WEATHER" || (station.weather && !station.symbol)) return "weather";
    const table = symbolKinds[station.symbolTable];
    if (!table || !station.symbol) return "station";
    return Object.keys(table).find((kind) => table[kind].includes(station.symbol)) || "station";
}

export function positionAge(station, now) {
    return reportAge(station.positionReceivedAt, now);
}

export function reportAge(receivedAt, now) {
    const elapsed = now - Date.parse(receivedAt);
    if (!Number.isFinite(elapsed)) return { label: "–", stale: false };
    const minutes = Math.max(0, Math.floor(elapsed / 60000));
    const [key, count] = minutes < 1 ? ["ageNow", 0] : minutes < 60 ? ["ageMinutes", minutes] :
        minutes < 1440 ? ["ageHours", Math.floor(minutes / 60)] : ["ageDays", Math.floor(minutes / 1440)];
    const label = t(key, { count: numeric(count) });
    return { label, stale: minutes >= 30 };
}

export const mercatorLimit = 85.0511287798066;

export function coordinates(latitude, longitude) {
    if (!Number.isFinite(latitude) || !Number.isFinite(longitude) ||
        Math.abs(latitude) > mercatorLimit || Math.abs(longitude) > 180) return null;
    return [latitude, longitude];
}

export function stationCoordinates(station) {
    if (station.mappable !== true || station.ambiguousDigits !== 0 || !station.positionReceivedAt) return null;
    return coordinates(station.latitude, station.longitude);
}

export function distanceKm(station, origin) {
    const point = stationCoordinates(station);
    if (!origin || !point) return null;
    const radians = (degrees) => degrees * Math.PI / 180;
    const [latitude, longitude] = point;
    const latDelta = radians(latitude - origin[0]);
    const lonDelta = radians(longitude - origin[1]);
    const a = Math.sin(latDelta / 2) ** 2 +
        Math.cos(radians(origin[0])) * Math.cos(radians(latitude)) * Math.sin(lonDelta / 2) ** 2;
    return 6371.0088 * 2 * Math.asin(Math.sqrt(Math.min(1, a)));
}
