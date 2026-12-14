import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml, showModal } from "../components/modal.js";
import { showToast } from "../components/toast.js";

/**
 * Exact backend enums from SupportTicket.java and V14__create_notifications_and_support_tables.sql.
 */
const TICKET_STATUSES = [
    { value: "OPEN", label: "Open", badge: "badge-danger" },
    { value: "IN_PROGRESS", label: "In Progress", badge: "badge-warning" },
    { value: "RESOLVED", label: "Resolved", badge: "badge-success" },
    { value: "CLOSED", label: "Closed", badge: "badge-info" }
];

const TICKET_PRIORITIES = [
    { value: "LOW", label: "Low", badge: "badge-info" },
    { value: "NORMAL", label: "Normal", badge: "badge-success" },
    { value: "HIGH", label: "High", badge: "badge-warning" },
    { value: "URGENT", label: "Urgent", badge: "badge-danger" }
];

const TICKET_CATEGORIES = [
    "Technical Issue",
    "Report Card Issue",
    "Billing & Subscription",
    "Account Access",
    "Academic & Grading",
    "Other"
];

function formatDateTime(iso) {
    if (!iso) return "-";
    try {
        const dt = new Date(iso);
        if (Number.isNaN(dt.getTime())) return String(iso);
        return dt.toLocaleString("en-UG", {
            year: "numeric", month: "short", day: "2-digit",
            hour: "2-digit", minute: "2-digit"
        });
    } catch {
        return String(iso);
    }
}

function badgeFromList(list, value) {
    const meta = list.find((i) => i.value === value) || { label: value || "-", badge: "badge-info" };
    return `<span class="badge ${meta.badge}">${escapeHtml(meta.label)}</span>`;
}

/**
 * Interactive School Admin Help & Support Tickets Module.
 * Uses ONLY verified existing Spring Boot REST endpoints under /api/v1/support/tickets:
 *  - GET  /api/v1/support/tickets (school-scoped ticket history)
 *  - POST /api/v1/support/tickets (submit new support ticket)
 *
 * Note: PATCH /api/v1/support/tickets/{id}/status is restricted to Super Admin / support.manage,
 * so School Admin sees read-only ticket status and resolution notes without mutation controls.
 */
