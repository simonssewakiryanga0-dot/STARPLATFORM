import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";

/**
 * Dedicated Teacher & Student Portal views matching Teacher Profile & Student Profile mockups.
 * Strictly isolated to the signed-in user's own school and personal academic scope.
 */
export async function renderRolePortalRoute(route) {
    const user = authStore.getUser();
    const school = user?.institution || { name: "Your School", district: "Kampala", countryCode: "UG" };

    if (route === "tc-dashboard" || route === "tc-profile") {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Teacher Portal — ${escapeHtml(user.firstName)} ${escapeHtml(user.lastName)}</h2>
                        <p class="hero-motto">"Teach • Inspire • Transform"</p>
                    </div>
                </section>
                <div class="grid-2">
                    <div class="glass-card"><div class="card-header"><h3>👤 Profile & Teaching Scope</h3></div><div class="card-body" style="line-height:2;">
                        <div><strong>Full Name:</strong> ${escapeHtml(user.firstName)} ${escapeHtml(user.lastName)}</div>
                        <div><strong>Email:</strong> ${escapeHtml(user.email)}</div>
                        <div><strong>School:</strong> ${escapeHtml(school.name)}</div>
                        <div><strong>Access Scope:</strong> Assigned Classes & Subjects Only</div>
                    </div></div>
                    <div class="glass-card"><div class="card-header"><h3>🔐 Account Security</h3></div><div class="card-body" style="line-height:2;">
                        <div><strong>Authentication:</strong> JWT + Revocable Session Tokens</div>
                        <div><strong>Two-Factor Status:</strong> <span class="badge badge-success">Ready</span></div>
                    </div></div>
                </div>
            `
        };
    }

    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Student Learning Portal — ${escapeHtml(user.firstName)} ${escapeHtml(user.lastName)}</h2>
                    <p class="hero-motto">"Your Learning Journey, Our Priority"</p>
                </div>
            </section>
            <section class="kpi-grid">
                <div class="kpi-card blue"><div class="kpi-icon">🏫</div><div><div class="kpi-value">${escapeHtml(school.code || "SCH")}</div><div class="kpi-label">${escapeHtml(school.name)}</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">📊</div><div><div class="kpi-value">Active</div><div class="kpi-label">Academic Status</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">📅</div><div><div class="kpi-value">Term 1</div><div class="kpi-label">2026 – 2027</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">📖</div><div><div class="kpi-value">Open</div><div class="kpi-label">Digital Library</div></div></div>
            </section>
            <div class="glass-card">
                <div class="card-header"><h3>👤 My Academic Profile</h3></div>
                <div class="card-body" style="line-height:2;">
                    <div><strong>Student Name:</strong> ${escapeHtml(user.firstName)} ${escapeHtml(user.lastName)}</div>
                    <div><strong>Email:</strong> ${escapeHtml(user.email)}</div>
                    <div><strong>School:</strong> ${escapeHtml(school.name)} (${escapeHtml(school.district || "Uganda")})</div>
                    <div><strong>Privacy Guarantee:</strong> You can view only your own academic records, results, attendance, and permitted library resources.</div>
                </div>
            </div>
        `
    };
}
