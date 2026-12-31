import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { APP_CONFIG } from "../core/config.js";
import { escapeHtml, showModal } from "../components/modal.js";
import { showToast } from "../components/toast.js";
import { fetchAuthorizedBlobUrl } from "../core/mediaHelper.js";

const INSTITUTION_TYPES = [
    { value: "PRIMARY", label: "Primary School" },
    { value: "SECONDARY", label: "Secondary School" },
    { value: "VOCATIONAL", label: "Vocational Institution" },
    { value: "TECHNICAL", label: "Technical Institution" },
    { value: "COLLEGE", label: "College" },
    { value: "UNIVERSITY", label: "University" }
];

const INSTITUTION_STATUSES = [
    { value: "ACTIVE", label: "Active" },
    { value: "PENDING", label: "Pending" },
    { value: "SUSPENDED", label: "Suspended" },
    { value: "INACTIVE", label: "Inactive" }
];

const BILLING_INTERVALS = [
    { value: "YEARLY", label: "Yearly" },
    { value: "TERMLY", label: "Termly" },
    { value: "MONTHLY", label: "Monthly" },
    { value: "FREE", label: "Free" }
];

const AUDIT_LEVELS = ["INFO", "SUCCESS", "WARNING", "CRITICAL"];
const TICKET_STATUSES = ["OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED"];
const TICKET_PRIORITIES = ["LOW", "NORMAL", "HIGH", "URGENT"];

function formatDateTime(iso) {
    if (!iso) return "-";
    try {
        const dt = new Date(iso);
        if (Number.isNaN(dt.getTime())) return iso;
        return dt.toLocaleString(undefined, {
            year: "numeric",
            month: "short",
            day: "2-digit",
            hour: "2-digit",
            minute: "2-digit"
        });
    } catch {
        return iso;
    }
}

function formatMoney(amount, currency = "UGX") {
    return `${currency || "UGX"} ${Number(amount || 0).toLocaleString("en-US", { maximumFractionDigits: 2 })}`;
}

function parsePagination(pageData) {
    const p = pageData?.pagination || pageData || {};
    return {
        items: pageData?.items || [],
        page: Number(p.page ?? 0),
        size: Number(p.size ?? 20),
        totalElements: Number(p.totalElements ?? (pageData?.items?.length || 0)),
        totalPages: Number(p.totalPages ?? 1)
    };
}

function institutionStatusBadge(status) {
    switch (status) {
        case "ACTIVE": return `<span class="badge badge-success">Active</span>`;
        case "PENDING": return `<span class="badge badge-warning">Pending</span>`;
        case "SUSPENDED": return `<span class="badge badge-danger">Suspended</span>`;
        default: return `<span class="badge badge-info">${escapeHtml(status || "Inactive")}</span>`;
    }
}

function auditLevelBadge(level) {
    switch (level) {
        case "CRITICAL": return `<span class="badge badge-danger">CRITICAL</span>`;
        case "WARNING": return `<span class="badge badge-warning">WARNING</span>`;
        case "SUCCESS": return `<span class="badge badge-success">SUCCESS</span>`;
        default: return `<span class="badge badge-info">${escapeHtml(level || "INFO")}</span>`;
    }
}

function ticketStatusBadge(status) {
    switch (status) {
        case "RESOLVED": return `<span class="badge badge-success">Resolved</span>`;
        case "CLOSED": return `<span class="badge badge-info">Closed</span>`;
        case "IN_PROGRESS": return `<span class="badge badge-warning">In Progress</span>`;
        default: return `<span class="badge badge-danger">Open</span>`;
    }
}

function ticketPriorityBadge(priority) {
    switch (priority) {
        case "URGENT": return `<span class="badge badge-danger">Urgent</span>`;
        case "HIGH": return `<span class="badge badge-warning">High</span>`;
        case "LOW": return `<span class="badge badge-info">Low</span>`;
        default: return `<span class="badge badge-success">Normal</span>`;
    }
}

function demoGuardView(title, subtitle) {
    return {
        html: `
            <section class="hero-banner">
                <div><h2>${escapeHtml(title)}</h2><p>${escapeHtml(subtitle)}</p></div>
            </section>
            <div class="glass-card">
                <div class="card-header"><h3>Live Backend Sign-In Required</h3></div>
                <div class="card-body">
                    <div class="sa-alert warning" role="alert">
                        Sign in with a live <strong>Super Admin</strong> account connected to the Spring Boot backend to manage registered institutions, subscriptions, audit logs, and support tickets.
                    </div>
                </div>
            </div>
        `
    };
}

/**
 * Interactive Super Administrator Portal Views:
 *  - sa-dashboard: live KPIs & recent platform activity
 *  - sa-schools: search, filter, paginate, inspect, edit, suspend/activate, upload logo
 *  - sa-add-school: onboard new school + optional School Admin + live plan selector + live preview
 *  - sa-subscriptions: live plans, create plan, assign/renew institution subscriptions, view entitlements
 *  - sa-audit: searchable, filterable, paginated platform security audit trail
 *  - sa-support: live platform support tickets with interactive status & resolution workflow
 *  - sa-settings: live platform diagnostics & brand identity
 */
export async function renderSuperAdminRoute(route, onNavigate) {
    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return demoGuardView("Super Admin Administration", "Platform-wide governance across all STAR PLATFORM schools.");
    }

    switch (route) {
        case "sa-schools":
            return renderSchoolsManager(onNavigate);
        case "sa-add-school":
            return renderAddSchoolForm(onNavigate);
        case "sa-subscriptions":
            return renderSubscriptionsManager();
        case "sa-payments":
            return renderPlatformPaymentsManager();
        case "sa-audit":
            return renderAuditLogsManager();
        case "sa-support":
            return renderSuperAdminSupportManager();
        case "sa-settings":
            return renderPlatformSettingsView();
        default:
            return renderDashboard(onNavigate);
    }
}

// ==================== 1. DASHBOARD ====================

