import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml, showModal } from "../components/modal.js";
import { showToast } from "../components/toast.js";

/**
 * Direct User-to-Super-Admin Feedback Module (Web).
 * Matches exact backend enums in UserFeedback.java / V21__create_user_feedback_table.sql:
 *   Category:     SUGGESTION, BUG, FEATURE_REQUEST, COMPLAINT, PRAISE, OTHER
 *   Status:       NEW, REVIEWED, PLANNED, RESOLVED, DISMISSED
 *   SourceClient: WEB, DESKTOP, MOBILE, API
 *
 * Security:
 *   - Regular users (School Admin, Teacher, Student, Parent, Accountant) call:
 *       POST /api/v1/feedback
 *       GET  /api/v1/feedback/mine
 *   - ONLY Super Admin calls:
 *       GET   /api/v1/feedback
 *       GET   /api/v1/feedback/summary
 *       PATCH /api/v1/feedback/{id}/respond
 */

const FEEDBACK_CATEGORIES = [
    { value: "SUGGESTION", label: "💡 Suggestion", badge: "badge-info" },
    { value: "FEATURE_REQUEST", label: "🚀 Feature Request", badge: "badge-info" },
    { value: "BUG", label: "🐞 Bug Report", badge: "badge-danger" },
    { value: "COMPLAINT", label: "⚠️ Complaint", badge: "badge-warning" },
    { value: "PRAISE", label: "🌟 Praise", badge: "badge-success" },
    { value: "OTHER", label: "💬 Other", badge: "badge-info" }
];

const FEEDBACK_STATUSES = [
    { value: "NEW", label: "New", badge: "badge-danger" },
    { value: "REVIEWED", label: "Reviewed", badge: "badge-info" },
    { value: "PLANNED", label: "Planned", badge: "badge-warning" },
    { value: "RESOLVED", label: "Resolved", badge: "badge-success" },
    { value: "DISMISSED", label: "Dismissed", badge: "badge-info" }
];

const SENDER_ROLES = ["SCHOOL_ADMIN", "TEACHER", "STUDENT", "PARENT", "ACCOUNTANT", "HEAD_TEACHER", "PRINCIPAL"];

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

function badgeFor(list, value) {
    const meta = list.find((i) => i.value === value) || { label: value || "-", badge: "badge-info" };
    return `<span class="badge ${meta.badge}">${escapeHtml(meta.label)}</span>`;
}

function renderStars(rating) {
    if (!rating || rating < 1 || rating > 5) {
        return `<span style="color:var(--text-muted);font-size:0.82rem;">No rating</span>`;
    }
    const full = "★".repeat(rating);
    const empty = "☆".repeat(5 - rating);
    return `<span title="${rating} out of 5" style="color:#d97706;font-size:0.95rem;letter-spacing:1px;">${full}<span style="color:#cbd5e1;">${empty}</span></span>`;
}

function roleLabel(role) {
    return (role || "USER").replace(/_/g, " ");
}

// ============================================================================
// 1. ALL USERS: Send Private Feedback to Super Admin + View Own Replies
// ============================================================================

