import { errorText, locale, numeric, t, time } from "./i18n.js";

const emptyInbox = { revision: 0, through: 0, unread: 0, entries: [] };
const worldwideOff = { enabled: false, state: "DISABLED" };
const messageTypesByFilter = {
    personal: ["PERSONAL", "OWN_OUTGOING"],
    foreign: ["FOREIGN"],
    public: ["BROADCAST", "BULLETIN", "ANNOUNCEMENT", "STATUS"],
};
const byId = (id) => document.getElementById(id);

function showText(node, text) {
    if (node.textContent !== text) node.textContent = text;
    node.hidden = !text;
}

function node(tag, className, text) {
    const element = document.createElement(tag);
    if (className) element.className = className;
    if (text !== undefined) element.textContent = text;
    return element;
}

function messageTime(entry, withDate = false) {
    const element = node("time", "", time(entry.receivedAt, withDate));
    element.dateTime = entry.receivedAt;
    return element;
}

function outgoing(entry) {
    return entry.direction === "outgoing";
}

function partner(entry) {
    return (outgoing(entry) ? entry.recipient : entry.sender).toUpperCase().replace(/-0$/, "");
}

function unreadLabel(count) {
    return t("messages.unreadCount", { count: numeric(count) });
}

export class MessagesView {
    constructor(request, changeWorldwide) {
        this.request = request;
        this.changeWorldwide = changeWorldwide;
        this.state = emptyInbox;
        this.worldwide = worldwideOff;
        this.active = false;
        this.loadState = "loading";
        this.connection = "DISCONNECTED";
        this.menu = byId("messages-nav");
        this.badge = byId("messages-unread");
        this.heading = byId("messages-heading");
        this.filter = byId("messages-filter");
        this.worldwideSwitch = byId("messages-worldwide");
        this.worldwideStatus = byId("messages-worldwide-status");
        this.search = byId("messages-search");
        this.list = byId("messages-conversation-list");
        this.load = byId("messages-load");
        this.historyHeading = byId("messages-partner");
        this.history = byId("messages-rows");
        this.scroll = byId("messages-scroll");
        this.noSelection = byId("messages-no-selection");
        this.connectionLabel = byId("messages-connection");
        this.clear = byId("messages-clear");
        this.confirmation = byId("messages-confirm");
        this.cancel = byId("messages-cancel");
        this.confirm = byId("messages-clear-confirm");
        this.error = byId("messages-error");

        this.search.addEventListener("input", () => this.render());
        this.filter.addEventListener("change", () => this.showFilteredHistory());
        this.worldwideSwitch.addEventListener("change", () => this.toggleWorldwide());
        this.list.addEventListener("click", (event) => {
            const button = event.target.closest("button[data-partner]");
            if (button) this.select(button.dataset.partner);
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
        this.visibilityChanged = () => this.markVisibleRead();
    }

    update(state = emptyInbox, session, callsign, connection, worldwide = worldwideOff) {
        if (this.session !== session || this.callsign !== callsign) {
            this.session = session;
            this.callsign = callsign;
            this.state = emptyInbox;
            this.selected = undefined;
            this.closeConfirmation();
            this.worldwideError = undefined;
        }
        this.loadState = "ready";
        this.connection = connection;
        this.worldwide = worldwide;
        this.accept(state);
    }

    accept(state) {
        if (state.revision >= this.state.revision) this.state = state;
        this.render();
        this.markVisibleRead();
    }

    loadFailed() {
        this.loadState = "failed";
        this.render();
    }

    opened(doc) {
        this.active = true;
        doc.addEventListener("visibilitychange", this.visibilityChanged);
        this.render();
        this.heading.focus();
        this.markVisibleRead();
    }

    closed(doc) {
        this.active = false;
        doc.removeEventListener("visibilitychange", this.visibilityChanged);
        this.closeConfirmation();
    }

    select(callsign) {
        this.selected = callsign;
        this.render();
        this.scroll.scrollTop = this.scroll.scrollHeight;
        this.historyHeading.focus();
        this.markVisibleRead();
    }

    showFilteredHistory() {
        this.render();
        this.scroll.scrollTop = this.scroll.scrollHeight;
        this.markVisibleRead();
    }

    closeConfirmation() {
        this.confirmation.hidden = true;
        this.failure = null;
        this.error.hidden = true;
    }

    filteredEntries() {
        const filter = this.filter.value;
        return this.state.entries.filter((entry) => filter === "all" || messageTypesByFilter[filter]?.includes(entry.type));
    }

    render() {
        const { entries, unread } = this.state;
        showText(this.badge, unread ? numeric(unread) : "");
        this.menu.setAttribute("aria-label", unread ? t("messages.unread", { count: numeric(unread) }) : t("messages.title"));

        const unavailable = this.loadState !== "ready";
        this.renderWorldwide(unavailable);
        const connected = !unavailable && this.connection === "CONNECTED";
        const connectionKey = this.loadState === "loading" ? "messages.connectionLoading"
            : this.loadState === "failed" ? "messages.connectionUnavailable"
                : connected ? "messages.connected" : "messages.disconnected";
        showText(this.connectionLabel, t(connectionKey));
        const loadText = this.loadState === "loading" ? t("messages.loading")
            : this.loadState === "failed" ? t("messages.loadError")
                : !entries.length ? t("messages.empty") : "";
        this.load.classList.toggle("error", this.loadState === "failed");
        this.clear.disabled = !entries.length || !this.session || unavailable || Boolean(this.clearing);
        this.confirm.disabled = this.clear.disabled;
        this.cancel.disabled = Boolean(this.clearing);
        if (!entries.length) this.closeConfirmation();
        showText(this.error, errorText(this.failure));

        if (!this.active) {
            return;
        }
        const conversations = new Map();
        for (const entry of this.filteredEntries()) {
            const key = partner(entry);
            if (!conversations.has(key)) conversations.set(key, []);
            conversations.get(key).push(entry);
        }
        const query = this.search.value.trim().toUpperCase();
        const matches = Array.from(conversations.keys()).filter((key) => key.includes(query));
        const selection = conversations.get(this.selected);
        showText(this.load, loadText || (!matches.length ? t(query ? "messages.noMatches" : "messages.filteredEmpty") : ""));
        this.list.hidden = matches.length === 0;
        this.renderConversations(matches, conversations);
        this.renderHistory(selection);
    }

    renderWorldwide(unavailable) {
        this.worldwideSwitch.disabled = unavailable || !this.session;
        this.worldwideSwitch.checked = this.worldwidePending ?? this.worldwide.enabled;
        this.worldwideSwitch.setAttribute("aria-disabled", String(this.worldwidePending !== undefined || this.worldwideSwitch.disabled));
        const key = this.worldwidePending !== undefined ? "messages.worldwideUpdating"
            : unavailable ? "messages.connectionUnavailable"
                : this.worldwide.filterRejected ? "messages.worldwideRejected"
                    : "messages.worldwide." + this.worldwide.state;
        showText(this.worldwideStatus, errorText(this.worldwideError) || t(key));
        this.worldwideStatus.classList.toggle("error", Boolean(this.worldwideError) || this.worldwide.filterRejected === true);
    }

    async toggleWorldwide() {
        if (this.worldwidePending !== undefined) {
            this.renderWorldwide(false);
            return;
        }
        const session = this.session;
        this.worldwidePending = this.worldwideSwitch.checked;
        this.worldwideError = undefined;
        this.renderWorldwide(false);
        try {
            const result = await this.changeWorldwide(this.worldwidePending, session);
            if (session === this.session) {
                this.worldwide = result.worldwideMessages;
                this.accept(result.messageInbox);
            }
        } catch (failure) {
            if (session === this.session) this.worldwideError = failure;
        } finally {
            this.worldwidePending = undefined;
            this.renderWorldwide(this.loadState !== "ready");
        }
    }

    renderConversations(matches, conversations) {
        const signature = JSON.stringify([locale, this.state.revision, this.session, this.filter.value, matches, this.selected]);
        if (signature === this.listSignature) return;
        this.listSignature = signature;
        const focused = this.list.contains(this.list.ownerDocument.activeElement) ? this.list.ownerDocument.activeElement.dataset.partner : undefined;
        this.list.replaceChildren(...matches.map((key) => conversationRow(key, conversations.get(key), key === this.selected)));
        if (focused) {
            const button = Array.from(this.list.querySelectorAll("button")).find((item) => item.dataset.partner === focused);
            (button || this.search).focus({ preventScroll: true });
        }
    }

    renderHistory(selection) {
        showText(this.historyHeading, selection ? this.selected : t("messages.history"));
        this.noSelection.hidden = Boolean(selection);
        this.scroll.hidden = !selection;
        const signature = JSON.stringify([locale, this.session, this.selected, selection]);
        if (signature === this.historySignature) return;
        const previous = this.historySignature;
        const atEnd = this.scroll.scrollHeight - this.scroll.scrollTop - this.scroll.clientHeight < 28;
        this.historySignature = signature;
        const chronological = selection?.slice().sort((a, b) =>
            Date.parse(a.receivedAt) - Date.parse(b.receivedAt) || a.sequence - b.sequence);
        this.history.replaceChildren(...(chronological || []).map(historyMessage));
        if (atEnd || !previous) this.scroll.scrollTop = this.scroll.scrollHeight;
    }

    visibleUnread() {
        if (!this.active || !this.selected || this.loadState !== "ready" ||
            this.list.ownerDocument.visibilityState !== "visible") return [];
        return this.filteredEntries()
            .filter((entry) => entry.unread && partner(entry) === this.selected)
            .map((entry) => entry.sequence);
    }

    async markVisibleRead() {
        if (this.reading || this.clearing || !this.session || !this.state.unread) return;
        const sequences = this.visibleUnread();
        if (!sequences.length) return;
        const session = this.session;
        this.reading = true;
        let success = false;
        try {
            const state = await this.action("read", this.state.through, session, sequences);
            if (session === this.session) this.accept(state);
            success = true;
        } catch {
            // A later monitor snapshot can retry marking the visible conversation.
        } finally {
            this.reading = false;
        }
        if (success && this.visibleUnread().some((sequence) => session !== this.session || !sequences.includes(sequence))) {
            this.markVisibleRead();
        }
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
                if (!state.entries.some((entry) => partner(entry) === this.selected)) {
                    this.selected = undefined;
                }
                this.accept(state);
                if (this.active) this.heading.focus();
            }
        } catch (failure) {
            if (this.active && session === this.session && !this.confirmation.hidden) this.failure = failure;
        } finally {
            this.clearing = false;
            this.render();
            this.markVisibleRead();
        }
    }

