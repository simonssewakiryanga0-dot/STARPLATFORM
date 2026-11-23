import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { APP_CONFIG } from "../core/config.js";
import { escapeHtml, showModal } from "../components/modal.js";
import { showToast } from "../components/toast.js";

/**
 * Super Administrator Portal Views matching the approved Super Admin mockups:
 * Dashboard, School Management, Add New School (+ live Preview), Subscriptions, Audit Logs, Support & Settings.
 */
export async function renderSuperAdminRoute(route, onNavigate) {
    switch (route) {
        case "sa-schools":
            return renderSchoolsList(onNavigate);
        case "sa-add-school":
            return renderAddSchoolForm(onNavigate);
        case "sa-subscriptions":
            return renderSubscriptionsView();
        case "sa-audit":
            return renderAuditLogsView();
        case "sa-support":
            return renderSuperAdminSupportView();
        case "sa-settings":
            return renderPlatformSettingsView();
        default:
            return renderDashboard(onNavigate);
    }
}

async function renderDashboard(onNavigate) {
    let stats = {
        totalInstitutions: 5,
        activeInstitutions: 5,
        suspendedInstitutions: 0,
        totalUsers: 620,
        activeSubscriptions: 5,
        todayAuditActivities: 24,
        criticalAuditEvents: 0,
        recentActivities: [
            { action: "INSTITUTION_CREATED", reason: "Sample: New school registered — Star College", level: "SUCCESS", createdAt: new Date().toISOString() },
            { action: "SUBSCRIPTION_ASSIGNED", reason: "Sample: Premium UGX plan assigned — T & T Junior School", level: "INFO", createdAt: new Date().toISOString() }
        ]
    };

    if (!authStore.isDemoMode()) {
        try {
            const res = await apiRequest("/super-admin/dashboard");
            stats = res.data;
        } catch (err) {
            showToast(err.message, "error");
        }
    }

    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Welcome Back, Super Admin!</h2>
                    <p>Manage all registered institutions, monitor platform performance, and grow the STAR PLATFORM ecosystem.</p>
                </div>
                <button type="button" class="btn btn-primary" data-jump="sa-add-school">➕ Register New School</button>
            </section>

            <section class="kpi-grid">
                <div class="kpi-card blue"><div class="kpi-icon">🏫</div><div><div class="kpi-value">${stats.totalInstitutions}</div><div class="kpi-label">Total Institutions</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">✅</div><div><div class="kpi-value">${stats.activeInstitutions}</div><div class="kpi-label">Active Schools</div></div></div>
                <div class="kpi-card blue"><div class="kpi-icon">👥</div><div><div class="kpi-value">${stats.totalUsers}</div><div class="kpi-label">Platform Users</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">👑</div><div><div class="kpi-value">${stats.activeSubscriptions}</div><div class="kpi-label">Active Subscriptions</div></div></div>
            </section>

            <section class="grid-2-1">
                <div class="glass-card">
                    <div class="card-header"><h3>📊 Platform Quick Actions</h3></div>
                    <div class="card-body">
                        <div class="quick-actions-grid">
                            <button type="button" class="quick-tile" data-jump="sa-add-school"><span class="qt-icon">🏫</span><span>Add School</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-schools"><span class="qt-icon">📋</span><span>Manage Schools</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-subscriptions"><span class="qt-icon">👑</span><span>Subscriptions</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-audit"><span class="qt-icon">🛡️</span><span>Audit Logs</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-support"><span class="qt-icon">🎧</span><span>Support Tickets</span></button>
                            <button type="button" class="quick-tile" data-jump="sa-settings"><span class="qt-icon">⚙️</span><span>System Settings</span></button>
                        </div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header"><h3>🕒 Recent Platform Activity</h3></div>
                    <div class="card-body">
                        ${(stats.recentActivities || []).length === 0
                            ? `<div class="empty-state">No audit activity recorded yet.</div>`
                            : stats.recentActivities.map(a => `
                                <div style="padding:8px 0;border-bottom:1px solid #ebf1f8;display:flex;justify-content:space-between;gap:8px;">
                                    <div>
                                        <div style="font-weight:700;font-size:0.86rem;">${escapeHtml(a.action)}</div>
                                        <div style="font-size:0.8rem;color:#5b708b;">${escapeHtml(a.reason || "")}</div>
                                    </div>
                                    <span class="badge ${a.level === "CRITICAL" ? "badge-danger" : a.level === "WARNING" ? "badge-warning" : "badge-success"}">${escapeHtml(a.level)}</span>
                                </div>
                            `).join("")}
                    </div>
                </div>
            </section>
        `,
        bind: (root) => {
            root.querySelectorAll("[data-jump]").forEach(b => b.addEventListener("click", () => onNavigate(b.dataset.jump)));
        }
    };
}

async function renderSchoolsList(onNavigate) {
    let schools = [
        { id: "1", institutionCode: "TTJS", institutionName: "T & T Junior School", institutionType: "PRIMARY", district: "Kampala", email: "info@ttjuniorschool.ac.ug", status: "ACTIVE" },
        { id: "2", institutionCode: "VPS", institutionName: "Victoria Primary School", institutionType: "PRIMARY", district: "Kampala", email: "info@vps.ac.ug", status: "ACTIVE" },
        { id: "3", institutionCode: "AROMAX", institutionName: "Aromax Secondary School", institutionType: "SECONDARY", district: "Wakiso", email: "info@aromax.ac.ug", status: "ACTIVE" }
    ];

    if (!authStore.isDemoMode()) {
        try {
            const res = await apiRequest("/super-admin/institutions?size=50");
            schools = res.data.items || [];
        } catch (err) {
            showToast(err.message, "error");
        }
    }

    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>School Management</h2>
                    <p>Monitor, activate, suspend, and configure all educational institutions on STAR PLATFORM.</p>
                </div>
                <button type="button" class="btn btn-primary" data-jump="sa-add-school">➕ Add New School</button>
            </section>

            <div class="glass-card">
                <div class="card-header"><h3>🏫 Registered Institutions (${schools.length})</h3></div>
                <div class="card-body">
                    <div class="table-responsive">
                        <table class="data-table">
                            <thead>
                                <tr><th>Code</th><th>Institution Name</th><th>Type</th><th>District</th><th>Email</th><th>Status</th></tr>
                            </thead>
                            <tbody>
                                ${schools.length === 0
                                    ? `<tr><td colspan="6" class="empty-state">No institutions registered yet. Click "Add New School" to onboard your first institution.</td></tr>`
                                    : schools.map(s => `
                                        <tr>
                                            <td><strong>${escapeHtml(s.institutionCode)}</strong></td>
                                            <td>${escapeHtml(s.institutionName)}</td>
                                            <td>${escapeHtml(s.institutionType)}</td>
                                            <td>${escapeHtml(s.district || "-")}</td>
                                            <td>${escapeHtml(s.email)}</td>
                                            <td><span class="badge ${s.status === "ACTIVE" ? "badge-success" : "badge-danger"}">${escapeHtml(s.status)}</span></td>
                                        </tr>
                                    `).join("")}
                            </tbody>
                        </table>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => {
            root.querySelectorAll("[data-jump]").forEach(b => b.addEventListener("click", () => onNavigate(b.dataset.jump)));
        }
    };
}

async function renderAddSchoolForm(onNavigate) {
    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Add New School</h2>
                    <p>Register a new educational institution, provision its School Admin, and assign its subscription package.</p>
                </div>
                <button type="button" class="btn btn-ghost" data-jump="sa-schools">← Back to Schools</button>
            </section>

            <section class="grid-2-1">
                <div class="glass-card">
                    <div class="card-header"><h3>➕ School Information</h3></div>
                    <div class="card-body">
                        <form id="add-school-form" class="form-grid">
                            <div class="form-group">
                                <label class="form-label">School Code <span class="req">*</span></label>
                                <input class="form-control" name="institutionCode" id="f-code" required placeholder="e.g. TTJS or GVSS">
                            </div>
                            <div class="form-group">
                                <label class="form-label">School Name <span class="req">*</span></label>
                                <input class="form-control" name="institutionName" id="f-name" required placeholder="Enter official school name">
                            </div>
                            <div class="form-group">
                                <label class="form-label">Institution Type <span class="req">*</span></label>
                                <select class="form-control" name="institutionType" id="f-type" required>
                                    <option value="PRIMARY">Primary School</option>
                                    <option value="SECONDARY">Secondary School</option>
                                    <option value="VOCATIONAL">Vocational Institution</option>
                                    <option value="TECHNICAL">Technical Institution</option>
                                    <option value="COLLEGE">College</option>
                                    <option value="UNIVERSITY">University</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label">District</label>
                                <input class="form-control" name="district" id="f-district" placeholder="e.g. Kampala">
                            </div>
                            <div class="form-group">
                                <label class="form-label">Official Email <span class="req">*</span></label>
                                <input class="form-control" type="email" name="email" id="f-email" required placeholder="info@school.ac.ug">
                            </div>
                            <div class="form-group">
                                <label class="form-label">Phone Number</label>
                                <input class="form-control" name="phoneNumber" id="f-phone" placeholder="+256 700 123 456">
                            </div>
                            <div class="form-group full-width">
                                <label class="form-label">School Motto</label>
                                <input class="form-control" name="motto" id="f-motto" placeholder="Together for Academic Excellence">
                            </div>
                            <div class="form-group">
                                <label class="form-label">School Admin Email (Optional)</label>
                                <input class="form-control" type="email" name="adminEmail" placeholder="admin@school.ac.ug">
                            </div>
                            <div class="form-group">
                                <label class="form-label">School Admin Password</label>
                                <input class="form-control" type="password" name="adminPassword" placeholder="Minimum 8 characters">
                            </div>
                            <div class="form-group">
                                <label class="form-label">Subscription Package <span class="req">*</span></label>
                                <select class="form-control" name="subscriptionPlanCode">
                                    <option value="STANDARD_UG">Standard School (UGX 800,000 / Year)</option>
                                    <option value="PREMIUM_UG">Premium Institution (UGX 1,500,000 / Year)</option>
                                    <option value="FREE_TIER">Free Access Plan (UGX 0)</option>
                                </select>
                            </div>
                            <div class="form-actions full-width">
                                <button type="submit" class="btn btn-primary">💾 Save School</button>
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
                                <div>📞 Phone: <strong id="prev-phone">+256 700 123 456</strong></div>
                                <div>✉️ Email: <strong id="prev-email">info@school.ac.ug</strong></div>
                            </div>
                            <div style="margin-top:14px;"><span class="badge badge-success">✅ Status: Active</span></div>
                        </div>
                    </div>
                </div>
            </section>
        `,
        bind: (root) => {
            root.querySelectorAll("[data-jump]").forEach(b => b.addEventListener("click", () => onNavigate(b.dataset.jump)));
            const syncPreview = () => {
                document.getElementById("prev-name").textContent = document.getElementById("f-name").value || "School Name";
                document.getElementById("prev-type").textContent = document.getElementById("f-type").value;
                document.getElementById("prev-motto").textContent = `"${document.getElementById("f-motto").value || "Together for Academic Excellence"}"`;
                document.getElementById("prev-loc").textContent = `${document.getElementById("f-district").value || "Kampala"}, UG`;
                document.getElementById("prev-phone").textContent = document.getElementById("f-phone").value || "+256 700 123 456";
                document.getElementById("prev-email").textContent = document.getElementById("f-email").value || "info@school.ac.ug";
            };
            root.querySelectorAll("#add-school-form input, #add-school-form select").forEach(el => el.addEventListener("input", syncPreview));

            document.getElementById("add-school-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                const fd = new FormData(e.target);
                const payload = Object.fromEntries(fd.entries());
                if (authStore.isDemoMode()) {
                    showModal({ type: "success", title: "Preview Confirmed", message: `${payload.institutionName} validated cleanly! Start the Spring Boot backend to save to PostgreSQL.` });
                    return;
                }
                try {
                    await apiRequest("/super-admin/institutions", { method: "POST", body: JSON.stringify(payload) });
                    showModal({
                        type: "success",
                        title: "School Added Successfully!",
                        message: `${payload.institutionName} has been registered on STAR PLATFORM.`,
                        onConfirm: () => onNavigate("sa-schools")
                    });
                } catch (err) {
                    showModal({ type: "danger", title: "Registration Error", message: err.message });
                }
            });
        }
    };
}

