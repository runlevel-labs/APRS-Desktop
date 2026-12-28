import { locale, numeric, t, time } from "./i18n.js";
import { address, positionAge, reportAge, stationIcon, stationKind, stationName, unit } from "./station-format.js";

const compassDirections = [
    "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW",
];

export class StationDetails {
    constructor() {
        this.empty = document.getElementById("station-details-empty");
        this.body = document.getElementById("station-details-body");
        this.identity = document.getElementById("details-identity");
        this.name = document.getElementById("details-name");
        this.icon = document.getElementById("details-icon");
        this.information = document.getElementById("station-properties");
        this.motion = document.getElementById("motion-properties");
        this.weatherSection = document.getElementById("station-weather");
        this.weather = document.getElementById("weather-properties");
    }

    update(station, now, distance) {
        const packetAge = reportAge(station?.receivedAt, now).label;
        const weatherAge = reportAge(station?.weather?.receivedAt, now).label;
        const position = station && positionAge(station, now).label;
        const signature = JSON.stringify([station, packetAge, weatherAge, position, distance, locale]);
        if (signature === this.signature) return;
        this.signature = signature;
        if (this.stationKey !== station?.key) {
            this.stationKey = station?.key;
            this.body.scrollTop = 0;
        }
        this.empty.hidden = Boolean(station);
        this.body.hidden = !station;
        this.identity.hidden = !station;
        const recipient = station && address(station);
        this.weatherSection.hidden = !station?.weather;
        if (!station) return;

        const kind = stationIcon(station);
        const icon = `/symbols/${kind}.svg`;
        if (this.icon.getAttribute("src") !== icon) this.icon.src = icon;
        this.name.textContent = stationName(station);
        const location = Number.isFinite(station.latitude) && Number.isFinite(station.longitude)
            ? `${numeric(station.latitude, "coordinate")}°, ${numeric(station.longitude, "coordinate")}°`
            : (station.ambiguousDigits > 0 ? t("approximatePosition") : "–");
        const symbol = station.symbol
            ? `${station.symbol} · ${t("symbolTable")} ${station.symbolTable}${station.overlay ? ` · Overlay ${station.overlay}` : ""}`
            : "–";
        const information = [
            [t("callsign"), recipient || "–"],
            [t("stationType"), kind === "station" ? stationKind(station) : t("stationType." + kind)],
            [t(station.retainedPosition ? "retainedPosition" : "stationCoordinates"), location],
            [t("distance"), unit(distance, " km")],
            [t("lastPacket"), time(station.receivedAt, true)],
            [t("lastPacketAge"), packetAge],
        ];
        if (station.positionReceivedAt && station.positionReceivedAt !== station.receivedAt) {
            information.push([t("positionReceived"), time(station.positionReceivedAt, true)], [t("positionAge"), position]);
        }
        information.push([t("aprsSymbol"), symbol], [t("comment"), station.comment || "–"]);
        showProperties(this.information, information);
        showProperties(this.motion, [
            [t("speed"), unit(station.speedKmh, " km/h")],
            [t("course"), unit(station.courseDegrees, "°")],
            [t("altitude"), unit(station.altitudeMeters, " m")],
        ]);
        if (station.weather) this.renderWeather(station.weather, weatherAge);
    }

    renderWeather(wx, age) {
        showProperties(this.weather, [
            [t("weather.temperature"), unit(wx.temperatureCelsius, " °C")],
            [t("weather.humidity"), unit(wx.humidityPercent, " %")],
            [t("weather.pressure"), unit(wx.pressureHpa, " hPa")],
            [t("weather.direction"), windDirection(wx.windDirectionDegrees)],
            [t("weather.speed"), unit(wx.windSpeedKmh, " km/h")],
            [t("weather.gust"), unit(wx.windGustKmh, " km/h")],
            [t("weather.rainHour"), unit(wx.rainLastHourMm, " mm")],
            [t("weather.rainDay"), unit(wx.rainLast24HoursMm, " mm")],
            [t("weather.rainMidnight"), unit(wx.rainSinceMidnightMm, " mm")],
            [t("weather.received"), time(wx.receivedAt, true)],
            [t("weather.age"), age],
        ]);
    }
}

function showProperties(list, values) {
    list.replaceChildren(...values.map(([label, value]) => {
        const row = document.createElement("div");
        const title = document.createElement("dt");
        title.textContent = label;
        const content = document.createElement("dd");
        content.textContent = value;
        row.append(title, content);
        return row;
    }));
}

function windDirection(degrees) {
    if (!Number.isFinite(degrees) || degrees < 0 || degrees > 360) return "–";
    const direction = compassDirections[Math.round(degrees / 22.5) % compassDirections.length];
    return `${numeric(degrees)}° · ${t("compass." + direction)}`;
}