async function renderDashboard(onNavigate) {
    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Welcome Back, Super Admin!</h2>
                    <p>Manage all registered institutions, monitor platform health, and oversee subscriptions across STAR PLATFORM.</p>
                </div>
                <div class="sa-row-actions">
                    <button type="button" class="btn btn-ghost" id="sa-dash-refresh">🔄 Refresh</button>
                    <button type="button" class="btn btn-primary" data-jump="sa-add-school">➕ Register New School</button>
                </div>
            </section>

            <div id="sa-dash-banner"></div>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">🏫</div><div><div class="kpi-value" id="sa-kpi-total">-</div><div class="kpi-label">Total Institutions</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="sa-kpi-active">-</div><div class="kpi-label" id="sa-kpi-suspended-sub">Active Schools</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">👥</div><div><div class="kpi-value" id="sa-kpi-users">-</div><div class="kpi-label">Platform Users</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">👑</div><div><div class="kpi-value" id="sa-kpi-subs">-</div><div class="kpi-label" id="sa-kpi-audit-sub">Active Subscriptions</div></div></div>
            </section>

            <section class="grid-2-1">
                <div class="glass-card">
                    <div class="card-header"><h3>📊 Platform Quick Actions</h3></div>
                    <div class="card-body">
                        <div class="quick-actions-grid">
                            <button type="button" class="quick-tile" data-jump="sa-add-school"><span class="qt-icon">🏫</span><span>Add School</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-schools"><span class="qt-icon">📋</span><span>Manage Schools</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-subscriptions"><span class="qt-icon">👑</span><span>Subscriptions</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-payments"><span class="qt-icon">💳</span><span>Payments</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-audit"><span class="qt-icon">🛡️</span><span>Audit Logs</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-support"><span class="qt-icon">🎧</span><span>Support Tickets</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-feedback"><span class="qt-icon">💬</span><span>User Feedback</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-settings"><span class="qt-icon">⚙️</span><span>System Settings</span></button>
                        </div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header">
                        <h3>🕒 Recent Platform Activity</h3>
                        <button type="button" class="btn btn-ghost btn-sm" data-jump="sa-audit">View All →</button>
                    </div>
                    <div class="card-body" id="sa-dash-activity">
                        <div class="empty-state">Loading recent platform activity...</div>
                    </div>
                </div>
            </section>
        `,
        bind: (root) => {
            root.querySelectorAll("[data-jump]").forEach((b) => {
                b.addEventListener("click", () => onNavigate(b.dataset.jump));
            });

            const banner = root.querySelector("#sa-dash-banner");
            const refreshBtn = root.querySelector("#sa-dash-refresh");
            const activityEl = root.querySelector("#sa-dash-activity");

            async function loadDashboard() {
                refreshBtn.disabled = true;
                banner.innerHTML = "";
                try {
                    const res = await apiRequest("/super-admin/dashboard");
                    const d = res.data || {};
                    root.querySelector("#sa-kpi-total").textContent = String(d.totalInstitutions ?? 0);
                    root.querySelector("#sa-kpi-active").textContent = String(d.activeInstitutions ?? 0);
                    root.querySelector("#sa-kpi-suspended-sub").textContent =
                        `Active Schools (${d.suspendedInstitutions ?? 0} Suspended)`;
                    root.querySelector("#sa-kpi-users").textContent = String(d.totalUsers ?? 0);
                    root.querySelector("#sa-kpi-subs").textContent = String(d.activeSubscriptions ?? 0);
                    root.querySelector("#sa-kpi-audit-sub").textContent =
                        `Active Subscriptions (${d.todayAuditActivities ?? 0} Events Today)`;

                    const recent = d.recentActivities || [];
                    if (recent.length === 0) {
                        activityEl.innerHTML = `<div class="empty-state">No audit activity recorded yet.</div>`;
                    } else {
                        activityEl.innerHTML = recent.map((a) => `
                            <div class="sa-activity-row">
                                <div>
                                    <div class="sa-activity-action">${escapeHtml(a.action)}</div>
                                    <div class="sa-activity-reason">${escapeHtml(a.reason || a.entityType || "-")}</div>
                                    <div class="sa-activity-time">${escapeHtml(formatDateTime(a.createdAt))}</div>
                                </div>
                                ${auditLevelBadge(a.level)}
                            </div>
                        `).join("");
                    }
                } catch (err) {
                    banner.innerHTML = `<div class="sa-alert error" role="alert">Failed to load dashboard: ${escapeHtml(err.message)}</div>`;
                    activityEl.innerHTML = `<div class="empty-state">Unable to load activity feed.</div>`;
                    showToast(err.message, "error");
                } finally {
                    refreshBtn.disabled = false;
                }
            }

            refreshBtn.addEventListener("click", loadDashboard);
            loadDashboard();
        }
    };
}

// ==================== 2. INTERACTIVE SCHOOL MANAGEMENT ====================

async function renderSchoolsManager(onNavigate) {
    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>School Management</h2>
                    <p>Search, inspect, edit, suspend, reactivate, and manage media for all registered institutions.</p>
                </div>
                <div class="sa-row-actions">
                    <button type="button" class="btn btn-ghost" id="sa-sch-refresh">🔄 Refresh</button>
                    <button type="button" class="btn btn-primary" data-jump="sa-add-school">➕ Add New School</button>
                </div>
            </section>

            <div id="sa-sch-banner"></div>

            <div class="glass-card">
                <div class="card-header">
                    <h3>🔍 Filter Registered Institutions</h3>
                    <span class="badge badge-info" id="sa-sch-count">Loading...</span>
                </div>
                <div class="card-body">
                    <div class="sa-filter-grid">
                        <div class="form-group">
                            <label class="form-label" for="sa-sch-search">Search Name / Code / District</label>
                            <input type="search" class="form-control" id="sa-sch-search" placeholder="Search schools...">
                        </div>
                        <div class="form-group">
                            <label class="form-label" for="sa-sch-type">Institution Type</label>
                            <select class="form-control" id="sa-sch-type">
                                <option value="">All Types</option>
                                ${INSTITUTION_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                            </select>
                        </div>
                        <div class="form-group">
                            <label class="form-label" for="sa-sch-status">Status</label>
                            <select class="form-control" id="sa-sch-status">
                                <option value="">All Statuses</option>
                                ${INSTITUTION_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                            </select>
                        </div>
                        <div class="form-group" style="display:flex;align-items:flex-end;">
                            <button type="button" class="btn btn-primary btn-block" id="sa-sch-apply">Apply Filters</button>
                        </div>
                    </div>

                    <div id="sa-sch-table-wrap">
                        <div class="empty-state">Loading registered schools...</div>
                    </div>

                    <div class="sa-pagination" id="sa-sch-pagination" hidden>
                        <button type="button" class="btn btn-ghost btn-sm" id="sa-sch-prev">← Previous</button>
                        <span id="sa-sch-page-info">Page 1 of 1</span>
                        <button type="button" class="btn btn-ghost btn-sm" id="sa-sch-next">Next →</button>
                    </div>
                </div>
            </div>

            <div class="glass-card" id="sa-sch-detail-card" hidden>
                <div class="card-header">
                    <h3 id="sa-sch-detail-title">🏫 Manage School</h3>
                    <div class="sa-row-actions">
                        <span id="sa-sch-detail-badge"></span>
                        <button type="button" class="btn btn-ghost btn-sm" id="sa-sch-detail-close">✕ Close</button>
                    </div>
                </div>
                <div class="card-body">
                    <div class="sa-meta-strip" id="sa-sch-detail-meta"></div>

                    <div class="grid-2">
                        <div>
                            <h4 class="sa-section-title">✏️ Edit Institution Profile</h4>
                            <form id="sa-sch-edit-form" novalidate>
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label">School Name <span class="req">*</span></label>
                                        <input class="form-control" name="institutionName" id="sa-ed-name" required maxlength="255">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label">Institution Type</label>
                                        <select class="form-control" name="institutionType" id="sa-ed-type">
                                            ${INSTITUTION_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label">Official Email</label>
                                        <input class="form-control" type="email" name="email" id="sa-ed-email">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label">Phone Number</label>
                                        <input class="form-control" name="phoneNumber" id="sa-ed-phone" maxlength="30">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label">District</label>
                                        <input class="form-control" name="district" id="sa-ed-district" maxlength="100">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label">Website</label>
                                        <input class="form-control" name="website" id="sa-ed-website" maxlength="255">
                                    </div>
                                    <div class="form-group full-width">
                                        <label class="form-label">School Motto</label>
                                        <input class="form-control" name="motto" id="sa-ed-motto" maxlength="255">
                                    </div>
                                    <div class="form-group full-width">
                                        <label class="form-label">Physical Address</label>
                                        <input class="form-control" name="physicalAddress" id="sa-ed-address">
                                    </div>
                                </div>
                                <button type="submit" class="btn btn-success" id="sa-ed-save-btn">💾 Save School Changes</button>
                            </form>
                        </div>

                        <div>
                            <h4 class="sa-section-title">🚦 Lifecycle Status (Suspend / Activate)</h4>
                            <div class="form-group">
                                <label class="form-label" for="sa-status-reason">Audit Reason (Optional)</label>
                                <input class="form-control" id="sa-status-reason" maxlength="500" placeholder="e.g. Compliance review or renewal confirmed">
                            </div>
                            <div class="sa-row-actions" style="margin-bottom:var(--space-5);">
                                <button type="button" class="btn btn-danger" id="sa-btn-suspend">⏸️ Suspend School</button>
                                <button type="button" class="btn btn-success" id="sa-btn-activate">▶️ Activate School</button>
                                <button type="button" class="btn btn-ghost" data-jump="sa-subscriptions">👑 Manage Subscription</button>
                            </div>

                            <h4 class="sa-section-title">🖼️ Upload Official School Logo</h4>
                            <form id="sa-logo-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="sa-logo-file">Logo Image (PNG, JPEG, or WebP)</label>
                                    <input class="form-control" type="file" id="sa-logo-file" accept="image/png,image/jpeg,image/webp" required>
                                </div>
                                <button type="submit" class="btn btn-primary btn-sm" id="sa-logo-btn">⬆️ Upload Logo</button>
                            </form>

                            <hr style="border:none;border-top:1px solid var(--border-subtle);margin:16px 0;">

                            <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;">
                                <h4 style="margin:0;color:var(--royal-blue-900);">🖼️ School Photo Gallery (Max 5)</h4>
                                <span class="badge badge-info" id="sa-gallery-count">0 / 5</span>
                            </div>
                            <div id="sa-gallery-grid" class="settings-gallery-grid" style="margin-bottom:12px;">
                                <div class="empty-state">No gallery photos uploaded yet.</div>
                            </div>
                            <form id="sa-gallery-form">
                                <div class="form-group">
                                    <label class="form-label" for="sa-gallery-file">Add School Gallery Photo (PNG, JPEG, or WebP — up to 5 MB)</label>
                                    <input class="form-control" type="file" id="sa-gallery-file" accept="image/png,image/jpeg,image/webp" required>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="sa-gallery-caption">Caption (Optional)</label>
                                    <input class="form-control" type="text" id="sa-gallery-caption" maxlength="200" placeholder="e.g. Main Administration Block">
                                </div>
                                <button type="submit" class="btn btn-success btn-sm" id="sa-gallery-btn">🖼️ Add Photo to Gallery</button>
                            </form>
                        </div>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => {
            root.querySelectorAll("[data-jump]").forEach((b) => {
                b.addEventListener("click", () => onNavigate(b.dataset.jump));
            });

            const state = { page: 0, size: 15, totalPages: 1, selectedId: null, selected: null };
            const banner = root.querySelector("#sa-sch-banner");
            const countBadge = root.querySelector("#sa-sch-count");
            const searchInput = root.querySelector("#sa-sch-search");
            const typeSelect = root.querySelector("#sa-sch-type");
            const statusSelect = root.querySelector("#sa-sch-status");
            const tableWrap = root.querySelector("#sa-sch-table-wrap");
            const pagBar = root.querySelector("#sa-sch-pagination");
            const pageInfo = root.querySelector("#sa-sch-page-info");
            const prevBtn = root.querySelector("#sa-sch-prev");
            const nextBtn = root.querySelector("#sa-sch-next");

            const detailCard = root.querySelector("#sa-sch-detail-card");
            const detailTitle = root.querySelector("#sa-sch-detail-title");
            const detailBadge = root.querySelector("#sa-sch-detail-badge");
            const detailMeta = root.querySelector("#sa-sch-detail-meta");
            const editForm = root.querySelector("#sa-sch-edit-form");
            const statusReason = root.querySelector("#sa-status-reason");
            const suspendBtn = root.querySelector("#sa-btn-suspend");
            const activateBtn = root.querySelector("#sa-btn-activate");
            const logoForm = root.querySelector("#sa-logo-form");
            const logoFile = root.querySelector("#sa-logo-file");
            const galleryCount = root.querySelector("#sa-gallery-count");
            const galleryGrid = root.querySelector("#sa-gallery-grid");
            const galleryForm = root.querySelector("#sa-gallery-form");
            const galleryFile = root.querySelector("#sa-gallery-file");
            const galleryCaption = root.querySelector("#sa-gallery-caption");
            const galleryBtn = root.querySelector("#sa-gallery-btn");

            function showBanner(type, msg) {
                banner.innerHTML = msg ? `<div class="sa-alert ${escapeHtml(type)}" role="alert">${escapeHtml(msg)}</div>` : "";
            }

            async function loadSchools(targetPage = 0) {
                state.page = Math.max(0, targetPage);
                tableWrap.innerHTML = `<div class="empty-state">Loading institutions...</div>`;
                const params = new URLSearchParams({ page: String(state.page), size: String(state.size) });
                if (typeSelect.value) params.set("type", typeSelect.value);
                if (statusSelect.value) params.set("status", statusSelect.value);
                if (searchInput.value.trim()) params.set("search", searchInput.value.trim());

                try {
                    const res = await apiRequest(`/super-admin/institutions?${params.toString()}`);
                    const paged = parsePagination(res.data);
                    state.totalPages = Math.max(1, paged.totalPages);
                    countBadge.textContent = `${paged.totalElements} school${paged.totalElements === 1 ? "" : "s"}`;

                    if (paged.items.length === 0) {
                        tableWrap.innerHTML = `<div class="empty-state">No registered institutions match the current filter.</div>`;
                        pagBar.hidden = true;
                        return;
                    }

                    tableWrap.innerHTML = `
                        <div class="table-responsive">
                            <table class="data-table">
                                <thead>
                                    <tr>
                                        <th>Code</th>
                                        <th>Institution Name</th>
                                        <th>Type</th>
                                        <th>District</th>
                                        <th>Members</th>
                                        <th>Subscription</th>
                                        <th>Status</th>
                                        <th>Actions</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    ${paged.items.map((s) => `
                                        <tr>
                                            <td><strong>${escapeHtml(s.institutionCode)}</strong></td>
                                            <td>
                                                <strong>${escapeHtml(s.institutionName)}</strong>
                                                <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(s.email || "-")}</div>
                                            </td>
                                            <td>${escapeHtml(s.institutionType)}</td>
                                            <td>${escapeHtml(s.district || "-")}</td>
                                            <td><span class="badge badge-info">${s.memberCount ?? 0}</span></td>
                                            <td>
                                                ${s.subscription
                                                    ? `<span class="badge ${s.subscription.expiredFallbackToFree ? "badge-warning" : "badge-success"}">${escapeHtml(s.subscription.planName)}</span>`
                                                    : `<span class="badge badge-warning">None</span>`}
                                            </td>
                                            <td>${institutionStatusBadge(s.status)}</td>
                                            <td>
                                                <button type="button" class="btn btn-primary btn-sm" data-sa-manage="${escapeHtml(s.id)}">⚙️ Manage</button>
                                            </td>
                                        </tr>
                                    `).join("")}
                                </tbody>
                            </table>
                        </div>
                    `;

                    tableWrap.querySelectorAll("[data-sa-manage]").forEach((btn) => {
                        btn.addEventListener("click", () => openSchoolDetail(btn.dataset.saManage));
                    });

                    pagBar.hidden = state.totalPages <= 1;
                    pageInfo.textContent = `Page ${state.page + 1} of ${state.totalPages}`;
                    prevBtn.disabled = state.page <= 0;
                    nextBtn.disabled = state.page >= state.totalPages - 1;
                } catch (err) {
                    showBanner("error", `Failed to load schools: ${err.message}`);
                    tableWrap.innerHTML = `<div class="empty-state">Unable to load institutions.</div>`;
                }
            }

            async function openSchoolDetail(id) {
                state.selectedId = id;
                detailCard.hidden = false;
                detailMeta.innerHTML = `<span>Loading overview...</span>`;
                try {
                    const res = await apiRequest(`/super-admin/institutions/${encodeURIComponent(id)}/overview`);
                    const s = res.data;
                    state.selected = s;
                    detailTitle.textContent = `🏫 ${s.institutionName} (${s.institutionCode})`;
                    detailBadge.innerHTML = institutionStatusBadge(s.status);
                    detailMeta.innerHTML = `
                        <span><strong>Members:</strong> ${s.memberCount ?? 0}</span>
                        <span><strong>Subscription:</strong> ${escapeHtml(s.subscription ? `${s.subscription.planName} (${s.subscription.status})` : "None")}</span>
                        <span><strong>Photos:</strong> ${(s.photos || []).length}</span>
                        <span><strong>Registered:</strong> ${escapeHtml(formatDateTime(s.createdAt))}</span>
                    `;

                    root.querySelector("#sa-ed-name").value = s.institutionName || "";
                    root.querySelector("#sa-ed-type").value = s.institutionType || "PRIMARY";
                    root.querySelector("#sa-ed-email").value = s.email || "";
                    root.querySelector("#sa-ed-phone").value = s.phoneNumber || "";
                    root.querySelector("#sa-ed-district").value = s.district || "";
                    root.querySelector("#sa-ed-website").value = s.website || "";
                    root.querySelector("#sa-ed-motto").value = s.motto || "";
                    root.querySelector("#sa-ed-address").value = s.physicalAddress || "";

                    suspendBtn.disabled = s.status === "SUSPENDED";
                    activateBtn.disabled = s.status === "ACTIVE";
                    renderSchoolGallery(s);
                    detailCard.scrollIntoView({ behavior: "smooth", block: "nearest" });
                } catch (err) {
                    showBanner("error", `Could not load school overview: ${err.message}`);
                }
            }

            async function renderSchoolGallery(school) {
                const photos = school?.photos || [];
                galleryCount.textContent = `${photos.length} / 5`;
                galleryBtn.disabled = photos.length >= 5;
                if (photos.length === 0) {
                    galleryGrid.innerHTML = `<div class="empty-state">No gallery photos uploaded for this school yet.</div>`;
                    return;
                }
                galleryGrid.innerHTML = photos.map((p) => `
                    <div class="settings-gallery-item" data-sa-photo-id="${escapeHtml(p.id)}">
                        <div class="settings-gallery-img-wrap" data-sa-photo-slot="${escapeHtml(p.id)}">
                            <span style="font-size:0.78rem;color:var(--text-muted);">Loading...</span>
                        </div>
                        <div class="settings-gallery-meta">
                            <span class="settings-gallery-caption">${escapeHtml(p.caption || "School photo")}</span>
                            <button type="button" class="btn btn-danger btn-sm sa-del-photo-btn" data-photo-id="${escapeHtml(p.id)}">🗑️</button>
                        </div>
                    </div>
                `).join("");

                photos.forEach((p) => {
                    const slot = galleryGrid.querySelector(`[data-sa-photo-slot="${CSS.escape(p.id)}"]`);
                    if (!slot) return;
                    fetchAuthorizedBlobUrl(`/institutions/${encodeURIComponent(school.id)}/media/photos/${encodeURIComponent(p.id)}`)
                        .then((url) => {
                            if (url && slot.isConnected) {
                                slot.innerHTML = `<img src="${url}" alt="${escapeHtml(p.caption || "School photo")}" style="width:100%;height:110px;object-fit:cover;border-radius:8px;">`;
                            } else if (slot.isConnected) {
                                slot.innerHTML = `<span style="font-size:0.78rem;color:var(--text-muted);">Preview unavailable</span>`;
                            }
                        }).catch(() => {});
                });

                galleryGrid.querySelectorAll(".sa-del-photo-btn").forEach((btn) => {
                    btn.addEventListener("click", () => {
                        const photoId = btn.dataset.photoId;
                        showModal({
                            type: "danger",
                            title: "Delete School Gallery Photo?",
                            message: "This photograph will be permanently removed from the school's gallery.",
                            confirmText: "Delete Photo",
                            onConfirm: async () => {
                                try {
                                    await apiRequest(`/super-admin/institutions/${encodeURIComponent(school.id)}/photos/${encodeURIComponent(photoId)}`, {
                                        method: "DELETE"
                                    });
                                    showBanner("success", "School gallery photograph deleted.");
                                    showToast("Photo deleted!", "success");
                                    await openSchoolDetail(school.id);
                                } catch (err) {
                                    showBanner("error", err.message);
                                    showToast(err.message, "error");
                                }
                            }
                        });
                    });
                });
            }

            editForm.addEventListener("submit", async (e) => {
                e.preventDefault();
                if (!state.selectedId) return;
                const payload = Object.fromEntries(new FormData(editForm).entries());
                Object.keys(payload).forEach((k) => { if (payload[k] === "") payload[k] = null; });
                const btn = root.querySelector("#sa-ed-save-btn");
                btn.disabled = true;
                try {
                    await apiRequest(`/super-admin/institutions/${encodeURIComponent(state.selectedId)}`, {
                        method: "PATCH",
                        body: JSON.stringify(payload)
                    });
                    showBanner("success", "School profile updated successfully.");
                    showToast("School updated!", "success");
                    await Promise.all([loadSchools(state.page), openSchoolDetail(state.selectedId)]);
                } catch (err) {
                    showBanner("error", err.message);
                    showToast(err.message, "error");
                } finally {
                    btn.disabled = false;
                }
            });

            function confirmStatusChange(action) {
                if (!state.selectedId || !state.selected) return;
                const isSuspend = action === "suspend";
                showModal({
                    type: isSuspend ? "danger" : "success",
                    title: isSuspend ? `Suspend ${state.selected.institutionName}?` : `Activate ${state.selected.institutionName}?`,
                    message: isSuspend
                        ? "Users in this school will be blocked from signing in while the institution is suspended."
                        : "This will restore active platform access for this school's members.",
                    confirmText: isSuspend ? "Suspend School" : "Activate School",
                    onConfirm: async () => {
                        try {
                            await apiRequest(`/super-admin/institutions/${encodeURIComponent(state.selectedId)}/${action}`, {
                                method: "PATCH",
                                body: JSON.stringify({ reason: statusReason.value.trim() || null })
                            });
                            statusReason.value = "";
                            showBanner("success", `School ${isSuspend ? "suspended" : "activated"} successfully.`);
                            showToast(`School ${isSuspend ? "suspended" : "activated"}!`, "success");
                            await Promise.all([loadSchools(state.page), openSchoolDetail(state.selectedId)]);
                        } catch (err) {
                            showBanner("error", err.message);
                            showToast(err.message, "error");
                        }
                    }
                });
            }

            suspendBtn.addEventListener("click", () => confirmStatusChange("suspend"));
            activateBtn.addEventListener("click", () => confirmStatusChange("activate"));

            logoForm.addEventListener("submit", async (e) => {
                e.preventDefault();
                if (!state.selectedId || !logoFile.files?.[0]) {
                    showToast("Please choose an image file first.", "error");
                    return;
                }
                const fd = new FormData();
                fd.append("file", logoFile.files[0]);
                const btn = root.querySelector("#sa-logo-btn");
                btn.disabled = true;
                try {
                    await apiRequest(`/super-admin/institutions/${encodeURIComponent(state.selectedId)}/logo`, {
                        method: "POST",
                        body: fd
                    });
                    logoForm.reset();
                    showBanner("success", "School logo uploaded successfully.");
                    showToast("School logo updated!", "success");
                    await openSchoolDetail(state.selectedId);
                } catch (err) {
                    showBanner("error", err.message);
                    showToast(err.message, "error");
                } finally {
                    btn.disabled = false;
                }
            });

            galleryForm.addEventListener("submit", async (e) => {
                e.preventDefault();
                if (!state.selectedId || !galleryFile.files?.[0]) {
                    showToast("Please select a gallery image first.", "error");
                    return;
                }
                const fd = new FormData();
                fd.append("file", galleryFile.files[0]);
                const caption = galleryCaption.value.trim();
                const query = caption ? `?caption=${encodeURIComponent(caption)}` : "";
                galleryBtn.disabled = true;
                galleryBtn.textContent = "⏳ Uploading...";
                try {
                    await apiRequest(`/super-admin/institutions/${encodeURIComponent(state.selectedId)}/photos${query}`, {
                        method: "POST",
                        body: fd
                    });
                    galleryForm.reset();
                    showBanner("success", "School gallery photo uploaded successfully.");
                    showToast("Gallery photo added!", "success");
                    await openSchoolDetail(state.selectedId);
                } catch (err) {
                    showBanner("error", err.message);
                    showToast(err.message, "error");
                } finally {
                    galleryBtn.disabled = (state.selected?.photos || []).length >= 5;
                    galleryBtn.textContent = "🖼️ Add Photo to Gallery";
                }
            });

            root.querySelector("#sa-sch-apply").addEventListener("click", () => loadSchools(0));
            root.querySelector("#sa-sch-refresh").addEventListener("click", () => loadSchools(state.page));
            searchInput.addEventListener("keydown", (e) => { if (e.key === "Enter") loadSchools(0); });
            typeSelect.addEventListener("change", () => loadSchools(0));
            statusSelect.addEventListener("change", () => loadSchools(0));
            prevBtn.addEventListener("click", () => loadSchools(state.page - 1));
            nextBtn.addEventListener("click", () => loadSchools(state.page + 1));
            root.querySelector("#sa-sch-detail-close").addEventListener("click", () => { detailCard.hidden = true; });

            loadSchools(0);
        }
    };
}

// ==================== 3. ADD NEW SCHOOL ====================

async function renderAddSchoolForm(onNavigate) {
    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Add New School</h2>
                    <p>Register a new educational institution, provision its initial School Admin, and assign a live subscription package.</p>
                </div>
                <button type="button" class="btn btn-ghost" data-jump="sa-schools">← Back to Schools</button>
            </section>

            <section class="grid-2-1">
                <div class="glass-card">
                    <div class="card-header"><h3>➕ School Registration Details</h3></div>
                    <div class="card-body">
                        <form id="add-school-form" class="form-grid">
                            <div class="form-group">
                                <label class="form-label">School Code <span class="req">*</span></label>
                                <input class="form-control" name="institutionCode" id="f-code" required minlength="2" maxlength="50" placeholder="e.g. KSA or GVSS">
                            </div>
                            <div class="form-group">
                                <label class="form-label">School Name <span class="req">*</span></label>
                                <input class="form-control" name="institutionName" id="f-name" required maxlength="255" placeholder="Enter official school name">
                            </div>
                            <div class="form-group">
                                <label class="form-label">Institution Type <span class="req">*</span></label>
                                <select class="form-control" name="institutionType" id="f-type" required>
                                    ${INSTITUTION_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label">District</label>
                                <input class="form-control" name="district" id="f-district" maxlength="100" placeholder="e.g. Kampala">
                            </div>
                            <div class="form-group">
                                <label class="form-label">Official Email <span class="req">*</span></label>
                                <input class="form-control" type="email" name="email" id="f-email" required placeholder="info@school.ac.ug">
                            </div>
                            <div class="form-group">
                                <label class="form-label">Phone Number</label>
                                <input class="form-control" name="phoneNumber" id="f-phone" maxlength="30" placeholder="+256 700 123 456">
                            </div>
                            <div class="form-group full-width">
                                <label class="form-label">School Motto</label>
                                <input class="form-control" name="motto" id="f-motto" maxlength="255" placeholder="Together for Academic Excellence">
                            </div>
                            <div class="form-group">
                                <label class="form-label">School Admin First Name</label>
                                <input class="form-control" name="adminFirstName" placeholder="e.g. Sarah">
                            </div>
                            <div class="form-group">
                                <label class="form-label">School Admin Last Name</label>
                                <input class="form-control" name="adminLastName" placeholder="e.g. Namukasa">
                            </div>
                            <div class="form-group">
                                <label class="form-label">School Admin Email (Optional)</label>
                                <input class="form-control" type="email" name="adminEmail" placeholder="admin@school.ac.ug">
                            </div>
                            <div class="form-group">
                                <label class="form-label">School Admin Password</label>
                                <input class="form-control" type="password" name="adminPassword" minlength="8" placeholder="Minimum 8 characters">
                            </div>
                            <div class="form-group">
                                <label class="form-label">Subscription Package <span class="req">*</span></label>
                                <select class="form-control" name="subscriptionPlanCode" id="f-plan">
                                    <option value="">Loading live plans...</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label">Duration (Days)</label>
                                <input class="form-control" type="number" name="subscriptionDurationDays" min="1" value="365">
                            </div>
                            <div class="form-actions full-width">
                                <button type="submit" class="btn btn-primary" id="f-submit-btn">💾 Register School</button>
                                <button type="reset" class="btn btn-danger">🔄 Reset Form</button>
                            </div>
                        </form>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header"><h3>👁️ Live School Preview</h3></div>
                    <div class="card-body">
                        <div class="preview-sheet" style="text-align:center;">
                            <img src="${APP_CONFIG.BRAND_LOGO_PATH}" alt="STAR PLATFORM" style="width:92px;border-radius:10px;margin-bottom:8px;">
                            <h3 id="prev-name" style="margin:4px 0;color:#0d47a1;">School Name</h3>
                            <p id="prev-type" style="margin:0 0 8px;font-size:0.84rem;color:#5b708b;">PRIMARY</p>
                            <p id="prev-motto" style="font-style:italic;color:#d50000;font-size:0.86rem;">"School Motto"</p>
                            <div style="text-align:left;font-size:0.84rem;margin-top:12px;line-height:1.8;">
                                <div>📍 Location: <strong id="prev-loc">Kampala, UG</strong></div>
                                <div>📞 Phone: <strong id="prev-phone">-</strong></div>
                                <div>✉️ Email: <strong id="prev-email">-</strong></div>
                            </div>
                            <div style="margin-top:14px;"><span class="badge badge-success">✅ Status: Active</span></div>
                        </div>
                    </div>
                </div>
            </section>
        `,
        bind: (root) => {
            root.querySelectorAll("[data-jump]").forEach((b) => {
                b.addEventListener("click", () => onNavigate(b.dataset.jump));
            });

            const planSelect = root.querySelector("#f-plan");
            apiRequest("/subscription/plans")
                .then((res) => {
                    const plans = res.data || [];
                    if (plans.length === 0) {
                        planSelect.innerHTML = `<option value="">No plans available</option>`;
                    } else {
                        planSelect.innerHTML = plans.map((p) => `
                            <option value="${escapeHtml(p.planCode)}">
                                ${escapeHtml(p.planName)} (${escapeHtml(formatMoney(p.priceAmount, p.currencyCode))} / ${escapeHtml(p.billingInterval)})
                            </option>
                        `).join("");
                    }
                })
                .catch((err) => {
                    planSelect.innerHTML = `<option value="">Failed to load plans</option>`;
                    showToast(err.message, "error");
                });

            const syncPreview = () => {
                root.querySelector("#prev-name").textContent = root.querySelector("#f-name").value || "School Name";
                root.querySelector("#prev-type").textContent = root.querySelector("#f-type").value;
                root.querySelector("#prev-motto").textContent = `"${root.querySelector("#f-motto").value || "Together for Academic Excellence"}"`;
                root.querySelector("#prev-loc").textContent = `${root.querySelector("#f-district").value || "Kampala"}, UG`;
                root.querySelector("#prev-phone").textContent = root.querySelector("#f-phone").value || "-";
                root.querySelector("#prev-email").textContent = root.querySelector("#f-email").value || "-";
            };
            root.querySelectorAll("#add-school-form input, #add-school-form select").forEach((el) => {
                el.addEventListener("input", syncPreview);
            });

            root.querySelector("#add-school-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                const payload = Object.fromEntries(new FormData(e.target).entries());
                Object.keys(payload).forEach((k) => { if (payload[k] === "") delete payload[k]; });
                if (payload.subscriptionDurationDays) {
                    payload.subscriptionDurationDays = Number(payload.subscriptionDurationDays);
                }
                const btn = root.querySelector("#f-submit-btn");
                btn.disabled = true;
                try {
                    await apiRequest("/super-admin/institutions", {
                        method: "POST",
                        body: JSON.stringify(payload)
                    });
                    showModal({
                        type: "success",
                        title: "School Registered!",
                        message: `${payload.institutionName} has been onboarded to STAR PLATFORM.`,
                        onConfirm: () => onNavigate("sa-schools")
                    });
                } catch (err) {
                    showModal({ type: "danger", title: "Registration Error", message: err.message });
                } finally {
                    btn.disabled = false;
                }
            });
        }
    };
}