async function renderSubscriptionsView() {
    let plans = [
        { planCode: "FREE_TIER", planName: "Free Access Plan", priceAmount: 0, currencyCode: "UGX", billingInterval: "FREE", description: "Limited free access preserving school records after expiry" },
        { planCode: "STANDARD_UG", planName: "Standard School", priceAmount: 800000, currencyCode: "UGX", billingInterval: "YEARLY", description: "Core academics, attendance, marks, and report cards" },
        { planCode: "PREMIUM_UG", planName: "Premium Institution", priceAmount: 1500000, currencyCode: "UGX", billingInterval: "YEARLY", description: "Full suite with live exams and custom report templates" }
    ];
    if (!authStore.isDemoMode()) {
        try {
            const res = await apiRequest("/subscription/plans");
            plans = res.data || [];
        } catch (err) { showToast(err.message, "error"); }
    }
    return {
        html: `
            <section class="hero-banner"><div><h2>Subscriptions & Plans</h2><p>Manage platform packages and expired-plan Free Access transitions.</p></div></section>
            <div class="grid-3">
                ${plans.map(p => `
                    <div class="glass-card">
                        <div class="card-header"><h3>${escapeHtml(p.planName)}</h3><span class="badge badge-info">${escapeHtml(p.billingInterval)}</span></div>
                        <div class="card-body">
                            <div style="font-size:1.5rem;font-weight:800;color:#0d47a1;margin-bottom:8px;">${escapeHtml(p.currencyCode)} ${Number(p.priceAmount).toLocaleString()}</div>
                            <p style="color:#415a77;font-size:0.88rem;">${escapeHtml(p.description || "")}</p>
                            <span class="badge badge-success">Code: ${escapeHtml(p.planCode)}</span>
                        </div>
                    </div>
                `).join("")}
            </div>
        `
    };
}

