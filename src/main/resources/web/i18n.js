import { labels as german } from "./locales/de.js";
import { labels as english, serverMessages } from "./locales/en.js";

let labels = german;
export let locale = "de-DE";
let numbers = new Intl.NumberFormat(locale);
let measurements = new Intl.NumberFormat(locale, { maximumFractionDigits: 1 });
let coordinates = new Intl.NumberFormat(locale, { maximumFractionDigits: 6 });
let clock = new Intl.DateTimeFormat(locale, { timeStyle: "medium" });
let timestamp = new Intl.DateTimeFormat(locale, { dateStyle: "short", timeStyle: "medium" });

export function t(key, values = {}) {
    return (labels[key] ?? german[key] ?? key).replace(/\{(\w+)\}/g, (_, name) => values[name] ?? "");
}

export function serverText(message) {
    if (!message) return "";
    return locale === "en-GB" ? (serverMessages[message] ?? message) : message;
}

export function errorText(failure) {
    return failure?.labelKey ? t(failure.labelKey) : serverText(failure?.message);
}

export function applyLanguage(language) {
    labels = language === "en" ? english : german;
    locale = language === "en" ? "en-GB" : "de-DE";
    numbers = new Intl.NumberFormat(locale);
    measurements = new Intl.NumberFormat(locale, { maximumFractionDigits: 1 });
    coordinates = new Intl.NumberFormat(locale, { maximumFractionDigits: 6 });
    clock = new Intl.DateTimeFormat(locale, { timeStyle: "medium" });
    timestamp = new Intl.DateTimeFormat(locale, { dateStyle: "short", timeStyle: "medium" });
    document.documentElement.lang = language;
    translate(document);
}

export function translate(root) {
    for (const element of root.querySelectorAll("[data-i18n]")) element.textContent = t(element.dataset.i18n);
    for (const [attribute, data] of [["aria-label", "label"], ["title", "title"], ["placeholder", "placeholder"]]) {
        for (const element of root.querySelectorAll(`[data-${data}]`)) element.setAttribute(attribute, t(element.dataset[data]));
    }
}

export function numeric(value, format) {
    const formatter = format === "measurement" ? measurements : format === "coordinate" ? coordinates : numbers;
    return formatter.format(value);
}

export function time(value, withDate = false) {
    return value ? (withDate ? timestamp : clock).format(new Date(value)) : "–";
}
