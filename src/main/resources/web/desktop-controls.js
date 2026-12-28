import { t } from "./i18n.js";

const preferenceKey = "aprs-desktop.display";

export class DesktopControls {
    constructor({ onLanguage, onFont, onMarkerLabels, onNavigate }) {
        this.buttons = [...document.querySelectorAll("[data-view]")];
        this.nav = document.getElementById("navigation-toggle");
        this.language = document.getElementById("ui-language");
        this.font = document.getElementById("ui-font");
        this.labels = document.getElementById("ui-marker-labels");
        this.shell = document.getElementById("desktop-shell");

        let saved;
        try {
            saved = JSON.parse(localStorage.getItem(preferenceKey));
        } catch {
            // The controls remain usable for the current page when browser storage is unavailable.
        }
        this.language.value = saved?.language === "en" ? "en" : "de";
        this.font.value = ["small", "large", "largest"].includes(saved?.font) ? saved.font : "normal";
        this.labels.checked = saved?.labels === true;
        this.collapsed = saved?.collapsed === true;
        this.applyFont();
        this.renderNavigation();
        this.nav.addEventListener("click", () => {
            this.collapsed = !this.collapsed;
            this.renderNavigation();
            this.save();
        });
        this.language.addEventListener("change", () => {
            onLanguage(this.language.value);
            this.renderNavigation();
            this.save();
        });
        this.font.addEventListener("change", () => {
            this.applyFont();
            onFont();
            this.save();
        });
        this.labels.addEventListener("change", () => {
            onMarkerLabels(this.labels.checked);
            this.save();
        });
        for (const button of this.buttons) button.addEventListener("click", () => onNavigate(button.dataset.view));
    }

    applyFont() {
        document.documentElement.dataset.font = this.font.value;
    }

    renderNavigation() {
        const label = t(this.collapsed ? "nav.expand" : "nav.collapse");
        this.shell.classList.toggle("navigation-collapsed", this.collapsed);
        this.nav.setAttribute("aria-expanded", String(!this.collapsed));
        this.nav.setAttribute("aria-label", label);
        this.nav.title = label;
        this.nav.querySelector("span").textContent = label;
    }

    select(view) {
        for (const button of this.buttons) {
            if (button.dataset.view === view) button.setAttribute("aria-current", "page");
            else button.removeAttribute("aria-current");
        }
    }

    save() {
        try {
            localStorage.setItem(preferenceKey, JSON.stringify({
                language: this.language.value,
                font: this.font.value,
                labels: this.labels.checked,
                collapsed: this.collapsed,
            }));
        } catch {
            // A restricted browser can still apply the choices for this page.
        }
    }
}