async function renderAuditLogsView() {
    let logs = [
        { createdAt: new Date().toISOString(), action: "INSTITUTION_CREATED", entityType: "Institution", level: "SUCCESS", reason: "Sample: Added T & T Junior School" },
        { createdAt: new Date().toISOString(), action: "MARKS_APPROVED", entityType: "AssessmentResult", level: "INFO", reason: "Sample: Approved Term 1 Mathematics marks" }
    ];
    if (!authStore.isDemoMode()) {
        try {
            const res = await apiRequest("/super-admin/audit-logs?size=30");
            logs = res.data.items || [];
        } catch (err) { showToast(err.message, "error"); }
    }
    return {
        html: `
            <section class="hero-banner"><div><h2>Audit Logs</h2><p>Track all platform and institutional security events.</p></div></section>
            <div class="glass-card">
                <div class="card-header"><h3>🛡️ Security Audit Trail</h3></div>
                <div class="card-body">
                    <div class="table-responsive">
                        <table class="data-table">
                            <thead><tr><th>Timestamp</th><th>Action</th><th>Entity</th><th>Description</th><th>Level</th></tr></thead>
                            <tbody>
                                ${logs.map(l => `
                                    <tr>
                                        <td>${new Date(l.createdAt).toLocaleString()}</td>
                                        <td><strong>${escapeHtml(l.action)}</strong></td>
                                        <td>${escapeHtml(l.entityType)}</td>
                                        <td>${escapeHtml(l.reason || "-")}</td>
                                        <td><span class="badge ${l.level === "CRITICAL" ? "badge-danger" : l.level === "WARNING" ? "badge-warning" : "badge-success"}">${escapeHtml(l.level)}</span></td>
                                    </tr>
                                `).join("")}
                            </tbody>
                        </table>
                    </div>
                </div>
            </div>
        `
    };
}

