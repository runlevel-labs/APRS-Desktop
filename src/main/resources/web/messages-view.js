import { errorText, locale, numeric, t, time } from "./i18n.js";

const emptyInbox = { revision: 0, through: 0, unread: 0, entries: [] };

export class MessagesView {
    constructor(request) {
        this.request = request;
        this.state = emptyInbox;
        this.active = false;
        this.menu = document.getElementById("messages-nav");
        this.badge = document.getElementById("messages-unread");
        this.heading = document.getElementById("messages-heading");
        this.filter = document.getElementById("messages-filter");
        this.rows = document.getElementById("messages-rows");
        this.empty = document.getElementById("messages-empty");
        this.scroll = document.getElementById("messages-scroll");
        this.clear = document.getElementById("messages-clear");
        this.confirmation = document.getElementById("messages-confirm");
        this.cancel = document.getElementById("messages-cancel");
        this.confirm = document.getElementById("messages-clear-confirm");
        this.error = document.getElementById("messages-error");

        this.filter.addEventListener("change", () => {
            this.scroll.scrollTop = 0;
            this.render();
        });
        this.clear.addEventListener("click", () => {
            this.confirmation.hidden = false;
            this.cancel.focus();
        });
        this.cancel.addEventListener("click", () => {
            this.closeConfirmation();
            this.clear.focus();
        });
        this.confirm.addEventListener("click", () => this.clearMessages());
        document.addEventListener("visibilitychange", () => this.markVisibleRead());
    }

    update(state = emptyInbox, session) {
        if (this.session !== session) {
            this.session = session;
            this.state = emptyInbox;
            this.rendered = undefined;
            this.closeConfirmation();
        }
        if (state.revision >= this.state.revision) this.state = state;
        this.render();
        this.markVisibleRead();
    }

    setActive(active) {
        this.active = active;
        if (!active) this.closeConfirmation();
        this.render();
        this.markVisibleRead();
    }

    closeConfirmation() {
        this.confirmation.hidden = true;
        this.failure = null;
        this.error.hidden = true;
    }

    render() {
        const { entries, through, unread } = this.state;
        this.badge.textContent = unread ? numeric(unread) : "";
        this.badge.hidden = !unread;
        const menuLabel = unread ? t("messages.unread", { count: numeric(unread) }) : t("messages.title");
        this.menu.setAttribute("aria-label", menuLabel);
        this.clear.disabled = !entries.length || !this.session || Boolean(this.clearing);
        this.confirm.disabled = this.clear.disabled;
        this.cancel.disabled = Boolean(this.clearing);
        if (!entries.length) this.closeConfirmation();
        this.error.textContent = errorText(this.failure);
        this.error.hidden = !this.failure;

        if (!this.active) return;
        const filter = this.filter.value;
        const signature = JSON.stringify([locale, filter, through, entries.length]);
        if (signature === this.rendered) return;
        this.rendered = signature;
        const visible = entries.filter((entry) => filter === "all" ||
            (filter === "personal" ? entry.type === "PERSONAL" : entry.type !== "PERSONAL"));
        this.rows.replaceChildren(...visible.map(messageRow));
        this.empty.hidden = visible.length > 0;
        this.empty.textContent = t(entries.length ? "messages.filteredEmpty" : "messages.empty");
        this.scroll.hidden = visible.length === 0;
    }

    async markVisibleRead() {
        if (!this.active || document.visibilityState !== "visible" || !this.session || !this.state.unread || this.reading) return;
        const session = this.session;
        const through = this.state.through;
        this.reading = true;
        try {
            const state = await this.action("read", through, session);
            if (session === this.session) this.update(state, session);
        } catch {
            // The next monitor snapshot can retry a local read action.
        } finally {
            this.reading = false;
        }
        if (this.state.through > through) this.markVisibleRead();
    }

    async clearMessages() {
        if (this.confirm.disabled) return;
        const session = this.session;
        this.clearing = true;
        this.failure = null;
        this.render();
        try {
            const state = await this.action("clear", this.state.through, session);
            if (session === this.session) {
                this.closeConfirmation();
                this.update(state, session);
                if (this.active) this.heading.focus();
            }
        } catch (failure) {
            if (this.active && session === this.session && !this.confirmation.hidden) this.failure = failure;
        } finally {
            this.clearing = false;
            this.render();
        }
    }

    action(action, through, session) {
        return this.request(`/api/messages/${action}?through=${through}`, {
            method: "POST",
            headers: { "X-APRS-Session": session },
        });
    }
}

function messageRow(entry) {
    const row = document.createElement("tr");
    row.setAttribute("role", "row");
    const timestamp = document.createElement("time");
    timestamp.dateTime = entry.receivedAt;
    timestamp.textContent = time(entry.receivedAt, true);
    row.insertCell().append(timestamp);
    row.insertCell().textContent = entry.sender;
    row.insertCell().textContent = t("messages.type." + entry.type);
    const contents = row.insertCell();
    contents.textContent = entry.text;
    const details = [];
    if (entry.recipient) details.push(t("messages.recipient", { value: entry.recipient }));
    if (entry.id) details.push(t("messages.id", { value: entry.id }));
    if (details.length) {
        const meta = document.createElement("small");
        meta.className = "message-meta";
        meta.textContent = details.join(" · ");
        contents.append(meta);
    }
    for (const cell of row.cells) cell.setAttribute("role", "cell");
    return row;
}