// ==================== 4. INTERACTIVE SUBSCRIPTIONS & PLANS ====================

async function renderSubscriptionsManager() {
    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Subscriptions &amp; Plans</h2>
                    <p>Manage platform packages, assign or renew institutional subscriptions, and inspect effective entitlements.</p>
                </div>
                <button type="button" class="btn btn-ghost" id="sa-sub-refresh">🔄 Refresh</button>
            </section>

            <div id="sa-sub-banner"></div>

            <div class="glass-card">
                <div class="card-header">
                    <h3>👑 Platform Subscription Plans</h3>
                    <span class="badge badge-info" id="sa-plans-badge">Loading...</span>
                </div>
                <div class="card-body" id="sa-plans-grid">
                    <div class="empty-state">Loading subscription plans...</div>
                </div>
            </div>

            <div class="grid-2">
                <div class="glass-card">
                    <div class="card-header"><h3>🔄 Assign or Renew School Subscription</h3></div>
                    <div class="card-body">
                        <form id="sa-assign-sub-form" novalidate>
                            <div class="form-group">
                                <label class="form-label" for="sa-sub-school">Target School <span class="req">*</span></label>
                                <select class="form-control" id="sa-sub-school" name="institutionId" required>
                                    <option value="">Loading schools...</option>
                                </select>
                            </div>
                            <div id="sa-sub-current-note" class="sa-meta-strip" hidden></div>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label" for="sa-sub-plan">Plan <span class="req">*</span></label>
                                    <select class="form-control" id="sa-sub-plan" name="planCode" required>
                                        <option value="">Loading plans...</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="sa-sub-days">Duration (Days) <span class="req">*</span></label>
                                    <input class="form-control" type="number" id="sa-sub-days" name="durationDays" min="1" value="365" required>
                                </div>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="sa-sub-reason">Audit Reason (Optional)</label>
                                <input class="form-control" id="sa-sub-reason" name="reason" placeholder="e.g. Annual renewal paid via bank transfer">
                            </div>
                            <div class="sa-row-actions">
                                <button type="submit" class="btn btn-primary" id="sa-sub-submit-btn">💾 Assign / Renew Subscription</button>
                                <button type="button" class="btn btn-ghost" id="sa-sub-ent-btn">🔍 View Entitlements</button>
                            </div>
                        </form>
                        <div id="sa-entitlements-box" style="margin-top:var(--space-4);" hidden></div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header"><h3>➕ Create New Subscription Plan</h3></div>
                    <div class="card-body">
                        <form id="sa-create-plan-form" novalidate>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label">Plan Code <span class="req">*</span></label>
                                    <input class="form-control" name="planCode" required maxlength="50" placeholder="e.g. ENTERPRISE_UG">
                                </div>
                                <div class="form-group">
                                    <label class="form-label">Plan Name <span class="req">*</span></label>
                                    <input class="form-control" name="planName" required maxlength="100" placeholder="e.g. Enterprise Network">
                                </div>
                                <div class="form-group">
                                    <label class="form-label">Price Amount <span class="req">*</span></label>
                                    <input class="form-control" type="number" name="priceAmount" min="0" step="1000" required placeholder="2500000">
                                </div>
                                <div class="form-group">
                                    <label class="form-label">Currency (3-letter) <span class="req">*</span></label>
                                    <input class="form-control" name="currencyCode" value="UGX" minlength="3" maxlength="3" required>
                                </div>
                                <div class="form-group full-width">
                                    <label class="form-label">Billing Interval <span class="req">*</span></label>
                                    <select class="form-control" name="billingInterval" required>
                                        ${BILLING_INTERVALS.map((b) => `<option value="${b.value}">${escapeHtml(b.label)}</option>`).join("")}
                                    </select>
                                </div>
                                <div class="form-group full-width">
                                    <label class="form-label">Description</label>
                                    <textarea class="form-control" name="description" rows="2" placeholder="Describe included features and limits..."></textarea>
                                </div>
                            </div>
                            <button type="submit" class="btn btn-success" id="sa-create-plan-btn">➕ Create Plan</button>
                        </form>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => {
            const state = { plans: [], schools: [] };
            const banner = root.querySelector("#sa-sub-banner");
            const plansBadge = root.querySelector("#sa-plans-badge");
            const plansGrid = root.querySelector("#sa-plans-grid");
            const schoolSelect = root.querySelector("#sa-sub-school");
            const planSelect = root.querySelector("#sa-sub-plan");
            const currentNote = root.querySelector("#sa-sub-current-note");
            const entBox = root.querySelector("#sa-entitlements-box");

            function showBanner(type, msg) {
                banner.innerHTML = msg ? `<div class="sa-alert ${escapeHtml(type)}" role="alert">${escapeHtml(msg)}</div>` : "";
            }

            function syncSelectedSchoolNote() {
                const school = state.schools.find((s) => s.id === schoolSelect.value);
                entBox.hidden = true;
                if (!school) {
                    currentNote.hidden = true;
                    return;
                }
                currentNote.hidden = false;
                if (school.subscription) {
                    const sub = school.subscription;
                    currentNote.innerHTML = `
                        <span><strong>Current Plan:</strong> ${escapeHtml(sub.planName)} (${escapeHtml(sub.planCode)})</span>
                        <span><strong>Status:</strong> ${escapeHtml(sub.status)}${sub.expiredFallbackToFree ? " (Free Fallback)" : ""}</span>
                        <span><strong>Ends:</strong> ${escapeHtml(formatDateTime(sub.endsAt))}</span>
                    `;
                } else {
                    currentNote.innerHTML = `<span>No active subscription yet — submitting will assign a new subscription.</span>`;
                }
            }

            async function loadAll() {
                showBanner("", "");
                try {
                    const [plansRes, schoolsRes] = await Promise.all([
                        apiRequest("/subscription/plans"),
                        apiRequest("/super-admin/institutions?page=0&size=100")
                    ]);
                    state.plans = plansRes.data || [];
                    state.schools = parsePagination(schoolsRes.data).items;

                    plansBadge.textContent = `${state.plans.length} plan${state.plans.length === 1 ? "" : "s"}`;
                    if (state.plans.length === 0) {
                        plansGrid.innerHTML = `<div class="empty-state">No subscription plans configured yet.</div>`;
                    } else {
                        plansGrid.innerHTML = `
                            <div class="grid-3">
                                ${state.plans.map((p) => `
                                    <div class="sa-plan-card">
                                        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;margin-bottom:8px;">
                                            <strong>${escapeHtml(p.planName)}</strong>
                                            <span class="badge badge-info">${escapeHtml(p.billingInterval)}</span>
                                        </div>
                                        <div class="sa-plan-price">${escapeHtml(formatMoney(p.priceAmount, p.currencyCode))}</div>
                                        <p style="font-size:0.84rem;color:var(--text-muted);margin:6px 0 10px;">${escapeHtml(p.description || "-")}</p>
                                        <span class="badge ${p.active ? "badge-success" : "badge-warning"}">Code: ${escapeHtml(p.planCode)}</span>
                                    </div>
                                `).join("")}
                            </div>
                        `;
                    }

                    const prevSchool = schoolSelect.value;
                    schoolSelect.innerHTML = state.schools.length === 0
                        ? `<option value="">No schools registered</option>`
                        : state.schools.map((s) => `<option value="${escapeHtml(s.id)}">${escapeHtml(s.institutionCode)} — ${escapeHtml(s.institutionName)}</option>`).join("");
                    if (prevSchool && state.schools.some((s) => s.id === prevSchool)) {
                        schoolSelect.value = prevSchool;
                    }

                    const prevPlan = planSelect.value;
                    planSelect.innerHTML = state.plans.length === 0
                        ? `<option value="">No plans</option>`
                        : state.plans.map((p) => `<option value="${escapeHtml(p.planCode)}">${escapeHtml(p.planName)} (${escapeHtml(p.planCode)})</option>`).join("");
                    if (prevPlan && state.plans.some((p) => p.planCode === prevPlan)) {
                        planSelect.value = prevPlan;
                    }

                    syncSelectedSchoolNote();
                } catch (err) {
                    showBanner("error", `Failed to load subscriptions: ${err.message}`);
                }
            }

            schoolSelect.addEventListener("change", syncSelectedSchoolNote);

            root.querySelector("#sa-assign-sub-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                const school = state.schools.find((s) => s.id === schoolSelect.value);
                if (!school) {
                    showToast("Select a school first.", "error");
                    return;
                }
                const planCode = planSelect.value;
                const durationDays = Number(root.querySelector("#sa-sub-days").value || 365);
                const reason = root.querySelector("#sa-sub-reason").value.trim() || null;
                const btn = root.querySelector("#sa-sub-submit-btn");
                btn.disabled = true;
                try {
                    if (school.subscription?.id) {
                        await apiRequest(`/subscriptions/${encodeURIComponent(school.subscription.id)}/renew`, {
                            method: "POST",
                            body: JSON.stringify({ planCode, durationDays, reason })
                        });
                        showBanner("success", `Renewed ${school.institutionName} on ${planCode} for ${durationDays} days.`);
                    } else {
                        await apiRequest("/subscriptions", {
                            method: "POST",
                            body: JSON.stringify({ institutionId: school.id, planCode, durationDays, autoRenew: false, reason })
                        });
                        showBanner("success", `Assigned ${planCode} to ${school.institutionName} for ${durationDays} days.`);
                    }
                    showToast("Subscription updated!", "success");
                    root.querySelector("#sa-sub-reason").value = "";
                    await loadAll();
                } catch (err) {
                    showBanner("error", err.message);
                    showToast(err.message, "error");
                } finally {
                    btn.disabled = false;
                }
            });

            root.querySelector("#sa-sub-ent-btn").addEventListener("click", async () => {
                const schoolId = schoolSelect.value;
                if (!schoolId) return;
                entBox.hidden = false;
                entBox.innerHTML = `<div class="empty-state">Loading effective entitlements...</div>`;
                try {
                    const res = await apiRequest(`/institutions/${encodeURIComponent(schoolId)}/entitlements`);
                    const e = res.data;
                    const list = e.entitlements || [];
                    entBox.innerHTML = `
                        <div class="sa-meta-strip">
                            <span><strong>Effective Plan:</strong> ${escapeHtml(e.effectivePlanName)} (${escapeHtml(e.effectivePlanCode)})</span>
                            <span><strong>Free Fallback:</strong> ${e.usingFreeFallback ? "Yes" : "No"}</span>
                        </div>
                        ${list.length === 0
                            ? `<div class="empty-state">No explicit feature limits configured for this plan.</div>`
                            : `<div class="table-responsive"><table class="data-table"><thead><tr><th>Feature</th><th>Enabled</th><th>Limit</th></tr></thead><tbody>
                                ${list.map((f) => `<tr><td><code>${escapeHtml(f.featureCode)}</code></td><td>${f.enabled ? `<span class="badge badge-success">Yes</span>` : `<span class="badge badge-danger">No</span>`}</td><td>${f.limitValue != null ? escapeHtml(String(f.limitValue)) : "Unlimited"}</td></tr>`).join("")}
                              </tbody></table></div>`}
                    `;
                } catch (err) {
                    entBox.innerHTML = `<div class="sa-alert error">${escapeHtml(err.message)}</div>`;
                }
            });

            root.querySelector("#sa-create-plan-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                const fd = new FormData(e.target);
                const payload = {
                    planCode: String(fd.get("planCode") || "").trim().toUpperCase(),
                    planName: String(fd.get("planName") || "").trim(),
                    priceAmount: Number(fd.get("priceAmount") || 0),
                    currencyCode: String(fd.get("currencyCode") || "UGX").trim().toUpperCase(),
                    billingInterval: String(fd.get("billingInterval") || "YEARLY"),
                    description: String(fd.get("description") || "").trim() || null
                };
                const btn = root.querySelector("#sa-create-plan-btn");
                btn.disabled = true;
                try {
                    await apiRequest("/subscription/plans", {
                        method: "POST",
                        body: JSON.stringify(payload)
                    });
                    e.target.reset();
                    showBanner("success", `Subscription plan ${payload.planCode} created.`);
                    showToast("Plan created!", "success");
                    await loadAll();
                } catch (err) {
                    showBanner("error", err.message);
                    showToast(err.message, "error");
                } finally {
                    btn.disabled = false;
                }
            });

            root.querySelector("#sa-sub-refresh").addEventListener("click", loadAll);
            loadAll();
        }
    };
}

