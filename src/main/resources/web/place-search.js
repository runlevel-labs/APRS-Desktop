import { errorText, t } from "./i18n.js";

export class PlaceSearch {
    constructor(request, onChoose) {
        this.input = document.getElementById("place-query");
        this.button = document.getElementById("place-search");
        this.message = document.getElementById("place-message");
        this.results = document.getElementById("place-results");
        this.readOnly = false;
        this.revision = 0;
        this.button.addEventListener("click", () => this.search(request, onChoose));
        this.input.addEventListener("keydown", (event) => {
            if (event.key !== "Enter") return;
            event.preventDefault();
            if (!event.isComposing && !this.button.disabled) this.search(request, onChoose);
        });
        this.input.addEventListener("input", () => this.clear());
    }

    setDisabled(disabled) {
        if (disabled && !this.readOnly) this.clear();
        this.readOnly = disabled;
        this.input.disabled = disabled;
        this.button.disabled = disabled;
    }

    clear() {
        this.revision += 1;
        this.results.replaceChildren();
        this.setMessage("");
    }

    setMessage(key, values, failure) {
        this.messageState = [key, values, failure];
        this.relabel();
    }

    relabel() {
        const [key, values, failure] = this.messageState ?? [];
        this.message.textContent = failure ? errorText(failure) : key ? t(key, values) : "";
    }

    async search(request, onChoose) {
        this.clear();
        const revision = this.revision;
        const query = this.input.value.trim();
        if (query.length < 2) {
            this.setMessage("enterPlace");
            this.input.focus();
            return;
        }
        this.setMessage("searchingPlaces");
        try {
            const { places } = await request(`/api/places?${new URLSearchParams({ q: query })}`);
            if (this.revision !== revision) return;
            this.setMessage(places.length ? "choosePlace" : "noPlaces");
            for (const place of places) {
                const row = document.createElement("li");
                const button = document.createElement("button");
                button.type = "button";
                const label = [place.postalCode, place.name].filter(Boolean).join(" ");
                button.textContent = [label, place.region, place.country].filter(Boolean).join(" · ");
                button.addEventListener("click", () => {
                    if (this.readOnly) return;
                    onChoose(place);
                    this.clear();
                    this.setMessage("placeChosen", { place: label });
                });
                row.append(button);
                this.results.append(row);
            }
        } catch (failure) {
            if (this.revision === revision) this.setMessage("", undefined, failure);
        }
    }
}
