import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";

/**
 * Exact backend constraints from V14__create_notifications_and_support_tables.sql
 * and NotificationController.java.
 */
const TARGET_AUDIENCES = [
    { value: "ALL_SCHOOL", label: "All Students & Staff", badge: "badge-info" },
    { value: "STUDENTS", label: "Students Only", badge: "badge-success" },
    { value: "TEACHERS", label: "Teachers Only", badge: "badge-warning" },
    { value: "USER", label: "Personal (User)", badge: "badge-info" }
];

const COMPOSE_AUDIENCES = TARGET_AUDIENCES.filter((a) => a.value !== "USER");

const NOTIFICATION_PRIORITIES = [
    { value: "LOW", label: "Low", badge: "badge-info" },
    { value: "NORMAL", label: "Normal", badge: "badge-success" },
    { value: "HIGH", label: "High", badge: "badge-danger" }
];

const NOTIFICATION_TYPES = [
    { value: "GENERAL", label: "General" },
    { value: "ACADEMIC", label: "Academic" },
    { value: "FINANCE", label: "Finance" },
    { value: "EVENT", label: "School Event" },
    { value: "ALERT", label: "Urgent Alert" }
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

function truncateText(text, maxLen = 90) {
    const str = String(text || "");
    return str.length > maxLen ? `${str.slice(0, maxLen)}…` : str;
}

/**
 * Interactive School Admin Notifications & Announcements Module.
 * Uses ONLY verified existing Spring Boot REST endpoints under /api/v1/notifications:
 *  - GET   /api/v1/notifications
 *  - GET   /api/v1/notifications/unread
 *  - POST  /api/v1/notifications/announcements
 *  - PATCH /api/v1/notifications/{id}/read (for personal unread notifications only)
 */
export async function renderNotificationsView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Notifications &amp; Communication — ${escapeHtml(schoolName)}</h2>
                        <p>View school announcements, personal unread inbox, and broadcast new school notices.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="comm-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to view and broadcast school announcements.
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
                    <h2>Notifications &amp; Communication</h2>
                    <p>Review sent announcements, monitor personal unread notifications, and broadcast notices for ${escapeHtml(schoolName)} (strictly isolated to your school).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="noti-refresh-btn">🔄 Refresh</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">📢</div><div><div class="kpi-value" id="noti-kpi-total">0</div><div class="kpi-label">School Announcements</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">📥</div><div><div class="kpi-value" id="noti-kpi-unread">0</div><div class="kpi-label">Personal Unread Inbox</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">🚨</div><div><div class="kpi-value" id="noti-kpi-high">0</div><div class="kpi-label">High Priority Notices</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✉️</div><div><div class="kpi-value" id="noti-kpi-sent-by-me">0</div><div class="kpi-label">Sent By You</div></div></div>
            </section>

            <div id="noti-banner-area"></div>

            <div class="comm-tabs" role="tablist" aria-label="Notifications Sections">
                <button type="button" class="comm-tab active" data-noti-tab="history" role="tab" aria-selected="true">📢 Announcements &amp; Sent History</button>
                <button type="button" class="comm-tab" data-noti-tab="unread" role="tab" aria-selected="false">📥 Personal Unread Inbox <span class="badge badge-danger" id="noti-unread-tab-pill" style="margin-left:4px;">0</span></button>
                <button type="button" class="comm-tab" data-noti-tab="compose" role="tab" aria-selected="false">✏️ Compose Announcement</button>
            </div>

            <!-- TAB 1: Announcements & Sent History -->
            <div class="comm-panel" data-noti-panel="history">
                <div class="glass-card" style="margin-bottom:18px;">
                    <div class="card-header">
                        <h3>📢 School Announcements &amp; Notification History</h3>
                        <span class="badge badge-info" id="noti-history-count-badge">0 notices</span>
                    </div>
                    <div class="card-body">
                        <div class="toolbar">
                            <div class="toolbar-filters">
                                <input class="form-control" id="noti-search-input" placeholder="Search title or message..." style="max-width:260px;">
                                <select class="form-control" id="noti-filter-audience" style="max-width:190px;">
                                    <option value="">All Audiences</option>
                                    ${TARGET_AUDIENCES.map((a) => `<option value="${a.value}">${escapeHtml(a.label)}</option>`).join("")}
                                </select>
                                <select class="form-control" id="noti-filter-priority" style="max-width:150px;">
                                    <option value="">All Priorities</option>
                                    ${NOTIFICATION_PRIORITIES.map((p) => `<option value="${p.value}">${escapeHtml(p.label)}</option>`).join("")}
                                </select>
                            </div>
                            <button type="button" class="btn btn-primary btn-sm" id="noti-goto-compose-btn">✏️ New Announcement</button>
                        </div>
                        <div id="noti-history-table-container">
                            <div class="empty-state">Loading school notifications...</div>
                        </div>
                    </div>
                </div>

                <div class="glass-card" id="noti-detail-card" style="display:none;">
                    <div class="card-header">
                        <h3 id="noti-detail-title">📄 Notification Details</h3>
                        <button type="button" class="btn btn-ghost btn-sm" id="noti-close-detail-btn">✖ Close</button>
                    </div>
                    <div class="card-body" id="noti-detail-body"></div>
                </div>
            </div>

            <!-- TAB 2: Personal Unread Inbox -->
            <div class="comm-panel" data-noti-panel="unread" style="display:none;">
                <div class="glass-card">
                    <div class="card-header">
                        <h3>📥 Personal Unread Notifications</h3>
                        <span class="badge badge-warning" id="noti-unread-count-badge">0 unread</span>
                    </div>
                    <div class="card-body">
                        <div id="noti-unread-table-container">
                            <div class="empty-state">Loading unread notifications...</div>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 3: Compose Announcement -->
            <div class="comm-panel" data-noti-panel="compose" style="display:none;">
                <div class="glass-card">
                    <div class="card-header"><h3>📢 Broadcast School Announcement</h3></div>
                    <div class="card-body">
                        <form id="announce-form" novalidate>
                            <div class="form-group">
                                <label class="form-label" for="noti-title">Title <span class="req">*</span></label>
                                <input class="form-control" id="noti-title" name="title" maxlength="200" required placeholder="e.g. Next Term Fees Reminder">
                            </div>
                            <div class="comm-form-grid-3">
                                <div class="form-group">
                                    <label class="form-label" for="noti-audience">Target Audience</label>
                                    <select class="form-control" id="noti-audience" name="targetAudience">
                                        ${COMPOSE_AUDIENCES.map((a) => `<option value="${a.value}">${escapeHtml(a.label)}</option>`).join("")}
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="noti-type">Notification Type</label>
                                    <select class="form-control" id="noti-type" name="notificationType">
                                        ${NOTIFICATION_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="noti-priority">Priority</label>
                                    <select class="form-control" id="noti-priority" name="priority">
                                        ${NOTIFICATION_PRIORITIES.map((p) => `<option value="${p.value}" ${p.value === "NORMAL" ? "selected" : ""}>${escapeHtml(p.label)}</option>`).join("")}
                                    </select>
                                </div>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="noti-message">Message <span class="req">*</span></label>
                                <textarea class="form-control" id="noti-message" rows="5" name="message" required placeholder="Write your school announcement clearly..."></textarea>
                            </div>
                            <button type="submit" class="btn btn-primary" id="noti-submit-btn">📤 Send Announcement</button>
                        </form>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => bindNotificationsView(root)
    };
}