    action(action, through, session, sequences = []) {
        const query = new URLSearchParams({ through });
        sequences.forEach((sequence) => query.append("sequence", sequence));
        return this.request("/api/messages/" + action + "?" + query, {
            method: "POST",
            headers: { "X-APRS-Session": session },
        });
    }
}

function conversationRow(key, entries, selected) {
    const row = node("li");
    const button = node("button", "message-conversation");
    const header = node("span", "message-preview-heading");
    const unread = entries.filter((entry) => entry.unread).length;
    button.type = "button";
    button.dataset.partner = key;
    if (selected) button.setAttribute("aria-current", "true");
    header.append(node("strong", "", key), messageTime(entries[0]));
    button.append(header, node("span", "message-excerpt", entries[0].text || t("messages.type." + entries[0].type)));
    if (unread) button.append(node("span", "message-state message-state-unread", unreadLabel(unread)));
    row.append(button);
    return row;
}

function historyMessage(entry) {
    const row = node("li", "message-bubble" + (outgoing(entry) ? " message-bubble-outgoing" : ""));
    row.dataset.sequence = entry.sequence;
    row.tabIndex = -1;
    const details = node("div", "message-meta");
    details.append(node("span", "sr-only", t(outgoing(entry) ? "messages.outgoing" : "messages.incoming")));
    details.append(messageTime(entry, true), node("span", "", t("messages.sender", { value: entry.sender })));
    appendMessageDetails(details, entry);
    if (entry.unread) details.append(node("span", "message-state message-state-unread", t("messages.unreadLabel")));
    if (entry.text) row.append(node("p", "message-copy", entry.text));
    row.append(details);
    return row;
}

function appendMessageDetails(details, entry) {
    details.append(node("span", "", t("messages.type." + entry.type)));
    if (entry.recipient) details.append(node("span", "", t("messages.recipient", { value: entry.recipient })));
    if (entry.id) details.append(node("span", "", t("messages.id", { value: entry.id })));
}