export async function renderUserFeedbackView() {
    const user = authStore.getUser();
    const role = authStore.getPrimaryRole();

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>💬 Send Feedback to Super Admin</h2>
                        <p>Share suggestions, bug reports, feature requests, or ratings directly and privately with the STAR PLATFORM team.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="comm-alert warning" role="alert">
                            Sign in with a live account connected to the Spring Boot backend to send feedback and view Super Admin replies.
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
                    <h2>💬 Feedback to Super Admin</h2>
                    <p>Your message goes <strong>directly and privately</strong> to the STAR PLATFORM Super Admin. Other users and school staff cannot read your feedback.</p>
                </div>
                <button type="button" class="btn btn-ghost" id="fb-user-refresh">🔄 Refresh</button>
            </section>

            <div id="fb-user-banner"></div>

            <div class="comm-tabs" role="tablist" aria-label="Feedback Tabs">
                <button type="button" class="comm-tab active" data-fb-tab="send" role="tab" aria-selected="true">✍️ Send Feedback</button>
                <button type="button" class="comm-tab" data-fb-tab="mine" role="tab" aria-selected="false">📬 My Feedback &amp; Replies <span id="fb-mine-count-pill" style="margin-left:4px;"></span></button>
            </div>

            <div class="comm-panel" data-fb-panel="send">
                <div class="glass-card">
                    <div class="card-header">
                        <h3>Share Your Experience with STAR PLATFORM</h3>
                        <span class="badge badge-info">${escapeHtml(roleLabel(role))}</span>
                    </div>
                    <div class="card-body">
                        <form id="fb-submit-form" novalidate>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label" for="fb-category">Feedback Type <span class="req">*</span></label>
                                    <select class="form-control" id="fb-category" name="category" required>
                                        ${FEEDBACK_CATEGORIES.map((c) => `<option value="${c.value}">${escapeHtml(c.label)}</option>`).join("")}
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label">Overall Rating (Optional)</label>
                                    <div id="fb-star-picker" style="display:flex;gap:8px;align-items:center;padding-top:6px;">
                                        ${[1, 2, 3, 4, 5].map((n) => `
                                            <button type="button" class="btn btn-ghost btn-sm fb-star-btn" data-star="${n}" aria-label="Rate ${n} out of 5" style="font-size:1.35rem;padding:2px 8px;color:#cbd5e1;border:1px solid var(--border-subtle, #e2e8f0);">★</button>
                                        `).join("")}
                                        <span id="fb-star-label" style="font-size:0.84rem;color:var(--text-muted);margin-left:6px;">Not rated</span>
                                    </div>
                                    <input type="hidden" id="fb-rating" name="rating" value="">
                                </div>
                            </div>

                            <div class="form-group">
                                <label class="form-label" for="fb-subject">Subject <span class="req">*</span></label>
                                <input class="form-control" id="fb-subject" name="subject" maxlength="200" required placeholder="Short summary (e.g. Love the new report card layout)">
                            </div>

                            <div class="form-group">
                                <label class="form-label" for="fb-message">Your Message <span class="req">*</span></label>
                                <textarea class="form-control" id="fb-message" name="message" rows="5" maxlength="4000" required placeholder="Tell us what works well, what went wrong, or what feature you would like next..."></textarea>
                            </div>

                            <div style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:10px;">
                                <span style="font-size:0.82rem;color:var(--text-muted);">
                                    Sending as <strong>${escapeHtml(user?.firstName || "")} ${escapeHtml(user?.lastName || "")}</strong> (${escapeHtml(roleLabel(role))})
                                </span>
                                <button type="submit" class="btn btn-primary" id="fb-submit-btn">📤 Send to Super Admin</button>
                            </div>
                        </form>
                    </div>
                </div>
            </div>

            <div class="comm-panel" data-fb-panel="mine" style="display:none;">
                <div class="glass-card">
                    <div class="card-header">
                        <h3>📬 My Submitted Feedback &amp; Replies</h3>
                        <span class="badge badge-info" id="fb-mine-badge">0 items</span>
                    </div>
                    <div class="card-body" id="fb-mine-list">
                        <div class="empty-state">Loading your feedback history...</div>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => bindUserFeedback(root)
    };
}