function bindNotificationsView(root) {
    const currentUserId = authStore.getUser()?.id || null;
    const state = {
        allNotifications: [],
        unreadNotifications: [],
        notificationMap: new Map(),
        selectedId: null
    };

    const bannerArea = root.querySelector("#noti-banner-area");
    const refreshBtn = root.querySelector("#noti-refresh-btn");

    const kpiTotal = root.querySelector("#noti-kpi-total");
    const kpiUnread = root.querySelector("#noti-kpi-unread");
    const kpiHigh = root.querySelector("#noti-kpi-high");
    const kpiSentByMe = root.querySelector("#noti-kpi-sent-by-me");
    const unreadTabPill = root.querySelector("#noti-unread-tab-pill");

    const historyCountBadge = root.querySelector("#noti-history-count-badge");
    const searchInput = root.querySelector("#noti-search-input");
    const filterAudience = root.querySelector("#noti-filter-audience");
    const filterPriority = root.querySelector("#noti-filter-priority");
    const gotoComposeBtn = root.querySelector("#noti-goto-compose-btn");
    const historyTableContainer = root.querySelector("#noti-history-table-container");

    const detailCard = root.querySelector("#noti-detail-card");
    const detailTitle = root.querySelector("#noti-detail-title");
    const detailBody = root.querySelector("#noti-detail-body");
    const closeDetailBtn = root.querySelector("#noti-close-detail-btn");

    const unreadCountBadge = root.querySelector("#noti-unread-count-badge");
    const unreadTableContainer = root.querySelector("#noti-unread-table-container");

    const announceForm = root.querySelector("#announce-form");
    const submitBtn = root.querySelector("#noti-submit-btn");

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="comm-alert ${type}" role="alert">${escapeHtml(message)}</div>`;
    }

    function activateTab(tabName) {
        root.querySelectorAll("[data-noti-tab]").forEach((btn) => {
            const active = btn.dataset.notiTab === tabName;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        root.querySelectorAll("[data-noti-panel]").forEach((panel) => {
            panel.style.display = panel.dataset.notiPanel === tabName ? "" : "none";
        });
    }

    function renderKpis() {
        const highCount = state.allNotifications.filter((n) => n.priority === "HIGH").length;
        const sentByMe = currentUserId
            ? state.allNotifications.filter((n) => n.createdBy === currentUserId).length
            : 0;
        kpiTotal.textContent = String(state.allNotifications.length);
        kpiUnread.textContent = String(state.unreadNotifications.length);
        kpiHigh.textContent = String(highCount);
        kpiSentByMe.textContent = String(sentByMe);
        unreadTabPill.textContent = String(state.unreadNotifications.length);
    }

    function openDetail(notification) {
        state.selectedId = notification.id;
        detailCard.style.display = "block";
        detailTitle.textContent = `📄 ${notification.title}`;
        detailBody.innerHTML = `
            <div class="comm-detail-meta">
                <span><strong>Audience:</strong> ${badgeFromList(TARGET_AUDIENCES, notification.targetAudience)}</span>
                <span><strong>Priority:</strong> ${badgeFromList(NOTIFICATION_PRIORITIES, notification.priority)}</span>
                <span><strong>Type:</strong> <span class="badge badge-info">${escapeHtml(notification.notificationType || "GENERAL")}</span></span>
                <span><strong>Sent At:</strong> ${escapeHtml(formatDateTime(notification.createdAt))}</span>
                ${notification.readAt ? `<span><strong>Read At:</strong> ${escapeHtml(formatDateTime(notification.readAt))}</span>` : ""}
            </div>
            <div class="comm-message-box">${escapeHtml(notification.message || "")}</div>
        `;
    }

    function renderHistoryTable() {
        const q = (searchInput.value || "").trim().toLowerCase();
        const aud = filterAudience.value;
        const prio = filterPriority.value;

        const filtered = state.allNotifications.filter((n) => {
            if (aud && n.targetAudience !== aud) return false;
            if (prio && n.priority !== prio) return false;
            if (q) {
                const hay = [n.title, n.message, n.notificationType, n.targetAudience, n.priority].filter(Boolean).join(" ").toLowerCase();
                if (!hay.includes(q)) return false;
            }
            return true;
        });

        historyCountBadge.textContent = `${filtered.length} ${filtered.length === 1 ? "notice" : "notices"}`;
        if (filtered.length === 0) {
            historyTableContainer.innerHTML = `
                <div class="empty-state">
                    ${state.allNotifications.length === 0
                        ? "No school announcements or notifications recorded yet. Click \"New Announcement\" to broadcast one."
                        : "No notifications match your current search or filters."}
                </div>
            `;
            return;
        }

        historyTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Date</th>
                            <th>Title &amp; Preview</th>
                            <th>Audience</th>
                            <th>Type</th>
                            <th>Priority</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((n) => `
                            <tr>
                                <td style="white-space:nowrap;font-size:0.84rem;">${escapeHtml(formatDateTime(n.createdAt))}</td>
                                <td>
                                    <strong>${escapeHtml(n.title)}</strong>
                                    <div style="font-size:0.8rem;color:var(--text-muted);">${escapeHtml(truncateText(n.message, 95))}</div>
                                </td>
                                <td>${badgeFromList(TARGET_AUDIENCES, n.targetAudience)}</td>
                                <td><span class="badge badge-info">${escapeHtml(n.notificationType || "GENERAL")}</span></td>
                                <td>${badgeFromList(NOTIFICATION_PRIORITIES, n.priority)}</td>
                                <td>
                                    <button type="button" class="btn btn-ghost btn-sm noti-view-btn" data-id="${escapeHtml(n.id)}">👁️ View</button>
                                </td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;

        historyTableContainer.querySelectorAll(".noti-view-btn").forEach((btn) => {
            btn.addEventListener("click", () => {
                const item = state.notificationMap.get(btn.dataset.id);
                if (item) openDetail(item);
            });
        });
    }

    function renderUnreadTable() {
        unreadCountBadge.textContent = `${state.unreadNotifications.length} unread`;
        if (state.unreadNotifications.length === 0) {
            unreadTableContainer.innerHTML = `<div class="empty-state">You have no unread personal notifications.</div>`;
            return;
        }

        unreadTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Received</th>
                            <th>Title &amp; Message</th>
                            <th>Priority</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${state.unreadNotifications.map((n) => `
                            <tr>
                                <td style="white-space:nowrap;font-size:0.84rem;">${escapeHtml(formatDateTime(n.createdAt))}</td>
                                <td>
                                    <strong>${escapeHtml(n.title)}</strong>
                                    <div style="font-size:0.84rem;color:var(--text-muted);margin-top:2px;">${escapeHtml(n.message || "")}</div>
                                </td>
                                <td>${badgeFromList(NOTIFICATION_PRIORITIES, n.priority)}</td>
                                <td>
                                    <button type="button" class="btn btn-success btn-sm noti-mark-read-btn" data-id="${escapeHtml(n.id)}">✔ Mark Read</button>
                                </td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;

        unreadTableContainer.querySelectorAll(".noti-mark-read-btn").forEach((btn) => {
            btn.addEventListener("click", async () => {
                const id = btn.dataset.id;
                btn.disabled = true;
                btn.textContent = "⏳ Updating...";
                try {
                    await apiRequest(`/notifications/${encodeURIComponent(id)}/read`, { method: "PATCH" });
                    showToast("Notification marked as read.", "success");
                    await loadNotifications();
                } catch (err) {
                    showBanner("error", `Failed to mark notification as read: ${err.message}`);
                    showToast(err.message, "error");
                    btn.disabled = false;
                    btn.textContent = "✔ Mark Read";
                }
            });
        });
    }

    async function loadNotifications() {
        showBanner("", "");
        refreshBtn.disabled = true;
        refreshBtn.textContent = "⏳ Loading...";
        try {
            const [allRes, unreadRes] = await Promise.all([
                apiRequest("/notifications"),
                apiRequest("/notifications/unread")
            ]);
            state.allNotifications = allRes.data || [];
            state.unreadNotifications = unreadRes.data || [];
            state.notificationMap.clear();
            state.allNotifications.forEach((n) => state.notificationMap.set(n.id, n));
            state.unreadNotifications.forEach((n) => state.notificationMap.set(n.id, n));

            renderKpis();
            renderHistoryTable();
            renderUnreadTable();
        } catch (err) {
            showBanner("error", `Failed to load notifications: ${err.message}`);
            historyTableContainer.innerHTML = `<div class="empty-state">Unable to load notifications from server.</div>`;
            unreadTableContainer.innerHTML = `<div class="empty-state">Unable to load unread notifications.</div>`;
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = "🔄 Refresh";
        }
    }

    announceForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(announceForm).entries());
        const title = (raw.title || "").trim();
        const message = (raw.message || "").trim();

        if (!title || !message) {
            showBanner("error", "Announcement title and message are required.");
            return;
        }

        submitBtn.disabled = true;
        submitBtn.textContent = "⏳ Sending...";
        try {
            const res = await apiRequest("/notifications/announcements", {
                method: "POST",
                body: JSON.stringify({
                    title,
                    message,
                    targetAudience: raw.targetAudience || "ALL_SCHOOL",
                    notificationType: raw.notificationType || "GENERAL",
                    priority: raw.priority || "NORMAL"
                })
            });
            announceForm.reset();
            root.querySelector("#noti-priority").value = "NORMAL";
            showBanner("success", `Announcement "${res.data.title}" broadcast successfully.`);
            showToast("Announcement broadcast successfully!", "success");
            await loadNotifications();
            activateTab("history");
        } catch (err) {
            showBanner("error", `Failed to send announcement: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            submitBtn.disabled = false;
            submitBtn.textContent = "📤 Send Announcement";
        }
    });

    root.querySelectorAll("[data-noti-tab]").forEach((btn) => {
        btn.addEventListener("click", () => activateTab(btn.dataset.notiTab));
    });
    gotoComposeBtn.addEventListener("click", () => activateTab("compose"));
    closeDetailBtn.addEventListener("click", () => { detailCard.style.display = "none"; });
    searchInput.addEventListener("input", () => renderHistoryTable());
    filterAudience.addEventListener("change", () => renderHistoryTable());
    filterPriority.addEventListener("change", () => renderHistoryTable());
    refreshBtn.addEventListener("click", () => loadNotifications());

    loadNotifications();
}