// ==================== 5. FILTERABLE AUDIT LOGS ====================

async function renderAuditLogsManager() {
    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Security Audit Logs</h2>
                    <p>Search and filter append-only platform and institutional audit events across STAR PLATFORM.</p>
                </div>
                <button type="button" class="btn btn-ghost" id="sa-aud-refresh">🔄 Refresh</button>
            </section>

            <div id="sa-aud-banner"></div>

            <div class="glass-card">
                <div class="card-header">
                    <h3>🛡️ Audit Trail Filters</h3>
                    <span class="badge badge-info" id="sa-aud-count">Loading...</span>
                </div>
                <div class="card-body">
                    <div class="sa-filter-grid">
                        <div class="form-group">
                            <label class="form-label" for="sa-aud-school">School</label>
                            <select class="form-control" id="sa-aud-school">
                                <option value="">All Schools &amp; Platform</option>
                            </select>
                        </div>
                        <div class="form-group">
                            <label class="form-label" for="sa-aud-level">Severity Level</label>
                            <select class="form-control" id="sa-aud-level">
                                <option value="">All Levels</option>
                                ${AUDIT_LEVELS.map((l) => `<option value="${l}">${l}</option>`).join("")}
                            </select>
                        </div>
                        <div class="form-group">
                            <label class="form-label" for="sa-aud-search">Search Action / Entity / Reason</label>
                            <input type="search" class="form-control" id="sa-aud-search" placeholder="e.g. INSTITUTION, PAYMENT, PORTAL...">
                        </div>
                        <div class="form-group" style="display:flex;align-items:flex-end;">
                            <button type="button" class="btn btn-primary btn-block" id="sa-aud-apply">Apply Filters</button>
                        </div>
                    </div>

                    <div id="sa-aud-table-wrap">
                        <div class="empty-state">Loading audit logs...</div>
                    </div>

                    <div class="sa-pagination" id="sa-aud-pagination" hidden>
                        <button type="button" class="btn btn-ghost btn-sm" id="sa-aud-prev">← Previous</button>
                        <span id="sa-aud-page-info">Page 1 of 1</span>
                        <button type="button" class="btn btn-ghost btn-sm" id="sa-aud-next">Next →</button>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => {
            const state = { page: 0, size: 25, totalPages: 1, schoolMap: new Map() };
            const banner = root.querySelector("#sa-aud-banner");
            const countBadge = root.querySelector("#sa-aud-count");
            const schoolSelect = root.querySelector("#sa-aud-school");
            const levelSelect = root.querySelector("#sa-aud-level");
            const searchInput = root.querySelector("#sa-aud-search");
            const tableWrap = root.querySelector("#sa-aud-table-wrap");
            const pagBar = root.querySelector("#sa-aud-pagination");
            const pageInfo = root.querySelector("#sa-aud-page-info");
            const prevBtn = root.querySelector("#sa-aud-prev");
            const nextBtn = root.querySelector("#sa-aud-next");

            async function loadSchoolFilter() {
                try {
                    const res = await apiRequest("/super-admin/institutions?page=0&size=100");
                    const items = parsePagination(res.data).items;
                    items.forEach((s) => state.schoolMap.set(s.id, `${s.institutionCode} — ${s.institutionName}`));
                    schoolSelect.innerHTML = `<option value="">All Schools &amp; Platform</option>` +
                        items.map((s) => `<option value="${escapeHtml(s.id)}">${escapeHtml(s.institutionCode)} — ${escapeHtml(s.institutionName)}</option>`).join("");
                } catch {
                    // Non-blocking filter enrichment
                }
            }

            async function loadLogs(targetPage = 0) {
                state.page = Math.max(0, targetPage);
                banner.innerHTML = "";
                tableWrap.innerHTML = `<div class="empty-state">Loading audit logs...</div>`;
                const params = new URLSearchParams({ page: String(state.page), size: String(state.size) });
                if (schoolSelect.value) params.set("institutionId", schoolSelect.value);
                if (levelSelect.value) params.set("level", levelSelect.value);
                if (searchInput.value.trim()) params.set("search", searchInput.value.trim());

                try {
                    const res = await apiRequest(`/super-admin/audit-logs?${params.toString()}`);
                    const paged = parsePagination(res.data);
                    state.totalPages = Math.max(1, paged.totalPages);
                    countBadge.textContent = `${paged.totalElements} event${paged.totalElements === 1 ? "" : "s"}`;

                    if (paged.items.length === 0) {
                        tableWrap.innerHTML = `<div class="empty-state">No audit logs match the selected filters.</div>`;
                        pagBar.hidden = true;
                        return;
                    }

                    tableWrap.innerHTML = `
                        <div class="table-responsive">
                            <table class="data-table">
                                <thead>
                                    <tr>
                                        <th>Timestamp</th>
                                        <th>School / Scope</th>
                                        <th>Action</th>
                                        <th>Entity</th>
                                        <th>Description / Reason</th>
                                        <th>Level</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    ${paged.items.map((l) => `
                                        <tr>
                                            <td style="white-space:nowrap;">${escapeHtml(formatDateTime(l.createdAt))}</td>
                                            <td>${escapeHtml(l.institutionId ? (state.schoolMap.get(l.institutionId) || l.institutionId.slice(0, 8)) : "Platform")}</td>
                                            <td><strong>${escapeHtml(l.action)}</strong></td>
                                            <td>${escapeHtml(l.entityType)}</td>
                                            <td>${escapeHtml(l.reason || "-")}</td>
                                            <td>${auditLevelBadge(l.level)}</td>
                                        </tr>
                                    `).join("")}
                                </tbody>
                            </table>
                        </div>
                    `;

                    pagBar.hidden = state.totalPages <= 1;
                    pageInfo.textContent = `Page ${state.page + 1} of ${state.totalPages}`;
                    prevBtn.disabled = state.page <= 0;
                    nextBtn.disabled = state.page >= state.totalPages - 1;
                } catch (err) {
                    banner.innerHTML = `<div class="sa-alert error" role="alert">Failed to load audit logs: ${escapeHtml(err.message)}</div>`;
                    tableWrap.innerHTML = `<div class="empty-state">Audit logs unavailable.</div>`;
                }
            }

            root.querySelector("#sa-aud-apply").addEventListener("click", () => loadLogs(0));
            root.querySelector("#sa-aud-refresh").addEventListener("click", () => loadLogs(state.page));
            schoolSelect.addEventListener("change", () => loadLogs(0));
            levelSelect.addEventListener("change", () => loadLogs(0));
            searchInput.addEventListener("keydown", (e) => { if (e.key === "Enter") loadLogs(0); });
            prevBtn.addEventListener("click", () => loadLogs(state.page - 1));
            nextBtn.addEventListener("click", () => loadLogs(state.page + 1));

            loadSchoolFilter().then(() => loadLogs(0));
        }
    };
}