function bindUserFeedback(root) {
    const banner = root.querySelector("#fb-user-banner");
    const refreshBtn = root.querySelector("#fb-user-refresh");
    const form = root.querySelector("#fb-submit-form");
    const submitBtn = root.querySelector("#fb-submit-btn");
    const ratingInput = root.querySelector("#fb-rating");
    const starLabel = root.querySelector("#fb-star-label");
    const mineList = root.querySelector("#fb-mine-list");
    const mineBadge = root.querySelector("#fb-mine-badge");
    const minePill = root.querySelector("#fb-mine-count-pill");

    const starLabels = ["", "1/5 — Poor", "2/5 — Fair", "3/5 — Good", "4/5 — Very Good", "5/5 — Excellent"];

    function setRating(val) {
        const num = Number(val) || 0;
        ratingInput.value = num > 0 ? String(num) : "";
        starLabel.textContent = num > 0 ? starLabels[num] : "Not rated";
        root.querySelectorAll(".fb-star-btn").forEach((btn) => {
            const star = Number(btn.dataset.star);
            btn.style.color = star <= num ? "#f59e0b" : "#cbd5e1";
            btn.style.borderColor = star <= num ? "#f59e0b" : "var(--border-subtle, #e2e8f0)";
        });
    }

    function activateTab(tab) {
        root.querySelectorAll("[data-fb-tab]").forEach((btn) => {
            const active = btn.dataset.fbTab === tab;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        root.querySelectorAll("[data-fb-panel]").forEach((panel) => {
            panel.style.display = panel.dataset.fbPanel === tab ? "" : "none";
        });
    }

    function showBanner(type, message) {
        banner.innerHTML = message ? `<div class="comm-alert ${type}" role="alert">${escapeHtml(message)}</div>` : "";
    }

    async function loadMine() {
        try {
            const res = await apiRequest("/feedback/mine");
            const items = res.data || [];
            mineBadge.textContent = `${items.length} ${items.length === 1 ? "item" : "items"}`;
            minePill.textContent = items.length > 0 ? `(${items.length})` : "";
            if (items.length === 0) {
                mineList.innerHTML = `<div class="empty-state">You have not sent any feedback yet. Use the "Send Feedback" tab to share your thoughts!</div>`;
                return;
            }
            mineList.innerHTML = items.map((item) => `
                <div style="border:1px solid var(--border-subtle, #e2e8f0);border-radius:12px;padding:14px 16px;margin-bottom:12px;background:rgba(255,255,255,0.75);">
                    <div style="display:flex;justify-content:space-between;align-items:flex-start;flex-wrap:wrap;gap:8px;margin-bottom:8px;">
                        <div>
                            <strong style="color:var(--royal-blue-900);">${escapeHtml(item.subject)}</strong>
                            <div style="font-size:0.78rem;color:var(--text-muted);margin-top:2px;">
                                ${escapeHtml(item.referenceNumber)} • Sent ${escapeHtml(formatDateTime(item.createdAt))}
                            </div>
                        </div>
                        <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap;">
                            ${badgeFor(FEEDBACK_CATEGORIES, item.category)}
                            ${badgeFor(FEEDBACK_STATUSES, item.status)}
                            ${renderStars(item.rating)}
                        </div>
                    </div>
                    <div style="white-space:pre-wrap;font-size:0.9rem;color:#1e293b;margin-bottom:8px;">${escapeHtml(item.message)}</div>
                    ${item.superAdminReply
                        ? `<div style="border-left:4px solid #0d47a1;background:#eff6ff;padding:10px 12px;border-radius:8px;font-size:0.88rem;">
                               <div style="font-weight:700;color:#0d47a1;margin-bottom:4px;">👑 Super Admin Reply ${item.respondedAt ? `<span style="font-weight:400;color:#475569;">(${escapeHtml(formatDateTime(item.respondedAt))})</span>` : ""}</div>
                               <div style="white-space:pre-wrap;">${escapeHtml(item.superAdminReply)}</div>
                           </div>`
                        : `<div style="font-size:0.8rem;color:var(--text-muted);font-style:italic;">Awaiting review by the Super Admin.</div>`
                    }
                </div>
            `).join("");
        } catch (err) {
            mineList.innerHTML = `<div class="empty-state">Unable to load feedback history: ${escapeHtml(err.message)}</div>`;
        }
    }

    root.querySelectorAll(".fb-star-btn").forEach((btn) => {
        btn.addEventListener("click", () => {
            const clicked = Number(btn.dataset.star);
            setRating(Number(ratingInput.value) === clicked ? 0 : clicked);
        });
    });

    root.querySelectorAll("[data-fb-tab]").forEach((btn) => {
        btn.addEventListener("click", () => activateTab(btn.dataset.fbTab));
    });

    refreshBtn.addEventListener("click", loadMine);

    form.addEventListener("submit", async (e) => {
        e.preventDefault();
        showBanner("", "");
        const category = root.querySelector("#fb-category").value;
        const subject = root.querySelector("#fb-subject").value.trim();
        const message = root.querySelector("#fb-message").value.trim();
        const ratingVal = ratingInput.value ? Number(ratingInput.value) : null;

        if (!subject || !message) {
            showBanner("error", "Please enter both a subject and a message.");
            return;
        }

        submitBtn.disabled = true;
        submitBtn.textContent = "⏳ Sending...";
        try {
            const payload = {
                category,
                rating: ratingVal,
                subject,
                message,
                sourceClient: "WEB",
                pageUrlOrScreen: (window.location.hash || "feedback").replace(/^#/, "")
            };
            const res = await apiRequest("/feedback", {
                method: "POST",
                body: JSON.stringify(payload)
            });
            const created = res.data;
            form.reset();
            setRating(0);
            showModal({
                type: "success",
                title: "Feedback Sent!",
                message: `Thank you! Your feedback (${created?.referenceNumber || "submitted"}) has been delivered directly to the Super Admin.`
            });
            showToast("Feedback sent to Super Admin!", "success");
            await loadMine();
            activateTab("mine");
        } catch (err) {
            showBanner("error", `Could not send feedback: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            submitBtn.disabled = false;
            submitBtn.textContent = "📤 Send to Super Admin";
        }
    });

    loadMine();
}

// ============================================================================
// 2. SUPER ADMIN: Global Feedback Inbox, Analytics Summary & Reply Workflow
// ============================================================================

export async function renderSuperAdminFeedbackView() {
    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>💬 User Feedback Inbox</h2>
                        <p>Review feedback, ratings, bug reports, and feature requests sent directly to you from every school and role.</p>
                    </div>
                </section>
                <div class="glass-card"><div class="card-body"><div class="sa-alert warning">Sign in with a live Super Admin account to view user feedback.</div></div></div>
            `
        };
    }

    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>💬 User Feedback Inbox</h2>
                    <p>Private feedback, star ratings, bug reports, and feature requests submitted directly to you across all schools &amp; roles.</p>
                </div>
                <button type="button" class="btn btn-ghost" id="sa-fb-refresh">🔄 Refresh</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">💬</div><div><div class="kpi-value" id="sa-fb-kpi-total">0</div><div class="kpi-label">Total Feedback</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">🆕</div><div><div class="kpi-value" id="sa-fb-kpi-new">0</div><div class="kpi-label">New (Unread)</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">⭐</div><div><div class="kpi-value" id="sa-fb-kpi-avg">0.0</div><div class="kpi-label">Average Rating</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="sa-fb-kpi-done">0</div><div class="kpi-label">Planned / Resolved</div></div></div>
            </section>

            <div id="sa-fb-banner"></div>

            <div class="glass-card" style="margin-bottom:18px;">
                <div class="card-header">
                    <h3>📥 All User Feedback</h3>
                    <span class="badge badge-info" id="sa-fb-count">0 items</span>
                </div>
                <div class="card-body">
                    <div class="toolbar">
                        <div class="toolbar-filters" style="flex-wrap:wrap;">
                            <input type="search" class="form-control" id="sa-fb-search" placeholder="Search sender, school, email, ref, subject..." style="max-width:260px;">
                            <select class="form-control" id="sa-fb-status" style="max-width:150px;">
                                <option value="">All Statuses</option>
                                ${FEEDBACK_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                            </select>
                            <select class="form-control" id="sa-fb-category" style="max-width:170px;">
                                <option value="">All Types</option>
                                ${FEEDBACK_CATEGORIES.map((c) => `<option value="${c.value}">${escapeHtml(c.label)}</option>`).join("")}
                            </select>
                            <select class="form-control" id="sa-fb-role" style="max-width:160px;">
                                <option value="">All Roles</option>
                                ${SENDER_ROLES.map((r) => `<option value="${r}">${escapeHtml(roleLabel(r))}</option>`).join("")}
                            </select>
                            <select class="form-control" id="sa-fb-rating" style="max-width:130px;">
                                <option value="">All Ratings</option>
                                ${[5, 4, 3, 2, 1].map((n) => `<option value="${n}">${"★".repeat(n)} (${n})</option>`).join("")}
                            </select>
                        </div>
                    </div>
                    <div id="sa-fb-table-wrap">
                        <div class="empty-state">Loading feedback inbox...</div>
                    </div>
                </div>
            </div>

            <div class="glass-card" id="sa-fb-detail" hidden>
                <div class="card-header">
                    <h3 id="sa-fb-detail-title">Feedback Details</h3>
                    <button type="button" class="btn btn-ghost btn-sm" id="sa-fb-close-detail">✖ Close</button>
                </div>
                <div class="card-body">
                    <div id="sa-fb-detail-meta" class="comm-detail-meta" style="margin-bottom:12px;"></div>
                    <div style="font-weight:700;font-size:0.84rem;color:var(--royal-blue-900);margin-bottom:6px;">User Message</div>
                    <div class="comm-message-box" id="sa-fb-detail-msg" style="white-space:pre-wrap;margin-bottom:16px;"></div>

                    <form id="sa-fb-reply-form">
                        <div class="form-grid">
                            <div class="form-group">
                                <label class="form-label" for="sa-fb-new-status">Update Status</label>
                                <select class="form-control" id="sa-fb-new-status" required>
                                    ${FEEDBACK_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                                </select>
                            </div>
                        </div>
                        <div class="form-group">
                            <label class="form-label" for="sa-fb-reply-text">Reply to User (sends an in-app notification)</label>
                            <textarea class="form-control" id="sa-fb-reply-text" rows="4" maxlength="4000" placeholder="Thank you for your feedback! Here is what we are doing..."></textarea>
                        </div>
                        <button type="submit" class="btn btn-primary" id="sa-fb-save-btn">💾 Save Response &amp; Notify User</button>
                    </form>
                </div>
            </div>
        `,
        bind: (root) => bindSuperAdminFeedback(root)
    };
}

function bindSuperAdminFeedback(root) {
    const state = { items: [], selectedId: null };

    const banner = root.querySelector("#sa-fb-banner");
    const tableWrap = root.querySelector("#sa-fb-table-wrap");
    const countBadge = root.querySelector("#sa-fb-count");
    const detailCard = root.querySelector("#sa-fb-detail");
    const detailTitle = root.querySelector("#sa-fb-detail-title");
    const detailMeta = root.querySelector("#sa-fb-detail-meta");
    const detailMsg = root.querySelector("#sa-fb-detail-msg");
    const statusSel = root.querySelector("#sa-fb-new-status");
    const replyText = root.querySelector("#sa-fb-reply-text");
    const saveBtn = root.querySelector("#sa-fb-save-btn");

    const filterSearch = root.querySelector("#sa-fb-search");
    const filterStatus = root.querySelector("#sa-fb-status");
    const filterCategory = root.querySelector("#sa-fb-category");
    const filterRole = root.querySelector("#sa-fb-role");
    const filterRating = root.querySelector("#sa-fb-rating");

    function updateSummaryKpis(summary) {
        if (!summary) return;
        root.querySelector("#sa-fb-kpi-total").textContent = String(summary.total ?? 0);
        root.querySelector("#sa-fb-kpi-new").textContent = String(summary.newCount ?? 0);
        root.querySelector("#sa-fb-kpi-avg").textContent = summary.ratedCount > 0 ? `${summary.averageRating}/5` : "—";
        root.querySelector("#sa-fb-kpi-done").textContent = String((summary.plannedCount ?? 0) + (summary.resolvedCount ?? 0));

        const navBadge = document.getElementById("sidebar-fb-new-badge");
        if (navBadge) {
            const n = Number(summary.newCount ?? 0);
            navBadge.textContent = n > 0 ? String(n) : "";
            navBadge.style.display = n > 0 ? "inline-flex" : "none";
        }
    }

    function openDetail(id) {
        const item = state.items.find((x) => x.id === id);
        if (!item) return;
        state.selectedId = id;
        detailCard.hidden = false;
        detailTitle.textContent = `${item.referenceNumber} — ${item.subject}`;
        detailMeta.innerHTML = `
            <span><strong>From:</strong> ${escapeHtml(item.senderName)} (${escapeHtml(roleLabel(item.senderRole))})</span>
            ${item.senderEmail ? `<span><strong>Email:</strong> ${escapeHtml(item.senderEmail)}</span>` : ""}
            <span><strong>School:</strong> ${escapeHtml(item.institutionName || "Platform")}</span>
            <span><strong>Type:</strong> ${badgeFor(FEEDBACK_CATEGORIES, item.category)}</span>
            <span><strong>Rating:</strong> ${renderStars(item.rating)}</span>
            <span><strong>Source:</strong> <span class="badge badge-info">${escapeHtml(item.sourceClient || "WEB")}</span></span>
            ${item.pageUrlOrScreen ? `<span><strong>Screen:</strong> ${escapeHtml(item.pageUrlOrScreen)}</span>` : ""}
            <span><strong>Submitted:</strong> ${escapeHtml(formatDateTime(item.createdAt))}</span>
        `;
        detailMsg.textContent = item.message || "";
        statusSel.value = item.status || "NEW";
        replyText.value = item.superAdminReply || "";
        detailCard.scrollIntoView({ behavior: "smooth", block: "nearest" });
    }

    function renderTable() {
        const q = (filterSearch.value || "").trim().toLowerCase();
        const st = filterStatus.value;
        const cat = filterCategory.value;
        const rl = filterRole.value;
        const rt = filterRating.value ? Number(filterRating.value) : null;

        const filtered = state.items.filter((item) => {
            if (st && item.status !== st) return false;
            if (cat && item.category !== cat) return false;
            if (rl && (item.senderRole || "").toUpperCase() !== rl) return false;
            if (rt && item.rating !== rt) return false;
            if (q) {
                const hay = [
                    item.referenceNumber, item.senderName, item.senderEmail,
                    item.senderRole, item.institutionName, item.subject, item.message
                ].filter(Boolean).join(" ").toLowerCase();
                if (!hay.includes(q)) return false;
            }
            return true;
        });

        countBadge.textContent = `${filtered.length} / ${state.items.length} item${state.items.length === 1 ? "" : "s"}`;
        if (filtered.length === 0) {
            tableWrap.innerHTML = `<div class="empty-state">No feedback matches your current filter.</div>`;
            return;
        }

        tableWrap.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Reference</th>
                            <th>Sender</th>
                            <th>School</th>
                            <th>Type &amp; Subject</th>
                            <th>Rating</th>
                            <th>Source</th>
                            <th>Status</th>
                            <th>Date</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((item) => `
                            <tr>
                                <td><strong>${escapeHtml(item.referenceNumber)}</strong></td>
                                <td>
                                    <strong>${escapeHtml(item.senderName)}</strong>
                                    <div style="font-size:0.76rem;color:var(--text-muted);">${escapeHtml(roleLabel(item.senderRole))}${item.senderEmail ? ` • ${escapeHtml(item.senderEmail)}` : ""}</div>
                                </td>
                                <td>${escapeHtml(item.institutionName || "Platform")}</td>
                                <td>
                                    <div>${badgeFor(FEEDBACK_CATEGORIES, item.category)}</div>
                                    <div style="font-weight:600;margin-top:3px;">${escapeHtml(item.subject)}</div>
                                </td>
                                <td style="white-space:nowrap;">${renderStars(item.rating)}</td>
                                <td><span class="badge badge-info">${escapeHtml(item.sourceClient || "WEB")}</span></td>
                                <td>${badgeFor(FEEDBACK_STATUSES, item.status)}</td>
                                <td style="white-space:nowrap;font-size:0.82rem;">${escapeHtml(formatDateTime(item.createdAt))}</td>
                                <td><button type="button" class="btn btn-primary btn-sm" data-sa-fb-open="${escapeHtml(item.id)}">💬 Review</button></td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;

        tableWrap.querySelectorAll("[data-sa-fb-open]").forEach((btn) => {
            btn.addEventListener("click", () => openDetail(btn.dataset.saFbOpen));
        });
    }

    async function loadAll() {
        banner.innerHTML = "";
        try {
            const [listRes, summaryRes] = await Promise.all([
                apiRequest("/feedback"),
                apiRequest("/feedback/summary")
            ]);
            state.items = listRes.data || [];
            updateSummaryKpis(summaryRes.data);
            renderTable();
            if (state.selectedId) {
                openDetail(state.selectedId);
            }
        } catch (err) {
            banner.innerHTML = `<div class="sa-alert error" role="alert">Failed to load feedback inbox: ${escapeHtml(err.message)}</div>`;
            tableWrap.innerHTML = `<div class="empty-state">Unable to load feedback inbox.</div>`;
        }
    }

    root.querySelector("#sa-fb-reply-form").addEventListener("submit", async (e) => {
        e.preventDefault();
        if (!state.selectedId) return;
        saveBtn.disabled = true;
        saveBtn.textContent = "⏳ Saving...";
        try {
            await apiRequest(`/feedback/${encodeURIComponent(state.selectedId)}/respond`, {
                method: "PATCH",
                body: JSON.stringify({
                    status: statusSel.value,
                    superAdminReply: replyText.value.trim()
                })
            });
            banner.innerHTML = `<div class="sa-alert success" role="alert">Response saved and user notified.</div>`;
            showToast("Feedback response saved!", "success");
            await loadAll();
        } catch (err) {
            banner.innerHTML = `<div class="sa-alert error" role="alert">Failed to save response: ${escapeHtml(err.message)}</div>`;
            showToast(err.message, "error");
        } finally {
            saveBtn.disabled = false;
            saveBtn.textContent = "💾 Save Response & Notify User";
        }
    });

    root.querySelector("#sa-fb-close-detail").addEventListener("click", () => {
        detailCard.hidden = true;
        state.selectedId = null;
    });
    root.querySelector("#sa-fb-refresh").addEventListener("click", loadAll);
    [filterSearch, filterStatus, filterCategory, filterRole, filterRating].forEach((el) => {
        el.addEventListener(el === filterSearch ? "input" : "change", renderTable);
    });

    loadAll();
}