export async function renderSchoolSupportView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Help &amp; Support — ${escapeHtml(schoolName)}</h2>
                        <p>Submit support tickets to STAR PLATFORM support and track resolution progress.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="comm-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to view ticket history and submit support requests.
                        </div>
                    </div>
                </div>
            `
        };
    }

    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Help &amp; Support</h2>
                    <p>Track support requests and submit new tickets for ${escapeHtml(schoolName)} (strictly isolated to your school).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="sup-refresh-btn">🔄 Refresh</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">🎧</div><div><div class="kpi-value" id="sup-kpi-total">0</div><div class="kpi-label">Total Tickets</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">📌</div><div><div class="kpi-value" id="sup-kpi-open">0</div><div class="kpi-label">Open</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">⏳</div><div><div class="kpi-value" id="sup-kpi-progress">0</div><div class="kpi-label">In Progress</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="sup-kpi-resolved">0</div><div class="kpi-label">Resolved / Closed</div></div></div>
            </section>

            <div id="sup-banner-area"></div>

            <div class="comm-tabs" role="tablist" aria-label="Support Ticket Sections">
                <button type="button" class="comm-tab active" data-sup-tab="history" role="tab" aria-selected="true">📋 Ticket History</button>
                <button type="button" class="comm-tab" data-sup-tab="create" role="tab" aria-selected="false">➕ Submit New Ticket</button>
            </div>

            <!-- TAB 1: Ticket History (Read-only) -->
            <div class="comm-panel" data-sup-panel="history">
                <div class="glass-card" style="margin-bottom:18px;">
                    <div class="card-header">
                        <h3>📋 School Support Ticket History</h3>
                        <span class="badge badge-info" id="sup-count-badge">0 tickets</span>
                    </div>
                    <div class="card-body">
                        <div class="toolbar">
                            <div class="toolbar-filters">
                                <input class="form-control" id="sup-search-input" placeholder="Search Ref # (SP-...), subject, or category..." style="max-width:280px;">
                                <select class="form-control" id="sup-filter-status" style="max-width:170px;">
                                    <option value="">All Statuses</option>
                                    ${TICKET_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                                </select>
                                <select class="form-control" id="sup-filter-priority" style="max-width:160px;">
                                    <option value="">All Priorities</option>
                                    ${TICKET_PRIORITIES.map((p) => `<option value="${p.value}">${escapeHtml(p.label)}</option>`).join("")}
                                </select>
                            </div>
                            <button type="button" class="btn btn-primary btn-sm" id="sup-goto-create-btn">➕ New Ticket</button>
                        </div>
                        <div id="sup-table-container">
                            <div class="empty-state">Loading support ticket history...</div>
                        </div>
                    </div>
                </div>

                <div class="glass-card" id="sup-detail-card" style="display:none;">
                    <div class="card-header">
                        <h3 id="sup-detail-title">🎫 Ticket Details</h3>
                        <button type="button" class="btn btn-ghost btn-sm" id="sup-close-detail-btn">✖ Close</button>
                    </div>
                    <div class="card-body" id="sup-detail-body"></div>
                </div>
            </div>

            <!-- TAB 2: Create Support Ticket -->
            <div class="comm-panel" data-sup-panel="create" style="display:none;">
                <div class="glass-card">
                    <div class="card-header"><h3>🎧 Submit Support Ticket</h3></div>
                    <div class="card-body">
                        <form id="ticket-form" novalidate>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label" for="sup-category">Category <span class="req">*</span></label>
                                    <select class="form-control" id="sup-category" name="category" required>
                                        ${TICKET_CATEGORIES.map((c) => `<option value="${escapeHtml(c)}">${escapeHtml(c)}</option>`).join("")}
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="sup-priority">Priority</label>
                                    <select class="form-control" id="sup-priority" name="priority">
                                        ${TICKET_PRIORITIES.map((p) => `<option value="${p.value}" ${p.value === "NORMAL" ? "selected" : ""}>${escapeHtml(p.label)}</option>`).join("")}
                                    </select>
                                </div>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="sup-subject">Subject <span class="req">*</span></label>
                                <input class="form-control" id="sup-subject" name="subject" maxlength="200" required placeholder="Short summary of your issue">
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="sup-description">Description <span class="req">*</span></label>
                                <textarea class="form-control" id="sup-description" rows="5" name="description" required placeholder="Describe what happened, affected module, and any error message..."></textarea>
                            </div>
                            <button type="submit" class="btn btn-primary" id="sup-submit-btn">📤 Submit Ticket</button>
                        </form>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => bindSupportView(root)
    };
}

function bindSupportView(root) {
    const state = {
        tickets: [],
        ticketMap: new Map()
    };

    const bannerArea = root.querySelector("#sup-banner-area");
    const refreshBtn = root.querySelector("#sup-refresh-btn");

    const kpiTotal = root.querySelector("#sup-kpi-total");
    const kpiOpen = root.querySelector("#sup-kpi-open");
    const kpiProgress = root.querySelector("#sup-kpi-progress");
    const kpiResolved = root.querySelector("#sup-kpi-resolved");

    const countBadge = root.querySelector("#sup-count-badge");
    const searchInput = root.querySelector("#sup-search-input");
    const filterStatus = root.querySelector("#sup-filter-status");
    const filterPriority = root.querySelector("#sup-filter-priority");
    const gotoCreateBtn = root.querySelector("#sup-goto-create-btn");
    const tableContainer = root.querySelector("#sup-table-container");

    const detailCard = root.querySelector("#sup-detail-card");
    const detailTitle = root.querySelector("#sup-detail-title");
    const detailBody = root.querySelector("#sup-detail-body");
    const closeDetailBtn = root.querySelector("#sup-close-detail-btn");

    const ticketForm = root.querySelector("#ticket-form");
    const submitBtn = root.querySelector("#sup-submit-btn");

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="comm-alert ${type}" role="alert">${escapeHtml(message)}</div>`;
    }

    function activateTab(tabName) {
        root.querySelectorAll("[data-sup-tab]").forEach((btn) => {
            const active = btn.dataset.supTab === tabName;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        root.querySelectorAll("[data-sup-panel]").forEach((panel) => {
            panel.style.display = panel.dataset.supPanel === tabName ? "" : "none";
        });
    }

    function renderKpis() {
        const openCount = state.tickets.filter((t) => t.status === "OPEN").length;
        const progressCount = state.tickets.filter((t) => t.status === "IN_PROGRESS").length;
        const resolvedCount = state.tickets.filter((t) => t.status === "RESOLVED" || t.status === "CLOSED").length;

        kpiTotal.textContent = String(state.tickets.length);
        kpiOpen.textContent = String(openCount);
        kpiProgress.textContent = String(progressCount);
        kpiResolved.textContent = String(resolvedCount);
    }

    function openTicketDetail(ticket) {
        detailCard.style.display = "block";
        detailTitle.textContent = `🎫 ${ticket.referenceNumber} — ${ticket.subject}`;
        detailBody.innerHTML = `
            <div class="comm-detail-meta">
                <span><strong>Reference:</strong> ${escapeHtml(ticket.referenceNumber)}</span>
                <span><strong>Category:</strong> <span class="badge badge-info">${escapeHtml(ticket.category)}</span></span>
                <span><strong>Priority:</strong> ${badgeFromList(TICKET_PRIORITIES, ticket.priority)}</span>
                <span><strong>Status:</strong> ${badgeFromList(TICKET_STATUSES, ticket.status)}</span>
                <span><strong>Submitted:</strong> ${escapeHtml(formatDateTime(ticket.createdAt))}</span>
                ${ticket.resolvedAt ? `<span><strong>Resolved:</strong> ${escapeHtml(formatDateTime(ticket.resolvedAt))}</span>` : ""}
            </div>
            <div style="font-weight:700;font-size:0.84rem;color:var(--royal-blue-900);margin-bottom:6px;">Issue Description</div>
            <div class="comm-message-box">${escapeHtml(ticket.description || "")}</div>
            <div style="font-weight:700;font-size:0.84rem;color:var(--royal-blue-900);margin:14px 0 6px;">Support Team Resolution Notes</div>
            <div class="comm-message-box">${ticket.resolutionNotes ? escapeHtml(ticket.resolutionNotes) : "<span style='color:var(--text-muted);'>No resolution notes recorded by the platform support team yet.</span>"}</div>
        `;
    }

    function renderTicketsTable() {
        const q = (searchInput.value || "").trim().toLowerCase();
        const st = filterStatus.value;
        const pr = filterPriority.value;

        const filtered = state.tickets.filter((t) => {
            if (st && t.status !== st) return false;
            if (pr && t.priority !== pr) return false;
            if (q) {
                const hay = [t.referenceNumber, t.subject, t.description, t.category, t.status, t.priority, t.resolutionNotes].filter(Boolean).join(" ").toLowerCase();
                if (!hay.includes(q)) return false;
            }
            return true;
        });

        countBadge.textContent = `${filtered.length} ${filtered.length === 1 ? "ticket" : "tickets"}`;
        if (filtered.length === 0) {
            tableContainer.innerHTML = `
                <div class="empty-state">
                    ${state.tickets.length === 0
                        ? "No support tickets submitted by your school yet. Click \"New Ticket\" if you need assistance."
                        : "No support tickets match your current search or filters."}
                </div>
            `;
            return;
        }

        tableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Reference</th>
                            <th>Subject &amp; Category</th>
                            <th>Priority</th>
                            <th>Status</th>
                            <th>Submitted</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((t) => `
                            <tr>
                                <td><strong>${escapeHtml(t.referenceNumber)}</strong></td>
                                <td>
                                    <strong>${escapeHtml(t.subject)}</strong>
                                    <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(t.category)}</div>
                                </td>
                                <td>${badgeFromList(TICKET_PRIORITIES, t.priority)}</td>
                                <td>${badgeFromList(TICKET_STATUSES, t.status)}</td>
                                <td style="white-space:nowrap;font-size:0.84rem;">${escapeHtml(formatDateTime(t.createdAt))}</td>
                                <td>
                                    <button type="button" class="btn btn-ghost btn-sm sup-view-btn" data-id="${escapeHtml(t.id)}">👁️ View</button>
                                </td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;

        tableContainer.querySelectorAll(".sup-view-btn").forEach((btn) => {
            btn.addEventListener("click", () => {
                const ticket = state.ticketMap.get(btn.dataset.id);
                if (ticket) openTicketDetail(ticket);
            });
        });
    }

    async function loadTickets() {
        showBanner("", "");
        refreshBtn.disabled = true;
        refreshBtn.textContent = "⏳ Loading...";
        try {
            const res = await apiRequest("/support/tickets");
            state.tickets = res.data || [];
            state.ticketMap.clear();
            state.tickets.forEach((t) => state.ticketMap.set(t.id, t));
            renderKpis();
            renderTicketsTable();
        } catch (err) {
            showBanner("error", `Failed to load support tickets: ${err.message}`);
            tableContainer.innerHTML = `<div class="empty-state">Unable to load support ticket history from server.</div>`;
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = "🔄 Refresh";
        }
    }

    ticketForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(ticketForm).entries());
        const category = (raw.category || "").trim();
        const subject = (raw.subject || "").trim();
        const description = (raw.description || "").trim();

        if (!category || !subject || !description) {
            showBanner("error", "Category, Subject, and Description are required.");
            return;
        }

        submitBtn.disabled = true;
        submitBtn.textContent = "⏳ Submitting...";
        try {
            const res = await apiRequest("/support/tickets", {
                method: "POST",
                body: JSON.stringify({
                    category,
                    subject,
                    description,
                    priority: raw.priority || "NORMAL"
                })
            });
            const created = res.data;
            ticketForm.reset();
            root.querySelector("#sup-priority").value = "NORMAL";
            showModal({ type: "success", title: "Ticket Submitted", message: `Reference Number: ${created.referenceNumber}` });
            showToast(`Ticket ${created.referenceNumber} submitted!`, "success");
            await loadTickets();
            activateTab("history");
            if (created) openTicketDetail(created);
        } catch (err) {
            showBanner("error", `Failed to submit support ticket: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            submitBtn.disabled = false;
            submitBtn.textContent = "📤 Submit Ticket";
        }
    });

    root.querySelectorAll("[data-sup-tab]").forEach((btn) => {
        btn.addEventListener("click", () => activateTab(btn.dataset.supTab));
    });
    gotoCreateBtn.addEventListener("click", () => activateTab("create"));
    closeDetailBtn.addEventListener("click", () => { detailCard.style.display = "none"; });
    searchInput.addEventListener("input", () => renderTicketsTable());
    filterStatus.addEventListener("change", () => renderTicketsTable());
    filterPriority.addEventListener("change", () => renderTicketsTable());
    refreshBtn.addEventListener("click", () => loadTickets());

    loadTickets();
}