// ==================== 6. INTERACTIVE SUPPORT TICKET RESOLUTION ====================

async function renderSuperAdminSupportManager() {
    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Help &amp; Support Management</h2>
                    <p>Review, prioritize, and resolve institutional support tickets across STAR PLATFORM.</p>
                </div>
                <button type="button" class="btn btn-ghost" id="sa-sup-refresh">🔄 Refresh</button>
            </section>

            <div id="sa-sup-banner"></div>

            <div class="glass-card">
                <div class="card-header">
                    <h3>🎧 Platform Support Tickets</h3>
                    <span class="badge badge-info" id="sa-sup-count">Loading...</span>
                </div>
                <div class="card-body">
                    <div class="sa-filter-grid">
                        <div class="form-group">
                            <label class="form-label" for="sa-sup-status">Filter Status</label>
                            <select class="form-control" id="sa-sup-status">
                                <option value="">All Statuses</option>
                                ${TICKET_STATUSES.map((s) => `<option value="${s}">${s.replace("_", " ")}</option>`).join("")}
                            </select>
                        </div>
                        <div class="form-group">
                            <label class="form-label" for="sa-sup-priority">Filter Priority</label>
                            <select class="form-control" id="sa-sup-priority">
                                <option value="">All Priorities</option>
                                ${TICKET_PRIORITIES.map((p) => `<option value="${p}">${p}</option>`).join("")}
                            </select>
                        </div>
                        <div class="form-group" style="grid-column:span 2;">
                            <label class="form-label" for="sa-sup-search">Search Reference / Subject / Category</label>
                            <input type="search" class="form-control" id="sa-sup-search" placeholder="Search support tickets...">
                        </div>
                    </div>

                    <div id="sa-sup-table-wrap">
                        <div class="empty-state">Loading support tickets...</div>
                    </div>
                </div>
            </div>

            <div class="glass-card" id="sa-sup-detail-card" hidden>
                <div class="card-header">
                    <h3 id="sa-sup-detail-title">Ticket Details</h3>
                    <button type="button" class="btn btn-ghost btn-sm" id="sa-sup-detail-close">✕ Close</button>
                </div>
                <div class="card-body">
                    <div class="sa-meta-strip" id="sa-sup-detail-meta"></div>
                    <div class="comm-message-box" id="sa-sup-detail-desc" style="margin-bottom:var(--space-4);"></div>

                    <form id="sa-sup-resolve-form" novalidate>
                        <div class="form-grid">
                            <div class="form-group">
                                <label class="form-label" for="sa-sup-new-status">Update Status <span class="req">*</span></label>
                                <select class="form-control" id="sa-sup-new-status" name="status" required>
                                    ${TICKET_STATUSES.map((s) => `<option value="${s}">${s.replace("_", " ")}</option>`).join("")}
                                </select>
                            </div>
                            <div class="form-group full-width">
                                <label class="form-label" for="sa-sup-notes">Resolution Notes</label>
                                <textarea class="form-control" id="sa-sup-notes" name="resolutionNotes" rows="3" placeholder="Document steps taken or guidance for the school..."></textarea>
                            </div>
                        </div>
                        <button type="submit" class="btn btn-primary" id="sa-sup-save-btn">💾 Save Ticket Update</button>
                    </form>
                </div>
            </div>
        `,
        bind: (root) => {
            const state = { tickets: [], selectedId: null };
            const banner = root.querySelector("#sa-sup-banner");
            const countBadge = root.querySelector("#sa-sup-count");
            const statusFilter = root.querySelector("#sa-sup-status");
            const priorityFilter = root.querySelector("#sa-sup-priority");
            const searchInput = root.querySelector("#sa-sup-search");
            const tableWrap = root.querySelector("#sa-sup-table-wrap");
            const detailCard = root.querySelector("#sa-sup-detail-card");
            const detailTitle = root.querySelector("#sa-sup-detail-title");
            const detailMeta = root.querySelector("#sa-sup-detail-meta");
            const detailDesc = root.querySelector("#sa-sup-detail-desc");
            const newStatusSelect = root.querySelector("#sa-sup-new-status");
            const notesInput = root.querySelector("#sa-sup-notes");

            function renderTable() {
                const st = statusFilter.value;
                const pr = priorityFilter.value;
                const q = searchInput.value.trim().toLowerCase();
                const filtered = state.tickets.filter((t) =>
                    (!st || t.status === st)
                    && (!pr || t.priority === pr)
                    && (!q || (t.referenceNumber || "").toLowerCase().includes(q)
                        || (t.subject || "").toLowerCase().includes(q)
                        || (t.category || "").toLowerCase().includes(q)
                        || (t.requesterName || "").toLowerCase().includes(q)
                        || (t.requesterEmail || "").toLowerCase().includes(q)
                        || (t.institutionName || "").toLowerCase().includes(q))
                );
                countBadge.textContent = `${filtered.length} / ${state.tickets.length} ticket${state.tickets.length === 1 ? "" : "s"}`;

                if (filtered.length === 0) {
                    tableWrap.innerHTML = `<div class="empty-state">No support tickets match the current filter.</div>`;
                    return;
                }

                tableWrap.innerHTML = `
                    <div class="table-responsive">
                        <table class="data-table">
                            <thead>
                                <tr>
                                    <th>Reference</th>
                                    <th>Requester</th>
                                    <th>School</th>
                                    <th>Category &amp; Subject</th>
                                    <th>Priority</th>
                                    <th>Status</th>
                                    <th>Created</th>
                                    <th>Action</th>
                                </tr>
                            </thead>
                            <tbody>
                                ${filtered.map((t) => `
                                    <tr>
                                        <td><strong>${escapeHtml(t.referenceNumber)}</strong></td>
                                        <td>
                                            <strong>${escapeHtml(t.requesterName || "Platform User")}</strong>
                                            ${t.requesterEmail ? `<div style="font-size:0.76rem;color:var(--text-muted);">${escapeHtml(t.requesterEmail)}</div>` : ""}
                                        </td>
                                        <td>${escapeHtml(t.institutionName || "Platform")}</td>
                                        <td>
                                            <div style="font-size:0.76rem;color:var(--text-muted);">${escapeHtml(t.category)}</div>
                                            <strong>${escapeHtml(t.subject)}</strong>
                                        </td>
                                        <td>${ticketPriorityBadge(t.priority)}</td>
                                        <td>${ticketStatusBadge(t.status)}</td>
                                        <td>${escapeHtml(formatDateTime(t.createdAt))}</td>
                                        <td><button type="button" class="btn btn-primary btn-sm" data-sa-ticket="${escapeHtml(t.id)}">🛠️ Manage</button></td>
                                    </tr>
                                `).join("")}
                            </tbody>
                        </table>
                    </div>
                `;

                tableWrap.querySelectorAll("[data-sa-ticket]").forEach((btn) => {
                    btn.addEventListener("click", () => openTicket(btn.dataset.saTicket));
                });
            }

            function openTicket(id) {
                const t = state.tickets.find((item) => item.id === id);
                if (!t) return;
                state.selectedId = id;
                detailCard.hidden = false;
                detailTitle.textContent = `${t.referenceNumber} — ${t.subject}`;
                detailMeta.innerHTML = `
                    <span><strong>Requester:</strong> ${escapeHtml(t.requesterName || "Platform User")}</span>
                    ${t.requesterEmail ? `<span><strong>Email:</strong> ${escapeHtml(t.requesterEmail)}</span>` : ""}
                    <span><strong>School:</strong> ${escapeHtml(t.institutionName || "Platform")}</span>
                    <span><strong>Category:</strong> ${escapeHtml(t.category)}</span>
                    <span><strong>Priority:</strong> ${escapeHtml(t.priority)}</span>
                    <span><strong>Status:</strong> ${escapeHtml(t.status)}</span>
                    ${t.assignedOfficerName ? `<span><strong>Assigned Officer:</strong> ${escapeHtml(t.assignedOfficerName)}</span>` : ""}
                    <span><strong>Submitted:</strong> ${escapeHtml(formatDateTime(t.createdAt))}</span>
                    ${t.resolvedAt ? `<span><strong>Resolved:</strong> ${escapeHtml(formatDateTime(t.resolvedAt))}</span>` : ""}
                `;
                detailDesc.textContent = t.description || "";
                newStatusSelect.value = t.status || "OPEN";
                notesInput.value = t.resolutionNotes || "";
                detailCard.scrollIntoView({ behavior: "smooth", block: "nearest" });
            }

            async function loadTickets() {
                banner.innerHTML = "";
                tableWrap.innerHTML = `<div class="empty-state">Loading support tickets...</div>`;
                try {
                    const res = await apiRequest("/support/tickets");
                    state.tickets = res.data || [];
                    renderTable();
                    if (state.selectedId) {
                        openTicket(state.selectedId);
                    }
                } catch (err) {
                    banner.innerHTML = `<div class="sa-alert error" role="alert">Failed to load support tickets: ${escapeHtml(err.message)}</div>`;
                    tableWrap.innerHTML = `<div class="empty-state">Unable to load tickets.</div>`;
                }
            }

            root.querySelector("#sa-sup-resolve-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                if (!state.selectedId) return;
                const btn = root.querySelector("#sa-sup-save-btn");
                btn.disabled = true;
                try {
                    await apiRequest(`/support/tickets/${encodeURIComponent(state.selectedId)}/status`, {
                        method: "PATCH",
                        body: JSON.stringify({
                            status: newStatusSelect.value,
                            resolutionNotes: notesInput.value.trim() || null
                        })
                    });
                    banner.innerHTML = `<div class="sa-alert success" role="alert">Support ticket updated successfully.</div>`;
                    showToast("Support ticket updated!", "success");
                    await loadTickets();
                } catch (err) {
                    banner.innerHTML = `<div class="sa-alert error" role="alert">${escapeHtml(err.message)}</div>`;
                    showToast(err.message, "error");
                } finally {
                    btn.disabled = false;
                }
            });

            statusFilter.addEventListener("change", renderTable);
            priorityFilter.addEventListener("change", renderTable);
            searchInput.addEventListener("input", renderTable);
            root.querySelector("#sa-sup-refresh").addEventListener("click", loadTickets);
            root.querySelector("#sa-sup-detail-close").addEventListener("click", () => { detailCard.hidden = true; state.selectedId = null; });

            loadTickets();
        }
    };
}

// ==================== 7. PLATFORM SETTINGS ====================

async function renderPlatformSettingsView() {
    return {
        html: `
            <section class="hero-banner"><div><h2>Platform Settings</h2><p>STAR PLATFORM v1.0.0 — Java 21 LTS &bull; Spring Boot 3.4.5 &bull; PostgreSQL 18 with Forced Row-Level Security.</p></div></section>
            <div class="grid-2">
                <div class="glass-card">
                    <div class="card-header"><h3>⚙️ System Information</h3></div>
                    <div class="card-body" style="line-height:2;">
                        <div><strong>Platform:</strong> STAR PLATFORM (Learn • Manage • Excel)</div>
                        <div><strong>Backend Stack:</strong> Java 21 LTS + Spring Boot 3.4.5</div>
                        <div><strong>Database Engine:</strong> PostgreSQL 18 + Flyway Migrations (V1–V18)</div>
                        <div><strong>Tenant Isolation:</strong> Spring Security JWT + PostgreSQL Forced RLS</div>
                    </div>
                </div>
                <div class="glass-card">
                    <div class="card-header"><h3>🎨 Permanent Brand Identity</h3></div>
                    <div class="card-body" style="text-align:center;">
                        <img src="${APP_CONFIG.BRAND_LOGO_PATH}" alt="STAR PLATFORM Logo" style="width:130px;border-radius:12px;">
                        <p style="font-size:0.86rem;color:#415a77;margin-top:10px;">Official STAR PLATFORM logo remains permanent across every deployment.</p>
                    </div>
                </div>
            </div>
        `
    };
}

// ==================== 8. MULTI-SCHOOL PLATFORM PAYMENTS (PHASE 6) ====================

async function renderPlatformPaymentsManager() {
    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Platform Revenue &amp; Multi-School Payment Oversight</h2>
                    <p>Track STAR PLATFORM's own subscription revenue from schools separately from individual school fee collections.</p>
                </div>
                <button type="button" class="btn btn-ghost" id="sa-pay-refresh">🔄 Refresh</button>
            </section>

            <div id="sa-pay-banner"></div>

            <div class="portal-tabs" role="tablist" aria-label="Super Admin Payment Views" style="margin-bottom:var(--space-4);display:flex;gap:10px;flex-wrap:wrap;">
                <button type="button" class="btn btn-primary" id="sa-pay-tab-subs" role="tab" aria-selected="true">
                    👑 My Subscription Revenue (Schools → STAR PLATFORM)
                </button>
                <button type="button" class="btn btn-outline" id="sa-pay-tab-fees" role="tab" aria-selected="false">
                    🏫 School Fee Collections Oversight (Parents &amp; Students → Schools)
                </button>
            </div>

            <!-- TAB 1: MY SUBSCRIPTION REVENUE (SCHOOLS -> STAR PLATFORM) -->
            <div id="sa-pay-panel-subs">
                <section class="kpi-grid" aria-live="polite">
                    <div class="kpi-card green"><div class="kpi-icon">👑</div><div><div class="kpi-value" id="sa-sub-kpi-revenue">UGX 0</div><div class="kpi-label">STAR PLATFORM Subscription Revenue</div></div></div>
                    <div class="kpi-card blue"><div class="kpi-icon">🧾</div><div><div class="kpi-value" id="sa-sub-kpi-count">0</div><div class="kpi-label">Subscription Payments</div></div></div>
                    <div class="kpi-card purple"><div class="kpi-icon">🏫</div><div><div class="kpi-value" id="sa-sub-kpi-schools">0</div><div class="kpi-label">Paying Schools</div></div></div>
                </section>

                <div class="glass-card">
                    <div class="card-header">
                        <h3>👑 Subscription Payments Ledger (Schools → STAR PLATFORM)</h3>
                        <span class="badge badge-success">Platform Revenue</span>
                    </div>
                    <div class="card-body" id="sa-sub-ledger-host">
                        <div class="empty-state">Loading STAR PLATFORM subscription revenue...</div>
                    </div>
                </div>
            </div>

            <!-- TAB 2: SCHOOL FEE COLLECTIONS OVERSIGHT (PARENTS & STUDENTS -> SCHOOLS) -->
            <div id="sa-pay-panel-fees" hidden>
                <section class="kpi-grid" aria-live="polite">
                    <div class="kpi-card green"><div class="kpi-icon">💰</div><div><div class="kpi-value" id="sa-pay-kpi-collected">UGX 0</div><div class="kpi-label">Total Fee Collections (All Schools)</div></div></div>
                    <div class="kpi-card red"><div class="kpi-icon">🧾</div><div><div class="kpi-value" id="sa-pay-kpi-pending">UGX 0</div><div class="kpi-label">Outstanding School Balances</div></div></div>
                    <div class="kpi-card blue"><div class="kpi-icon">💳</div><div><div class="kpi-value" id="sa-pay-kpi-count">0</div><div class="kpi-label">Total School Fee Payments</div></div></div>
                    <div class="kpi-card purple"><div class="kpi-icon">🏫</div><div><div class="kpi-value" id="sa-pay-kpi-schools">0</div><div class="kpi-label">Registered Schools</div></div></div>
                </section>

                <div class="glass-card" style="margin-bottom:18px;">
                    <div class="card-header">
                        <h3>📊 Aggregated Fee Collections by School (Read-Only)</h3>
                        <span class="badge badge-info">Tenant-Safe Rollup</span>
                    </div>
                    <div class="card-body" id="sa-pay-schools-table">
                        <div class="empty-state">Loading aggregated school payment totals...</div>
                    </div>
                </div>

                <div class="glass-card" id="sa-pay-scoped-card">
                    <div class="card-header">
                        <h3>🏫 Explicit School Payment Workspace</h3>
                        <div class="sa-row-actions">
                            <select id="sa-pay-school-select" class="form-control" style="min-width:240px;">
                                <option value="">-- Explicitly select a school to act --</option>
                            </select>
                            <button type="button" class="btn btn-primary btn-sm" id="sa-pay-load-school-btn">Load School Payments</button>
                        </div>
                    </div>
                    <div class="card-body" id="sa-pay-scoped-body">
                        <div class="sa-alert warning" role="status">
                            <strong>School Selection Required:</strong> Select a school from the dropdown or click <em>Select School</em> in the table above before viewing individual payments or downloading official receipts.
                        </div>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => {
            const state = {
                activeTab: "subs",
                summary: null,
                subRevenue: null,
                selectedSchoolId: ""
            };

            const banner = root.querySelector("#sa-pay-banner");
            const tabSubsBtn = root.querySelector("#sa-pay-tab-subs");
            const tabFeesBtn = root.querySelector("#sa-pay-tab-fees");
            const panelSubs = root.querySelector("#sa-pay-panel-subs");
            const panelFees = root.querySelector("#sa-pay-panel-fees");
            const subKpiRevenue = root.querySelector("#sa-sub-kpi-revenue");
            const subKpiCount = root.querySelector("#sa-sub-kpi-count");
            const subKpiSchools = root.querySelector("#sa-sub-kpi-schools");
            const subLedgerHost = root.querySelector("#sa-sub-ledger-host");
            const kpiCollected = root.querySelector("#sa-pay-kpi-collected");
            const kpiPending = root.querySelector("#sa-pay-kpi-pending");
            const kpiCount = root.querySelector("#sa-pay-kpi-count");
            const kpiSchools = root.querySelector("#sa-pay-kpi-schools");
            const schoolsTableHost = root.querySelector("#sa-pay-schools-table");
            const schoolSelect = root.querySelector("#sa-pay-school-select");
            const loadSchoolBtn = root.querySelector("#sa-pay-load-school-btn");
            const scopedBody = root.querySelector("#sa-pay-scoped-body");
            const refreshBtn = root.querySelector("#sa-pay-refresh");

            function switchTab(tab) {
                state.activeTab = tab;
                const isSubs = tab === "subs";
                panelSubs.hidden = !isSubs;
                panelFees.hidden = isSubs;
                tabSubsBtn.className = isSubs ? "btn btn-primary" : "btn btn-outline";
                tabFeesBtn.className = !isSubs ? "btn btn-primary" : "btn btn-outline";
                tabSubsBtn.setAttribute("aria-selected", String(isSubs));
                tabFeesBtn.setAttribute("aria-selected", String(!isSubs));
            }

            async function downloadSubscriptionReceipt(paymentId, receiptNumber, btn) {
                const orig = btn.textContent;
                btn.disabled = true;
                btn.textContent = "⏳ Downloading...";
                try {
                    const blob = await apiRequest(
                        `/super-admin/payments/subscriptions/${encodeURIComponent(paymentId)}/receipt/pdf`,
                        { headers: { Accept: "application/pdf, application/json" } }
                    );
                    if (!(blob instanceof Blob) || blob.size === 0) {
                        throw new Error("Empty subscription receipt PDF returned.");
                    }
                    const url = URL.createObjectURL(blob);
                    const a = document.createElement("a");
                    a.href = url;
                    a.download = `star-subscription-receipt-${receiptNumber || paymentId}.pdf`;
                    document.body.appendChild(a);
                    a.click();
                    a.remove();
                    setTimeout(() => URL.revokeObjectURL(url), 60000);
                    showToast(`Subscription receipt ${receiptNumber || ""} downloaded.`, "success");
                } catch (err) {
                    setBanner("error", `Failed to download subscription receipt: ${err.message}`);
                    showToast(err.message, "error");
                } finally {
                    btn.disabled = false;
                    btn.textContent = orig;
                }
            }

            async function loadSubscriptionRevenue() {
                try {
                    const res = await apiRequest("/super-admin/payments/subscriptions");
                    const rev = res.data;
                    state.subRevenue = rev;
                    const curr = rev?.currencyCode || "UGX";
                    subKpiRevenue.textContent = formatMoney(rev?.totalRevenueUgx, curr);
                    subKpiCount.textContent = String(rev?.totalPaymentsCount ?? 0);
                    subKpiSchools.textContent = String(rev?.payingSchoolsCount ?? 0);

                    const rows = rev?.payments || [];
                    if (rows.length === 0) {
                        subLedgerHost.innerHTML = `<div class="empty-state">No school subscription payments recorded yet. Schools can pay from their <strong>Subscription &amp; Billing</strong> page.</div>`;
                        return;
                    }
                    subLedgerHost.innerHTML = `
                        <div class="table-wrap">
                            <table class="data-table">
                                <thead>
                                    <tr>
                                        <th>Receipt No</th>
                                        <th>School</th>
                                        <th>Plan</th>
                                        <th>Amount</th>
                                        <th>Method</th>
                                        <th>Payer Phone</th>
                                        <th>Status</th>
                                        <th>Paid Date</th>
                                        <th>Receipt PDF</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    ${rows.map((p) => `
                                        <tr>
                                            <td><strong>${escapeHtml(p.receiptNumber)}</strong></td>
                                            <td><strong>${escapeHtml(p.institutionName)}</strong><br><small style="color:var(--text-muted);">${escapeHtml(p.institutionCode)}</small></td>
                                            <td>${escapeHtml(p.planName)} <small style="color:var(--text-muted);">(${escapeHtml(p.billingInterval)})</small></td>
                                            <td><strong>${escapeHtml(formatMoney(p.amountUgx, p.currencyCode))}</strong></td>
                                            <td><span class="badge badge-info">${escapeHtml((p.paymentMethod || "").replace(/_/g, " "))}</span></td>
                                            <td>${escapeHtml(p.payerPhone || "-")}</td>
                                            <td><span class="badge badge-success">${escapeHtml(p.paymentStatus)}</span></td>
                                            <td>${escapeHtml(p.paidAt ? String(p.paidAt).slice(0, 10) : "-")}</td>
                                            <td>
                                                <button type="button" class="btn btn-outline btn-sm sa-sub-receipt-btn" data-pay-id="${escapeHtml(p.id)}" data-receipt-no="${escapeHtml(p.receiptNumber)}">
                                                    📄 Receipt PDF
                                                </button>
                                            </td>
                                        </tr>
                                    `).join("")}
                                </tbody>
                            </table>
                        </div>
                    `;
                    subLedgerHost.querySelectorAll(".sa-sub-receipt-btn").forEach((btn) => {
                        btn.addEventListener("click", () => downloadSubscriptionReceipt(btn.dataset.payId, btn.dataset.receiptNo, btn));
                    });
                } catch (err) {
                    subLedgerHost.innerHTML = `<div class="empty-state">Unable to load subscription revenue: ${escapeHtml(err.message)}</div>`;
                }
            }

            function setBanner(type, message) {
                banner.innerHTML = message
                    ? `<div class="sa-alert ${escapeHtml(type)}" role="alert">${escapeHtml(message)}</div>`
                    : "";
            }

            async function downloadScopedReceipt(institutionId, paymentId, receiptNumber, btn) {
                const orig = btn.textContent;
                btn.disabled = true;
                btn.textContent = "⏳ Downloading...";
                try {
                    const blob = await apiRequest(
                        `/super-admin/payments/schools/${encodeURIComponent(institutionId)}/${encodeURIComponent(paymentId)}/receipt/pdf`,
                        { headers: { Accept: "application/pdf, application/json" } }
                    );
                    if (!(blob instanceof Blob) || blob.size === 0) {
                        throw new Error("Server returned an empty receipt PDF.");
                    }
                    const url = URL.createObjectURL(blob);
                    const a = document.createElement("a");
                    a.href = url;
                    a.download = `fee-receipt-${receiptNumber || paymentId}.pdf`;
                    document.body.appendChild(a);
                    a.click();
                    a.remove();
                    setTimeout(() => URL.revokeObjectURL(url), 60000);
                    showToast(`Receipt ${receiptNumber || ""} downloaded.`, "success");
                } catch (err) {
                    setBanner("error", `Failed to download receipt PDF: ${err.message}`);
                    showToast(err.message, "error");
                } finally {
                    btn.disabled = false;
                    btn.textContent = orig;
                }
            }

            async function loadSelectedSchoolPayments(schoolId) {
                if (!schoolId) {
                    scopedBody.innerHTML = `
                        <div class="sa-alert warning" role="status">
                            <strong>School Selection Required:</strong> Explicitly select a school before viewing individual payment records or downloading receipts.
                        </div>`;
                    return;
                }
                state.selectedSchoolId = schoolId;
                schoolSelect.value = schoolId;
                scopedBody.innerHTML = `<div class="empty-state">Loading payments for selected school...</div>`;
                setBanner("", "");

                try {
                    const [res, payoutRes] = await Promise.all([
                        apiRequest(`/super-admin/payments/schools/${encodeURIComponent(schoolId)}`),
                        apiRequest(`/super-admin/payments/schools/${encodeURIComponent(schoolId)}/payout-config`).catch(() => ({ data: null }))
                    ]);
                    const data = res.data;
                    const payout = payoutRes?.data || {};
                    const payments = data?.payments || [];

                    const payoutCardHtml = `
                        <div style="background:#f4f8ff;border:1px solid #cfe0fc;border-radius:12px;padding:14px;margin-bottom:16px;">
                            <div style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:8px;margin-bottom:10px;">
                                <strong style="color:var(--royal-blue-900);">🏦 Flutterwave Split-Settlement Subaccount (${escapeHtml(data.institutionName)})</strong>
                                <span class="badge ${payout.splitSettlementReady ? "badge-success" : "badge-warning"}">
                                    ${payout.splitSettlementReady ? "Split Payout Ready" : "No Subaccount Configured"}
                                </span>
                            </div>
                            <form id="sa-payout-config-form" style="display:grid;grid-template-columns:repeat(auto-fit,minmax(190px,1fr));gap:10px;align-items:end;">
                                <div class="form-group" style="margin:0;">
                                    <label style="font-size:0.8rem;">Flutterwave Subaccount ID</label>
                                    <input type="text" class="form-control" name="flutterwaveSubaccountId" value="${escapeHtml(payout.flutterwaveSubaccountId || "")}" placeholder="e.g. RS_xxxxxxxxxxxx" />
                                </div>
                                <div class="form-group" style="margin:0;">
                                    <label style="font-size:0.8rem;">Settlement Bank / MoMo</label>
                                    <input type="text" class="form-control" name="settlementBankName" value="${escapeHtml(payout.settlementBankName || "")}" placeholder="e.g. Stanbic Bank Uganda" />
                                </div>
                                <div class="form-group" style="margin:0;">
                                    <label style="font-size:0.8rem;">Masked Account / MSISDN</label>
                                    <input type="text" class="form-control" name="settlementAccountMasked" value="${escapeHtml(payout.settlementAccountMasked || "")}" placeholder="e.g. ****4821" />
                                </div>
                                <div class="form-group" style="margin:0;">
                                    <label style="font-size:0.8rem;">Platform Fee % (0–25)</label>
                                    <input type="number" step="0.25" min="0" max="25" class="form-control" name="platformFeePercent" value="${escapeHtml(String(payout.platformFeePercent ?? 0))}" />
                                </div>
                                <div>
                                    <button type="submit" class="btn btn-primary btn-sm" id="sa-payout-save-btn">💾 Save Subaccount</button>
                                </div>
                            </form>
                        </div>
                    `;

                    const bindPayoutForm = () => {
                        const pForm = scopedBody.querySelector("#sa-payout-config-form");
                        pForm?.addEventListener("submit", async (ev) => {
                            ev.preventDefault();
                            const saveBtn = scopedBody.querySelector("#sa-payout-save-btn");
                            const fd = new FormData(pForm);
                            saveBtn.disabled = true;
                            try {
                                await apiRequest(`/super-admin/payments/schools/${encodeURIComponent(schoolId)}/payout-config`, {
                                    method: "PATCH",
                                    body: JSON.stringify({
                                        flutterwaveSubaccountId: String(fd.get("flutterwaveSubaccountId") || "").trim() || null,
                                        settlementBankName: String(fd.get("settlementBankName") || "").trim() || null,
                                        settlementAccountMasked: String(fd.get("settlementAccountMasked") || "").trim() || null,
                                        platformFeePercent: Number(fd.get("platformFeePercent") || 0)
                                    })
                                });
                                showToast(`Saved Flutterwave payout subaccount for ${data.institutionName}.`, "success");
                                await loadSelectedSchoolPayments(schoolId);
                            } catch (err) {
                                setBanner("error", `Failed to save payout subaccount: ${err.message}`);
                                showToast(err.message, "error");
                            } finally {
                                saveBtn.disabled = false;
                            }
                        });
                    };

                    if (payments.length === 0) {
                        scopedBody.innerHTML = `
                            ${payoutCardHtml}
                            <div style="margin-bottom:10px;font-weight:700;color:var(--royal-blue-900);">
                                Selected School: ${escapeHtml(data.institutionName)} (${escapeHtml(data.institutionCode)})
                            </div>
                            <div class="empty-state">No fee payments recorded for ${escapeHtml(data.institutionName)} yet.</div>`;
                        bindPayoutForm();
                        return;
                    }

                    scopedBody.innerHTML = `
                        ${payoutCardHtml}
                        <div style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:10px;margin-bottom:12px;">
                            <div>
                                <strong style="color:var(--royal-blue-900);">${escapeHtml(data.institutionName)} (${escapeHtml(data.institutionCode)})</strong>
                                <span style="margin-left:8px;font-size:0.85rem;color:var(--text-muted);">
                                    Collected: <strong>${escapeHtml(formatMoney(data.totalCollected, data.currencyCode))}</strong> &bull;
                                    Pending: <strong>${escapeHtml(formatMoney(data.totalPending, data.currencyCode))}</strong>
                                </span>
                            </div>
                            <span class="badge badge-success">${payments.length} payment${payments.length === 1 ? "" : "s"}</span>
                        </div>
                        <div class="table-wrap">
                            <table class="data-table">
                                <thead>
                                    <tr>
                                        <th>Receipt No.</th>
                                        <th>Student</th>
                                        <th>Invoice</th>
                                        <th>Amount Paid</th>
                                        <th>Method / Ref</th>
                                        <th>Status</th>
                                        <th>Date</th>
                                        <th>Receipt PDF</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    ${payments.map((p) => `
                                        <tr>
                                            <td><strong>${escapeHtml(p.receiptNumber)}</strong></td>
                                            <td>${escapeHtml(p.studentName)}<br><small style="color:var(--text-muted);">${escapeHtml(p.admissionNumber)}</small></td>
                                            <td>${escapeHtml(p.invoiceNumber)}<br><small style="color:var(--text-muted);">${escapeHtml(p.feeCategory)}</small></td>
                                            <td><strong>${escapeHtml(formatMoney(p.amountPaid, p.currencyCode))}</strong></td>
                                            <td>${escapeHtml(p.paymentMethod)}${p.providerReference ? `<br><small style="color:var(--text-muted);">${escapeHtml(p.providerReference)}</small>` : ""}</td>
                                            <td><span class="badge badge-success">${escapeHtml(p.paymentStatus || "COMPLETED")}</span></td>
                                            <td>${escapeHtml(p.paymentDate || "-")}</td>
                                            <td>
                                                <button type="button" class="btn btn-primary btn-sm sa-pay-rcpt-btn" data-school-id="${escapeHtml(p.institutionId)}" data-payment-id="${escapeHtml(p.paymentId)}" data-receipt-no="${escapeHtml(p.receiptNumber)}">📄 PDF</button>
                                            </td>
                                        </tr>
                                    `).join("")}
                                </tbody>
                            </table>
                        </div>
                    `;

                    bindPayoutForm();
                    scopedBody.querySelectorAll(".sa-pay-rcpt-btn").forEach((btn) => {
                        btn.addEventListener("click", () =>
                            downloadScopedReceipt(btn.dataset.schoolId, btn.dataset.paymentId, btn.dataset.receiptNo, btn)
                        );
                    });
                } catch (err) {
                    setBanner("error", `Failed to load school payments: ${err.message}`);
                    scopedBody.innerHTML = `<div class="empty-state">${escapeHtml(err.message)}</div>`;
                }
            }

            async function loadSummary() {
                setBanner("", "");
                refreshBtn.disabled = true;
                try {
                    const res = await apiRequest("/super-admin/payments/summary");
                    const summary = res.data;
                    state.summary = summary;
                    const curr = summary?.currencyCode || "UGX";

                    kpiCollected.textContent = formatMoney(summary?.totalCollected, curr);
                    kpiPending.textContent = formatMoney(summary?.totalPending, curr);
                    kpiCount.textContent = String(summary?.totalPaymentsCount ?? 0);
                    kpiSchools.textContent = String(summary?.totalSchools ?? 0);

                    const schools = summary?.schools || [];
                    schoolSelect.innerHTML = `<option value="">-- Explicitly select a school to act --</option>` +
                        schools.map((s) => `<option value="${escapeHtml(s.institutionId)}" ${s.institutionId === state.selectedSchoolId ? "selected" : ""}>${escapeHtml(s.institutionName)} (${escapeHtml(s.institutionCode)})</option>`).join("");

                    if (schools.length === 0) {
                        schoolsTableHost.innerHTML = `<div class="empty-state">No registered schools found yet.</div>`;
                        return;
                    }

                    schoolsTableHost.innerHTML = `
                        <div class="table-wrap">
                            <table class="data-table">
                                <thead>
                                    <tr>
                                        <th>School</th>
                                        <th>Status</th>
                                        <th>Total Billed</th>
                                        <th>Total Collected</th>
                                        <th>Pending Balance</th>
                                        <th>Payments</th>
                                        <th>Action</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    ${schools.map((s) => `
                                        <tr>
                                            <td><strong>${escapeHtml(s.institutionName)}</strong><br><small style="color:var(--text-muted);">${escapeHtml(s.institutionCode)}</small></td>
                                            <td>${institutionStatusBadge(s.status)}</td>
                                            <td>${escapeHtml(formatMoney(s.totalBilled, s.currencyCode))}</td>
                                            <td><strong>${escapeHtml(formatMoney(s.totalCollected, s.currencyCode))}</strong></td>
                                            <td>${escapeHtml(formatMoney(s.totalPending, s.currencyCode))}</td>
                                            <td>${s.paymentCount}</td>
                                            <td>
                                                <button type="button" class="btn btn-outline btn-sm sa-select-school-pay-btn" data-school-id="${escapeHtml(s.institutionId)}">Select School →</button>
                                            </td>
                                        </tr>
                                    `).join("")}
                                </tbody>
                            </table>
                        </div>
                    `;

                    schoolsTableHost.querySelectorAll(".sa-select-school-pay-btn").forEach((btn) => {
                        btn.addEventListener("click", () => {
                            loadSelectedSchoolPayments(btn.dataset.schoolId);
                            root.querySelector("#sa-pay-scoped-card")?.scrollIntoView({ behavior: "smooth", block: "start" });
                        });
                    });

                    if (state.selectedSchoolId) {
                        await loadSelectedSchoolPayments(state.selectedSchoolId);
                    }
                } catch (err) {
                    setBanner("error", `Unable to load platform payment summary: ${err.message}`);
                    schoolsTableHost.innerHTML = `<div class="empty-state">${escapeHtml(err.message)}</div>`;
                } finally {
                    refreshBtn.disabled = false;
                }
            }

            tabSubsBtn.addEventListener("click", () => switchTab("subs"));
            tabFeesBtn.addEventListener("click", () => switchTab("fees"));
            loadSchoolBtn.addEventListener("click", () => {
                if (!schoolSelect.value) {
                    setBanner("warning", "Please explicitly select a school before viewing or acting on school payments.");
                    return;
                }
                loadSelectedSchoolPayments(schoolSelect.value);
            });
            refreshBtn.addEventListener("click", async () => {
                await Promise.all([loadSubscriptionRevenue(), loadSummary()]);
            });

            switchTab("subs");
            loadSubscriptionRevenue();
            loadSummary();
        }
    };
}