async function renderSuperAdminSupportView() {
    let tickets = [];
    if (!authStore.isDemoMode()) {
        try { tickets = (await apiRequest("/support/tickets")).data || []; } catch (err) { showToast(err.message, "error"); }
    }
    return {
        html: `
            <section class="hero-banner"><div><h2>Help & Support Management</h2><p>Review and resolve institutional support requests across STAR PLATFORM.</p></div></section>
            <div class="glass-card">
                <div class="card-header"><h3>🎧 Platform Support Tickets</h3></div>
                <div class="card-body">
                    ${tickets.length === 0 ? `<div class="empty-state">No open support tickets at the moment.</div>` : `
                        <div class="table-responsive"><table class="data-table">
                            <thead><tr><th>Ref</th><th>Category</th><th>Subject</th><th>Priority</th><th>Status</th></tr></thead>
                            <tbody>${tickets.map(t => `<tr><td><strong>${escapeHtml(t.referenceNumber)}</strong></td><td>${escapeHtml(t.category)}</td><td>${escapeHtml(t.subject)}</td><td>${escapeHtml(t.priority)}</td><td><span class="badge badge-info">${escapeHtml(t.status)}</span></td></tr>`).join("")}</tbody>
                        </table></div>`}
                </div>
            </div>
        `
    };
}

async function renderPlatformSettingsView() {
    return {
        html: `
            <section class="hero-banner"><div><h2>Platform Settings</h2><p>STAR PLATFORM v1.0.0 — Java 21 LTS &bull; Spring Boot 3.4.5 &bull; PostgreSQL 18 with Row-Level Security.</p></div></section>
            <div class="grid-2">
                <div class="glass-card">
                    <div class="card-header"><h3>⚙️ System Information</h3></div>
                    <div class="card-body" style="line-height:2;">
                        <div><strong>Platform:</strong> STAR PLATFORM (Learn • Manage • Excel)</div>
                        <div><strong>Backend Stack:</strong> Java 21 LTS + Spring Boot 3.4.5</div>
                        <div><strong>Database Engine:</strong> PostgreSQL 18 + Flyway Migrations (V1–V14)</div>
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
