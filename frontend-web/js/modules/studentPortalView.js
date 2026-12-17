import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";
import { fetchAuthorizedBlobUrl, getInitials } from "../core/mediaHelper.js";
import { mountSelfAvatarCard } from "../components/selfAvatarCard.js";
import { renderChangePasswordCard, bindChangePasswordForm } from "../components/changePasswordCard.js";
import { startGatewayCheckout } from "../components/gatewayCheckoutModal.js";

const PAYMENT_METHOD_LABELS = {
    CASH: "Cash",
    MOBILE_MONEY: "Mobile Money",
    BANK_TRANSFER: "Bank Transfer",
    ONLINE: "Online"
};

function formatUgx(amount, currency = "UGX") {
    const n = Number(amount || 0);
    return `${currency || "UGX"} ${n.toLocaleString("en-US", { maximumFractionDigits: 2 })}`;
}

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

function attendanceBadge(status) {
    switch (status) {
        case "PRESENT":
            return `<span class="badge badge-success">Present</span>`;
        case "LATE":
            return `<span class="badge badge-warning">Late</span>`;
        case "EXCUSED":
            return `<span class="badge badge-info">Excused</span>`;
        default:
            return `<span class="badge badge-danger">Absent</span>`;
    }
}

function resultStatusBadge(status) {
    switch (status) {
        case "PUBLISHED":
            return `<span class="badge badge-success">Published</span>`;
        case "APPROVED":
            return `<span class="badge badge-info">Approved</span>`;
        default:
            return `<span class="badge badge-warning">Calculated</span>`;
    }
}

function invoiceBadge(inv) {
    const overdueTag = inv.overdue ? ` <span class="badge badge-danger">Past Due</span>` : "";
    switch (inv.status) {
        case "PAID":
            return `<span class="badge badge-success">Paid</span>`;
        case "PARTIAL":
            return `<span class="badge badge-warning">Partially Paid</span>${overdueTag}`;
        case "CANCELLED":
            return `<span class="badge badge-danger">Cancelled</span>`;
        default:
            return `<span class="badge badge-danger">Unpaid</span>${overdueTag}`;
    }
}

function loanStatusBadge(loan) {
    if (loan.status === "RETURNED") {
        return `<span class="badge badge-success">Returned</span>`;
    }
    if (loan.status === "LOST") {
        return `<span class="badge badge-danger">Lost</span>`;
    }
    if (loan.overdue) {
        return `<span class="badge badge-danger">Overdue (${loan.overdueDays}d)</span>`;
    }
    return `<span class="badge badge-warning">Issued</span>`;
}

/**
 * Live Student Portal Module.
 * Scoped strictly to the signed-in student's JWT-derived identity:
 *  - GET /api/v1/portal/student/me
 *  - GET /api/v1/portal/student/me/report-card/pdf?enrollmentId=&academicPeriodId=
 *  - GET /api/v1/portal/student/me/finance/payments/{paymentId}/receipt/pdf
 */
export async function renderStudentPortal(initialTab = "overview") {
    const user = authStore.getUser();
    const school = user?.institution || { name: "Your School", district: "", countryCode: "UG" };
    const safeTab = ["overview", "results", "attendance", "finance", "library", "profile"].includes(initialTab)
        ? initialTab
        : "overview";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Student Learning Portal — ${escapeHtml(user?.firstName || "")} ${escapeHtml(user?.lastName || "")}</h2>
                        <p class="hero-motto">"Your Learning Journey, Our Priority"</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="portal-alert warning" role="alert">
                            Sign in with a live Student account connected to the Spring Boot backend to view your own results, report cards, attendance, fee balance, and library loans.
                        </div>
                    </div>
                </div>
            `
        };
    }

    return {
        html: `
            <section class="hero-banner">
                <div class="stu-hero-identity">
                    <div id="sp-hero-avatar-slot">
                        <span class="stu-avatar stu-avatar-fallback stu-avatar-hero">${escapeHtml(getInitials(user?.firstName, user?.lastName, "ST"))}</span>
                    </div>
                    <div>
                        <h2 id="sp-hero-title">Student Portal — ${escapeHtml(user?.firstName || "")} ${escapeHtml(user?.lastName || "")}</h2>
                        <p id="sp-hero-sub">${escapeHtml(school.name)} &bull; Personal academic, attendance, finance &amp; library records.</p>
                    </div>
                </div>
                <button type="button" class="btn btn-ghost" id="sp-refresh-btn">🔄 Refresh</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">📊</div><div><div class="kpi-value" id="sp-kpi-average">0.0%</div><div class="kpi-label" id="sp-kpi-subjects">Average (0 Subjects)</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">📅</div><div><div class="kpi-value" id="sp-kpi-attendance">0.0%</div><div class="kpi-label" id="sp-kpi-att-sub">Attendance (0 Sessions)</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">💰</div><div><div class="kpi-value" id="sp-kpi-balance">UGX 0</div><div class="kpi-label">Fee Balance Due</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">📖</div><div><div class="kpi-value" id="sp-kpi-loans">0</div><div class="kpi-label" id="sp-kpi-overdue-sub">Active Library Loans</div></div></div>
            </section>

            <div id="sp-banner-area"></div>

            <div class="portal-tabs" role="tablist" aria-label="Student Portal Sections">
                <button type="button" class="portal-tab ${safeTab === "overview" ? "active" : ""}" data-sp-tab="overview" role="tab" aria-selected="${safeTab === "overview"}">🏠 Overview</button>
                <button type="button" class="portal-tab ${safeTab === "results" ? "active" : ""}" data-sp-tab="results" role="tab" aria-selected="${safeTab === "results"}">📊 Results &amp; Report Card</button>
                <button type="button" class="portal-tab ${safeTab === "attendance" ? "active" : ""}" data-sp-tab="attendance" role="tab" aria-selected="${safeTab === "attendance"}">📅 Attendance History</button>
                <button type="button" class="portal-tab ${safeTab === "finance" ? "active" : ""}" data-sp-tab="finance" role="tab" aria-selected="${safeTab === "finance"}">💰 Fees &amp; Receipts</button>
                <button type="button" class="portal-tab ${safeTab === "library" ? "active" : ""}" data-sp-tab="library" role="tab" aria-selected="${safeTab === "library"}">📖 Library &amp; Loans</button>
                <button type="button" class="portal-tab ${safeTab === "profile" ? "active" : ""}" data-sp-tab="profile" role="tab" aria-selected="${safeTab === "profile"}">👤 My Profile</button>
            </div>

            <!-- TAB 1: OVERVIEW -->
            <div class="portal-panel" data-sp-panel="overview" ${safeTab === "overview" ? "" : "hidden"}>
                <div class="grid-2">
                    <div class="glass-card">
                        <div class="card-header"><h3>🎓 Current Academic Standing</h3></div>
                        <div class="card-body" id="sp-overview-enrollment">
                            <div class="empty-state">Loading enrollment...</div>
                        </div>
                    </div>
                    <div class="glass-card">
                        <div class="card-header"><h3>⚡ Quick Actions</h3></div>
                        <div class="card-body">
                            <div class="portal-quick-grid">
                                <button type="button" class="btn btn-primary" id="sp-quick-pdf">📄 Download Report Card PDF</button>
                                <button type="button" class="btn btn-ghost" data-sp-jump="results">📊 View My Results</button>
                                <button type="button" class="btn btn-ghost" data-sp-jump="finance">💰 View Invoices &amp; Receipts</button>
                                <button type="button" class="btn btn-ghost" data-sp-jump="library">📖 Check Library Loans</button>
                            </div>
                        </div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header">
                        <h3>📌 Recent Results Summary</h3>
                        <button type="button" class="btn btn-ghost btn-sm" data-sp-jump="results">See All Results →</button>
                    </div>
                    <div class="card-body" id="sp-overview-results">
                        <div class="empty-state">Loading results...</div>
                    </div>
                </div>
            </div>

            <!-- TAB 2: RESULTS & REPORT CARD -->
            <div class="portal-panel" data-sp-panel="results" ${safeTab === "results" ? "" : "hidden"}>
                <div class="glass-card">
                    <div class="card-header">
                        <h3>📄 Official PDF Report Card</h3>
                        <span class="badge badge-info" id="sp-results-badge">0 results</span>
                    </div>
                    <div class="card-body">
                        <div class="portal-selector-grid">
                            <div class="form-group">
                                <label class="form-label" for="sp-res-enrollment">Enrollment / Class</label>
                                <select class="form-control" id="sp-res-enrollment">
                                    <option value="">All Enrollments</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="sp-res-period">Academic Period</label>
                                <select class="form-control" id="sp-res-period">
                                    <option value="">All Periods</option>
                                </select>
                            </div>
                        </div>

                        <div class="portal-toolbar">
                            <div class="portal-toolbar-actions">
                                <button type="button" class="btn btn-primary" id="sp-download-report-btn">📄 Download PDF Report Card</button>
                                <button type="button" class="btn btn-ghost" id="sp-open-report-btn">👁️ Open PDF in New Tab</button>
                            </div>
                            <span class="portal-muted" id="sp-results-meta">Showing your own calculated results only.</span>
                        </div>

                        <div id="sp-results-container">
                            <div class="empty-state">Loading your results...</div>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 3: ATTENDANCE HISTORY -->
            <div class="portal-panel" data-sp-panel="attendance" ${safeTab === "attendance" ? "" : "hidden"}>
                <div class="glass-card">
                    <div class="card-header">
                        <h3>📅 My Attendance Summary &amp; History</h3>
                        <div class="portal-inline-filter">
                            <select class="form-control" id="sp-att-filter" aria-label="Filter attendance by status">
                                <option value="">All Statuses</option>
                                <option value="PRESENT">Present</option>
                                <option value="ABSENT">Absent</option>
                                <option value="LATE">Late</option>
                                <option value="EXCUSED">Excused</option>
                            </select>
                        </div>
                    </div>
                    <div class="card-body">
                        <div class="portal-mini-stats" id="sp-att-stats"></div>
                        <div id="sp-att-container">
                            <div class="empty-state">Loading your attendance history...</div>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 4: FEES, INVOICES & RECEIPTS -->
            <div class="portal-panel" data-sp-panel="finance" ${safeTab === "finance" ? "" : "hidden"}>
                <div class="portal-mini-stats" id="sp-fin-stats" style="margin-bottom:var(--space-4);"></div>

                <div class="grid-2-1" style="margin-bottom:var(--space-4);">
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>🧾 My Fee Invoices</h3>
                            <span class="badge badge-info" id="sp-inv-badge">0 invoices</span>
                        </div>
                        <div class="card-body" id="sp-invoices-container">
                            <div class="empty-state">Loading your fee invoices...</div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header">
                            <h3>💳 Pay Fees Now (UGX)</h3>
                            <span class="badge badge-success">Instant Receipt</span>
                        </div>
                        <div class="card-body">
                            <div id="sp-pay-form-msg"></div>
                            <form id="sp-pay-form" novalidate>
                                <div class="form-group">
                                    <label for="sp-pay-invoice">Select Unpaid / Partial Invoice *</label>
                                    <select id="sp-pay-invoice" class="form-control" required>
                                        <option value="">-- Select invoice to pay --</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label for="sp-pay-amount">Amount to Pay (UGX) *</label>
                                    <input id="sp-pay-amount" type="number" min="1" step="1" class="form-control" placeholder="e.g. 150000" required>
                                    <small id="sp-pay-balance-hint" style="color:var(--text-muted);display:block;margin-top:4px;"></small>
                                </div>
                                <div class="form-group">
                                    <label for="sp-pay-method">Payment Method *</label>
                                    <select id="sp-pay-method" class="form-control" required>
                                        <option value="MOBILE_MONEY">Mobile Money (MTN / Airtel)</option>
                                        <option value="BANK_TRANSFER">Bank Transfer</option>
                                        <option value="ONLINE">Online / Card</option>
                                        <option value="CASH">Cash</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label for="sp-pay-phone">Payer Phone Number</label>
                                    <input id="sp-pay-phone" type="tel" class="form-control" placeholder="+256 772 000 000" maxlength="30">
                                </div>
                                <div class="form-group">
                                    <label for="sp-pay-notes">Notes / Reference (Optional)</label>
                                    <input id="sp-pay-notes" type="text" class="form-control" placeholder="e.g. Partial tuition payment" maxlength="200">
                                </div>
                                <button type="submit" class="btn btn-success" id="sp-pay-submit-btn" style="width:100%;">
                                    💳 Pay Fees Now
                                </button>
                                <button type="button" class="btn btn-primary" id="sp-pay-gateway-btn" style="width:100%;margin-top:8px;">
                                    🌐 Pay via Flutterwave / Mobile Money
                                </button>
                            </form>
                        </div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header">
                        <h3>💳 My Payment History &amp; PDF Receipts</h3>
                        <span class="badge badge-info" id="sp-pay-badge">0 payments</span>
                    </div>
                    <div class="card-body" id="sp-payments-container">
                        <div class="empty-state">Loading your payment receipts...</div>
                    </div>
                </div>
            </div>

            <!-- TAB 5: LIBRARY LOANS & CATALOG -->
            <div class="portal-panel" data-sp-panel="library" ${safeTab === "library" ? "" : "hidden"}>
                <div class="portal-mini-stats" id="sp-lib-stats" style="margin-bottom:var(--space-4);"></div>

                <div class="glass-card">
                    <div class="card-header">
                        <h3>📚 My Borrowed Books &amp; Overdue Status</h3>
                        <span class="badge badge-info" id="sp-loans-badge">0 loans</span>
                    </div>
                    <div class="card-body" id="sp-loans-container">
                        <div class="empty-state">Loading your library loans...</div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header">
                        <h3>🔍 School Library Catalog</h3>
                        <div class="portal-inline-filter">
                            <input type="search" class="form-control" id="sp-lib-search" placeholder="Search books or digital materials...">
                        </div>
                    </div>
                    <div class="card-body" id="sp-catalog-container">
                        <div class="empty-state">Loading school library catalog...</div>
                    </div>
                </div>
            </div>

            <!-- TAB 6: MY PROFILE -->
            <div class="portal-panel" data-sp-panel="profile" ${safeTab === "profile" ? "" : "hidden"}>
                <div class="grid-2" id="sp-profile-container">
                    <div class="glass-card"><div class="card-header"><h3>👤 My Student Profile</h3></div><div class="card-body"><div class="empty-state">Loading profile...</div></div></div>
                </div>
            </div>
        `,
        bind: (root) => {
            initStudentPortalController(root, safeTab);
        }
    };
}

function initStudentPortalController(root, initialTab) {
    const state = {
        activeTab: initialTab,
        overview: null,
        isBusy: false,
        photoBlobUrl: null
    };

    const bannerArea = root.querySelector("#sp-banner-area");
    const refreshBtn = root.querySelector("#sp-refresh-btn");
    const tabs = Array.from(root.querySelectorAll("[data-sp-tab]"));
    const panels = Array.from(root.querySelectorAll("[data-sp-panel]"));

    const kpiAverage = root.querySelector("#sp-kpi-average");
    const kpiSubjects = root.querySelector("#sp-kpi-subjects");
    const kpiAttendance = root.querySelector("#sp-kpi-attendance");
    const kpiAttSub = root.querySelector("#sp-kpi-att-sub");
    const kpiBalance = root.querySelector("#sp-kpi-balance");
    const kpiLoans = root.querySelector("#sp-kpi-loans");
    const kpiOverdueSub = root.querySelector("#sp-kpi-overdue-sub");

    const overviewEnrollment = root.querySelector("#sp-overview-enrollment");
    const overviewResults = root.querySelector("#sp-overview-results");
    const quickPdfBtn = root.querySelector("#sp-quick-pdf");

    const resEnrollmentSelect = root.querySelector("#sp-res-enrollment");
    const resPeriodSelect = root.querySelector("#sp-res-period");
    const downloadReportBtn = root.querySelector("#sp-download-report-btn");
    const openReportBtn = root.querySelector("#sp-open-report-btn");
    const resultsBadge = root.querySelector("#sp-results-badge");
    const resultsMeta = root.querySelector("#sp-results-meta");
    const resultsContainer = root.querySelector("#sp-results-container");

    const attFilter = root.querySelector("#sp-att-filter");
    const attStats = root.querySelector("#sp-att-stats");
    const attContainer = root.querySelector("#sp-att-container");

    const finStats = root.querySelector("#sp-fin-stats");
    const invBadge = root.querySelector("#sp-inv-badge");
    const invoicesContainer = root.querySelector("#sp-invoices-container");
    const payBadge = root.querySelector("#sp-pay-badge");
    const paymentsContainer = root.querySelector("#sp-payments-container");
    const payForm = root.querySelector("#sp-pay-form");
    const payFormMsg = root.querySelector("#sp-pay-form-msg");
    const payInvSelect = root.querySelector("#sp-pay-invoice");
    const payAmountInput = root.querySelector("#sp-pay-amount");
    const payBalanceHint = root.querySelector("#sp-pay-balance-hint");
    const payMethodSelect = root.querySelector("#sp-pay-method");
    const payPhoneInput = root.querySelector("#sp-pay-phone");
    const payNotesInput = root.querySelector("#sp-pay-notes");
    const paySubmitBtn = root.querySelector("#sp-pay-submit-btn");
    const payGatewayBtn = root.querySelector("#sp-pay-gateway-btn");

    function createStudentIdempotencyKey() {
        if (window.crypto && typeof window.crypto.randomUUID === "function") {
            return `stupay-${window.crypto.randomUUID()}`;
        }
        return `stupay-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
    }
    state.payIdempotencyKey = createStudentIdempotencyKey();

    const libStats = root.querySelector("#sp-lib-stats");
    const loansBadge = root.querySelector("#sp-loans-badge");
    const loansContainer = root.querySelector("#sp-loans-container");
    const libSearch = root.querySelector("#sp-lib-search");
    const catalogContainer = root.querySelector("#sp-catalog-container");

    const profileContainer = root.querySelector("#sp-profile-container");
    const heroAvatarSlot = root.querySelector("#sp-hero-avatar-slot");

    async function hydrateOwnStudentPhoto() {
        const st = state.overview?.student;
        if (!st) return;
        const initials = getInitials(st.firstName, st.lastName, "ST");
        if (state.photoBlobUrl) {
            URL.revokeObjectURL(state.photoBlobUrl);
            state.photoBlobUrl = null;
        }
        if (st.profileImageKey) {
            state.photoBlobUrl = await fetchAuthorizedBlobUrl("/portal/student/me/photo");
        }
        if (heroAvatarSlot) {
            heroAvatarSlot.innerHTML = state.photoBlobUrl
                ? `<img src="${state.photoBlobUrl}" alt="${escapeHtml(st.firstName)}" class="stu-avatar stu-avatar-hero">`
                : `<span class="stu-avatar stu-avatar-fallback stu-avatar-hero">${escapeHtml(initials)}</span>`;
        }
        const profileSlot = root.querySelector("#sp-profile-avatar-slot");
        if (profileSlot) {
            profileSlot.innerHTML = state.photoBlobUrl
                ? `<img src="${state.photoBlobUrl}" alt="${escapeHtml(st.firstName)}" class="stu-avatar stu-avatar-lg">`
                : `<span class="stu-avatar stu-avatar-fallback stu-avatar-lg">${escapeHtml(initials)}</span>`;
        }
    }

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="portal-alert ${escapeHtml(type)}" role="alert">${escapeHtml(message)}</div>`;
    }

    function switchTab(tabName) {
        state.activeTab = tabName;
        tabs.forEach((btn) => {
            const active = btn.dataset.spTab === tabName;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", String(active));
        });
        panels.forEach((panel) => {
            panel.hidden = panel.dataset.spPanel !== tabName;
        });
    }

    function renderHeaderAndKpis() {
        const d = state.overview;
        if (!d) return;
        const st = d.student;
        const school = authStore.getUser()?.institution?.name || "Your School";
        const activeEnroll = (d.enrollments || []).find((e) => e.enrollmentStatus === "ACTIVE") || (d.enrollments || [])[0];

        const heroTitle = root.querySelector("#sp-hero-title");
        const heroSub = root.querySelector("#sp-hero-sub");
        if (heroTitle && st) {
            heroTitle.textContent = `Student Portal — ${st.firstName} ${st.lastName}`;
        }
        if (heroSub && st) {
            const classLabel = activeEnroll ? `${activeEnroll.unitCode} (${activeEnroll.unitName})` : "Enrolled Student";
            heroSub.textContent = `${school} • Admission No: ${st.admissionNumber} • ${classLabel}`;
        }

        const results = d.results || [];
        const avg = results.length > 0
            ? results.reduce((sum, r) => sum + Number(r.totalScore || 0), 0) / results.length
            : 0;
        kpiAverage.textContent = `${avg.toFixed(1)}%`;
        kpiSubjects.textContent = `Average (${results.length} Subject${results.length === 1 ? "" : "s"})`;

        const att = d.attendance || { totalSessions: 0, attendancePercentage: 0 };
        kpiAttendance.textContent = `${Number(att.attendancePercentage || 0).toFixed(1)}%`;
        kpiAttSub.textContent = `Attendance (${att.totalSessions} Session${att.totalSessions === 1 ? "" : "s"})`;

        const fin = d.finance || { totalBalance: 0, currencyCode: "UGX" };
        kpiBalance.textContent = formatUgx(fin.totalBalance, fin.currencyCode);

        const lib = d.library || { activeLoansCount: 0, overdueLoansCount: 0 };
        kpiLoans.textContent = String(lib.activeLoansCount || 0);
        kpiOverdueSub.textContent = lib.overdueLoansCount > 0
            ? `${lib.overdueLoansCount} Overdue Loan${lib.overdueLoansCount === 1 ? "" : "s"}`
            : "Active Library Loans";
    }

    function renderOverviewTab() {
        const d = state.overview;
        const enrollments = d?.enrollments || [];
        const active = enrollments.find((e) => e.enrollmentStatus === "ACTIVE") || enrollments[0];
        const st = d?.student;

        if (!active) {
            overviewEnrollment.innerHTML = `<div class="empty-state">No active class enrollment recorded yet.</div>`;
        } else {
            const stream = active.streamName ? ` (${active.streamName})` : "";
            overviewEnrollment.innerHTML = `
                <div class="portal-detail-grid">
                    <div><strong>Admission Number:</strong> ${escapeHtml(st?.admissionNumber || "-")}</div>
                    <div><strong>Status:</strong> <span class="badge badge-success">${escapeHtml(active.enrollmentStatus)}</span></div>
                    <div><strong>Current Class:</strong> ${escapeHtml(active.unitCode)} — ${escapeHtml(active.unitName)}${escapeHtml(stream)}</div>
                    <div><strong>Academic Year:</strong> ${escapeHtml(active.yearName || "-")}</div>
                    <div><strong>Roll Number:</strong> ${escapeHtml(active.rollNumber || "-")}</div>
                    <div><strong>Enrolled On:</strong> ${escapeHtml(active.enrollmentDate || "-")}</div>
                </div>
            `;
        }

        const recent = (d?.results || []).slice(0, 5);
        if (recent.length === 0) {
            overviewResults.innerHTML = `<div class="empty-state">No calculated subject results available yet.</div>`;
        } else {
            overviewResults.innerHTML = `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead>
                            <tr>
                                <th>Subject</th>
                                <th>Period</th>
                                <th>Total Score</th>
                                <th>Grade</th>
                                <th>Outcome</th>
                                <th>Status</th>
                            </tr>
                        </thead>
                        <tbody>
                            ${recent.map((r) => `
                                <tr>
                                    <td><strong>${escapeHtml(r.subjectCode)} — ${escapeHtml(r.subjectName)}</strong></td>
                                    <td>${escapeHtml(r.periodName)}</td>
                                    <td><strong>${Number(r.totalScore || 0).toFixed(1)}%</strong></td>
                                    <td><span class="badge badge-info">${escapeHtml(r.gradeLabel || "-")}</span></td>
                                    <td><span class="badge ${r.passStatus === "PASSED" ? "badge-success" : "badge-danger"}">${r.passStatus === "PASSED" ? "Passed" : "Needs Improvement"}</span></td>
                                    <td>${resultStatusBadge(r.status)}</td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
        }
    }

    function populateResultsSelectors() {
        const d = state.overview;
        const enrollments = d?.enrollments || [];
        const periods = d?.academicPeriods || [];

        const prevEnroll = resEnrollmentSelect.value;
        resEnrollmentSelect.innerHTML = `<option value="">Latest / All Enrollments</option>` +
            enrollments.map((e) => `<option value="${escapeHtml(e.id)}">${escapeHtml(e.yearName)} — ${escapeHtml(e.unitCode)} ${escapeHtml(e.unitName)} (${escapeHtml(e.enrollmentStatus)})</option>`).join("");
        if (prevEnroll && enrollments.some((e) => e.id === prevEnroll)) {
            resEnrollmentSelect.value = prevEnroll;
        }

        const prevPeriod = resPeriodSelect.value;
        resPeriodSelect.innerHTML = `<option value="">All Academic Periods</option>` +
            periods.map((p) => `<option value="${escapeHtml(p.id)}">${escapeHtml(p.periodName)} (${escapeHtml(p.status)})</option>`).join("");
        if (prevPeriod && periods.some((p) => p.id === prevPeriod)) {
            resPeriodSelect.value = prevPeriod;
        }

        renderResultsTable();
    }

    function renderResultsTable() {
        const all = state.overview?.results || [];
        const eid = resEnrollmentSelect.value;
        const pid = resPeriodSelect.value;
        const filtered = all.filter((r) => (!eid || r.enrollmentId === eid) && (!pid || r.academicPeriodId === pid));

        resultsBadge.textContent = `${filtered.length} subject${filtered.length === 1 ? "" : "s"}`;
        const hasEnrollment = (state.overview?.enrollments || []).length > 0;
        downloadReportBtn.disabled = !hasEnrollment || state.isBusy;
        openReportBtn.disabled = !hasEnrollment || state.isBusy;
        quickPdfBtn.disabled = !hasEnrollment || state.isBusy;

        if (filtered.length === 0) {
            resultsMeta.textContent = "No calculated results found for the selected filter.";
            resultsContainer.innerHTML = `<div class="empty-state">No calculated subject results available for this selection yet.</div>`;
            return;
        }

        const avg = filtered.reduce((sum, r) => sum + Number(r.totalScore || 0), 0) / filtered.length;
        resultsMeta.textContent = `Showing ${filtered.length} subject result(s) • Average: ${avg.toFixed(1)}%`;

        resultsContainer.innerHTML = `
            <div class="table-wrap">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Subject</th>
                            <th>Period</th>
                            <th>Class</th>
                            <th>Total Score</th>
                            <th>Grade</th>
                            <th>Points</th>
                            <th>Outcome</th>
                            <th>Remarks</th>
                            <th>Status</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((r) => `
                            <tr>
                                <td><strong>${escapeHtml(r.subjectCode)} — ${escapeHtml(r.subjectName)}</strong></td>
                                <td>${escapeHtml(r.periodName)}</td>
                                <td>${escapeHtml(r.className)}</td>
                                <td><strong>${Number(r.totalScore || 0).toFixed(1)}%</strong></td>
                                <td><span class="badge badge-info">${escapeHtml(r.gradeLabel || "-")}</span></td>
                                <td>${r.gradePoints != null ? escapeHtml(String(r.gradePoints)) : "-"}</td>
                                <td><span class="badge ${r.passStatus === "PASSED" ? "badge-success" : "badge-danger"}">${r.passStatus === "PASSED" ? "Passed" : "Needs Improvement"}</span></td>
                                <td>${escapeHtml(r.remarks || "-")}</td>
                                <td>${resultStatusBadge(r.status)}</td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    async function downloadOwnReportCardPdf(openInNewTab, triggerBtn) {
        const eid = resEnrollmentSelect.value;
        const pid = resPeriodSelect.value;
        const params = new URLSearchParams();
        if (eid) params.set("enrollmentId", eid);
        if (pid) params.set("academicPeriodId", pid);
        const query = params.toString() ? `?${params.toString()}` : "";

        const origText = triggerBtn ? triggerBtn.textContent : "";
        state.isBusy = true;
        downloadReportBtn.disabled = true;
        openReportBtn.disabled = true;
        quickPdfBtn.disabled = true;
        if (triggerBtn) {
            triggerBtn.textContent = "⏳ Generating PDF...";
        }
        showBanner("info", "Generating your official PDF Report Card...");

        try {
            const blob = await apiRequest(`/portal/student/me/report-card/pdf${query}`, {
                headers: { Accept: "application/pdf, application/json" }
            });
            if (!(blob instanceof Blob) || blob.size === 0) {
                throw new Error("Server returned an empty PDF document.");
            }
            const url = URL.createObjectURL(blob);
            const admissionNo = state.overview?.student?.admissionNumber || "student";
            if (openInNewTab) {
                window.open(url, "_blank", "noopener");
            } else {
                const a = document.createElement("a");
                a.href = url;
                a.download = `report-card-${admissionNo}.pdf`;
                document.body.appendChild(a);
                a.click();
                a.remove();
            }
            setTimeout(() => URL.revokeObjectURL(url), 60000);
            showBanner("success", "Official PDF Report Card ready!");
            showToast("Report Card PDF downloaded!", "success");
        } catch (err) {
            showBanner("error", `Failed to download PDF report card: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            state.isBusy = false;
            const hasEnrollment = (state.overview?.enrollments || []).length > 0;
            downloadReportBtn.disabled = !hasEnrollment;
            openReportBtn.disabled = !hasEnrollment;
            quickPdfBtn.disabled = !hasEnrollment;
            if (triggerBtn) {
                triggerBtn.textContent = origText;
            }
        }
    }

    function renderAttendanceTab() {
        const att = state.overview?.attendance;
        if (!att) {
            attStats.innerHTML = "";
            attContainer.innerHTML = `<div class="empty-state">Attendance history unavailable.</div>`;
            return;
        }

        attStats.innerHTML = `
            <div class="portal-stat-pill"><span>Total Sessions</span><strong>${att.totalSessions}</strong></div>
            <div class="portal-stat-pill"><span>Present</span><strong style="color:#1b5e20;">${att.presentCount}</strong></div>
            <div class="portal-stat-pill"><span>Absent</span><strong style="color:#b71c1c;">${att.absentCount}</strong></div>
            <div class="portal-stat-pill"><span>Late</span><strong style="color:#e65100;">${att.lateCount}</strong></div>
            <div class="portal-stat-pill"><span>Excused</span><strong style="color:#0d47a1;">${att.excusedCount}</strong></div>
            <div class="portal-stat-pill"><span>Attendance Rate</span><strong>${Number(att.attendancePercentage || 0).toFixed(1)}%</strong></div>
        `;

        const filterVal = attFilter.value;
        const recs = (att.records || []).filter((r) => !filterVal || r.status === filterVal);

        if (recs.length === 0) {
            attContainer.innerHTML = `<div class="empty-state">No attendance records found${filterVal ? ` with status ${escapeHtml(filterVal)}` : ""}.</div>`;
            return;
        }

        attContainer.innerHTML = `
            <div class="table-wrap">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Date</th>
                            <th>Class</th>
                            <th>Subject / Session</th>
                            <th>Status</th>
                            <th>Remarks</th>
                            <th>Recorded At</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${recs.map((r) => `
                            <tr>
                                <td><strong>${escapeHtml(r.sessionDate || "-")}</strong></td>
                                <td>${escapeHtml(r.className || "-")}</td>
                                <td>${escapeHtml(r.subjectName || r.sessionType)}</td>
                                <td>${attendanceBadge(r.status)}</td>
                                <td>${escapeHtml(r.remarks || "-")}</td>
                                <td>${escapeHtml(formatDateTime(r.recordedAt))}</td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function renderFinanceTab() {
        const fin = state.overview?.finance;
        if (!fin) {
            finStats.innerHTML = "";
            invoicesContainer.innerHTML = `<div class="empty-state">Finance records unavailable.</div>`;
            paymentsContainer.innerHTML = `<div class="empty-state">Payment receipts unavailable.</div>`;
            return;
        }

        finStats.innerHTML = `
            <div class="portal-stat-pill"><span>Total Billed</span><strong>${escapeHtml(formatUgx(fin.totalBilled, fin.currencyCode))}</strong></div>
            <div class="portal-stat-pill"><span>Total Paid</span><strong style="color:#1b5e20;">${escapeHtml(formatUgx(fin.totalPaid, fin.currencyCode))}</strong></div>
            <div class="portal-stat-pill"><span>Outstanding Balance</span><strong style="color:#b71c1c;">${escapeHtml(formatUgx(fin.totalBalance, fin.currencyCode))}</strong></div>
        `;

        const invoices = fin.invoices || [];
        const payableInvoices = invoices.filter((inv) =>
            inv.status !== "PAID" && inv.status !== "CANCELLED" && Number(inv.balance || 0) > 0
        );
        if (payInvSelect) {
            const prevInvId = payInvSelect.value;
            payInvSelect.innerHTML = payableInvoices.length === 0
                ? `<option value="">All invoices are fully paid!</option>`
                : `<option value="">-- Select invoice to pay --</option>` + payableInvoices.map((inv) =>
                    `<option value="${escapeHtml(inv.id)}">${escapeHtml(inv.invoiceNumber)} — ${escapeHtml(inv.feeCategory)} (Bal: ${escapeHtml(formatUgx(inv.balance, inv.currencyCode))})</option>`
                ).join("");
            if (prevInvId && payableInvoices.some((i) => i.id === prevInvId)) {
                payInvSelect.value = prevInvId;
            } else if (payableInvoices.length > 0) {
                payInvSelect.value = payableInvoices[0].id;
            }
            const activeInv = payableInvoices.find((i) => i.id === payInvSelect.value);
            if (activeInv) {
                payAmountInput.max = String(Math.round(Number(activeInv.balance || 0)));
                if (!payAmountInput.value || Number(payAmountInput.value) > Number(activeInv.balance || 0)) {
                    payAmountInput.value = String(Math.round(Number(activeInv.balance || 0)));
                }
                payBalanceHint.textContent = `Remaining balance: ${formatUgx(activeInv.balance, activeInv.currencyCode)} (full or partial payment accepted).`;
                paySubmitBtn.disabled = false;
            } else {
                payAmountInput.value = "";
                payBalanceHint.textContent = "You have no unpaid invoices at this time.";
                paySubmitBtn.disabled = true;
            }
        }

        invBadge.textContent = `${invoices.length} invoice${invoices.length === 1 ? "" : "s"}`;
        if (invoices.length === 0) {
            invoicesContainer.innerHTML = `<div class="empty-state">No fee invoices have been issued to your account yet.</div>`;
        } else {
            invoicesContainer.innerHTML = `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead>
                            <tr>
                                <th>Invoice No</th>
                                <th>Fee Category</th>
                                <th>Total</th>
                                <th>Paid</th>
                                <th>Balance</th>
                                <th>Due Date</th>
                                <th>Status</th>
                            </tr>
                        </thead>
                        <tbody>
                            ${invoices.map((inv) => `
                                <tr>
                                    <td><strong>${escapeHtml(inv.invoiceNumber)}</strong></td>
                                    <td>${escapeHtml(inv.feeCategory)}</td>
                                    <td>${escapeHtml(formatUgx(inv.totalAmount, inv.currencyCode))}</td>
                                    <td>${escapeHtml(formatUgx(inv.amountPaid, inv.currencyCode))}</td>
                                    <td><strong>${escapeHtml(formatUgx(inv.balance, inv.currencyCode))}</strong></td>
                                    <td>${escapeHtml(inv.dueDate || "-")}</td>
                                    <td>${invoiceBadge(inv)}</td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
        }

        const payments = fin.payments || [];
        payBadge.textContent = `${payments.length} receipt${payments.length === 1 ? "" : "s"}`;
        if (payments.length === 0) {
            paymentsContainer.innerHTML = `<div class="empty-state">No fee payments recorded yet.</div>`;
        } else {
            paymentsContainer.innerHTML = `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead>
                            <tr>
                                <th>Receipt No</th>
                                <th>Invoice</th>
                                <th>Fee Category</th>
                                <th>Amount Paid</th>
                                <th>Method</th>
                                <th>Payment Date</th>
                                <th>Receipt PDF</th>
                            </tr>
                        </thead>
                        <tbody>
                            ${payments.map((p) => `
                                <tr>
                                    <td><strong>${escapeHtml(p.receiptNumber)}</strong></td>
                                    <td>${escapeHtml(p.invoiceNumber || "-")}</td>
                                    <td>${escapeHtml(p.feeCategory || "-")}</td>
                                    <td><strong>${escapeHtml(formatUgx(p.amountPaid, p.currencyCode))}</strong></td>
                                    <td><span class="badge badge-info">${escapeHtml(PAYMENT_METHOD_LABELS[p.paymentMethod] || p.paymentMethod)}</span></td>
                                    <td>${escapeHtml(p.paymentDate || "-")}</td>
                                    <td>
                                        <div class="portal-row-actions">
                                            <button type="button" class="btn btn-primary btn-sm" data-sp-receipt-dl="${escapeHtml(p.id)}" data-sp-receipt-no="${escapeHtml(p.receiptNumber)}">📄 PDF</button>
                                            <button type="button" class="btn btn-ghost btn-sm" data-sp-receipt-open="${escapeHtml(p.id)}" data-sp-receipt-no="${escapeHtml(p.receiptNumber)}">👁️ Open</button>
                                        </div>
                                    </td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;

            paymentsContainer.querySelectorAll("[data-sp-receipt-dl]").forEach((btn) => {
                btn.addEventListener("click", () => downloadOwnReceiptPdf(btn.dataset.spReceiptDl, btn.dataset.spReceiptNo, false, btn));
            });
            paymentsContainer.querySelectorAll("[data-sp-receipt-open]").forEach((btn) => {
                btn.addEventListener("click", () => downloadOwnReceiptPdf(btn.dataset.spReceiptOpen, btn.dataset.spReceiptNo, true, btn));
            });
        }
    }

    if (payInvSelect) {
        payInvSelect.addEventListener("change", () => {
            state.payIdempotencyKey = createStudentIdempotencyKey();
            const invoices = state.overview?.finance?.invoices || [];
            const activeInv = invoices.find((i) => i.id === payInvSelect.value);
            if (activeInv) {
                const bal = Math.round(Number(activeInv.balance || 0));
                payAmountInput.value = String(bal);
                payAmountInput.max = String(bal);
                payBalanceHint.textContent = `Remaining balance: ${formatUgx(activeInv.balance, activeInv.currencyCode)} (full or partial payment accepted).`;
            } else {
                payAmountInput.value = "";
                payBalanceHint.textContent = "";
            }
        });
    }

    if (payAmountInput) {
        payAmountInput.addEventListener("input", () => {
            state.payIdempotencyKey = createStudentIdempotencyKey();
        });
    }

    if (payForm) {
        payForm.addEventListener("submit", async (e) => {
            e.preventDefault();
            payFormMsg.innerHTML = "";
            const invoiceId = payInvSelect.value;
            const amount = Number(payAmountInput.value || 0);
            if (!invoiceId) {
                payFormMsg.innerHTML = `<div class="sa-alert warning">Please select an unpaid invoice.</div>`;
                return;
            }
            if (!Number.isFinite(amount) || amount < 1) {
                payFormMsg.innerHTML = `<div class="sa-alert warning">Enter a valid UGX amount (at least 1 UGX).</div>`;
                return;
            }
            paySubmitBtn.disabled = true;
            paySubmitBtn.textContent = "⏳ Recording Payment...";
            try {
                const res = await apiRequest("/portal/student/me/payments", {
                    method: "POST",
                    body: JSON.stringify({
                        invoiceId,
                        amount,
                        paymentMethod: payMethodSelect.value,
                        payerPhone: payPhoneInput.value.trim() || null,
                        idempotencyKey: state.payIdempotencyKey,
                        notes: payNotesInput.value.trim() || null
                    })
                });
                const p = res.data;
                state.payIdempotencyKey = createStudentIdempotencyKey();
                payNotesInput.value = "";
                payFormMsg.innerHTML = `
                    <div class="sa-alert success" style="margin-bottom:10px;">
                        Payment recorded! Receipt <strong>${escapeHtml(p?.receiptNumber || "")}</strong> (${escapeHtml(formatUgx(p?.amountPaid, p?.currencyCode))}).
                        ${p?.paymentId ? `<button type="button" class="btn btn-primary btn-sm" id="sp-pay-instant-dl" style="margin-left:8px;">📄 Download Receipt PDF</button>` : ""}
                    </div>
                `;
                const dlNow = payFormMsg.querySelector("#sp-pay-instant-dl");
                if (dlNow) {
                    dlNow.addEventListener("click", () => downloadOwnReceiptPdf(p.paymentId, p.receiptNumber, false, dlNow));
                }
                showToast(`Fee payment recorded (${p?.receiptNumber || ""})`, "success");
                await loadOverview();
            } catch (err) {
                payFormMsg.innerHTML = `<div class="sa-alert error" style="margin-bottom:10px;">${escapeHtml(err.message)}</div>`;
                showToast(err.message, "error");
            } finally {
                paySubmitBtn.disabled = false;
                paySubmitBtn.textContent = "💳 Pay Fees Now";
            }
        });
    }

    if (payGatewayBtn) {
        payGatewayBtn.addEventListener("click", async () => {
            payFormMsg.innerHTML = "";
            const invoiceId = payInvSelect.value;
            const amount = Number(payAmountInput.value || 0);
            if (!invoiceId || !Number.isFinite(amount) || amount < 1) {
                payFormMsg.innerHTML = `<div class="sa-alert warning">Select an unpaid invoice and enter a valid UGX amount.</div>`;
                return;
            }
            payGatewayBtn.disabled = true;
            try {
                await startGatewayCheckout({
                    paymentScope: "STUDENT_FEE",
                    invoiceId,
                    amount,
                    paymentMethod: payMethodSelect.value,
                    payerPhone: payPhoneInput.value.trim() || null,
                    notes: payNotesInput.value.trim() || null,
                    onSettled: async () => {
                        await loadOverview();
                    }
                });
            } catch (err) {
                payFormMsg.innerHTML = `<div class="sa-alert error">${escapeHtml(err.message)}</div>`;
                showToast(err.message, "error");
            } finally {
                payGatewayBtn.disabled = false;
            }
        });
    }

    async function downloadOwnReceiptPdf(paymentId, receiptNumber, openInNewTab, triggerBtn) {
        const origText = triggerBtn ? triggerBtn.textContent : "";
        if (triggerBtn) {
            triggerBtn.disabled = true;
            triggerBtn.textContent = "⏳...";
        }
        showBanner("info", `Generating PDF receipt ${receiptNumber || ""}...`);

        try {
            const blob = await apiRequest(`/portal/student/me/finance/payments/${encodeURIComponent(paymentId)}/receipt/pdf`, {
                headers: { Accept: "application/pdf, application/json" }
            });
            if (!(blob instanceof Blob) || blob.size === 0) {
                throw new Error("Server returned an empty PDF receipt.");
            }
            const url = URL.createObjectURL(blob);
            if (openInNewTab) {
                window.open(url, "_blank", "noopener");
            } else {
                const a = document.createElement("a");
                a.href = url;
                a.download = `fee-receipt-${receiptNumber || paymentId}.pdf`;
                document.body.appendChild(a);
                a.click();
                a.remove();
            }
            setTimeout(() => URL.revokeObjectURL(url), 60000);
            showBanner("success", `Fee receipt ${receiptNumber || ""} downloaded.`);
            showToast("Fee receipt PDF ready!", "success");
        } catch (err) {
            showBanner("error", `Could not download receipt PDF: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            if (triggerBtn) {
                triggerBtn.textContent = origText;
                triggerBtn.disabled = false;
            }
        }
    }

    function renderLibraryTab() {
        const lib = state.overview?.library;
        if (!lib) {
            libStats.innerHTML = "";
            loansContainer.innerHTML = `<div class="empty-state">Library records unavailable.</div>`;
            catalogContainer.innerHTML = `<div class="empty-state">Catalog unavailable.</div>`;
            return;
        }

        libStats.innerHTML = `
            <div class="portal-stat-pill"><span>Active Loans</span><strong>${lib.activeLoansCount}</strong></div>
            <div class="portal-stat-pill"><span>Overdue Loans</span><strong style="color:${lib.overdueLoansCount > 0 ? "#b71c1c" : "#1b5e20"};">${lib.overdueLoansCount}</strong></div>
            <div class="portal-stat-pill"><span>Total Fines</span><strong>${escapeHtml(formatUgx(lib.totalFinesUgx, "UGX"))}</strong></div>
        `;

        const borrowings = lib.borrowings || [];
        loansBadge.textContent = `${borrowings.length} record${borrowings.length === 1 ? "" : "s"}`;

        if (borrowings.length === 0) {
            loansContainer.innerHTML = `<div class="empty-state">You have no library borrowing records yet.</div>`;
        } else {
            loansContainer.innerHTML = `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead>
                            <tr>
                                <th>Book / Resource</th>
                                <th>Author</th>
                                <th>Issued</th>
                                <th>Due Date</th>
                                <th>Returned</th>
                                <th>Status</th>
                                <th>Fine (UGX)</th>
                            </tr>
                        </thead>
                        <tbody>
                            ${borrowings.map((b) => `
                                <tr>
                                    <td><strong>${escapeHtml(b.resourceTitle)}</strong></td>
                                    <td>${escapeHtml(b.author || "-")}</td>
                                    <td>${escapeHtml(b.issueDate || "-")}</td>
                                    <td>${escapeHtml(b.dueDate || "-")}</td>
                                    <td>${escapeHtml(b.returnDate || "-")}</td>
                                    <td>${loanStatusBadge(b)}</td>
                                    <td>${Number(b.fineAmount || 0) > 0 ? `<strong>${escapeHtml(formatUgx(b.fineAmount, "UGX"))}</strong>` : "UGX 0"}</td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
        }

        renderLibraryCatalog();
    }

    function renderLibraryCatalog() {
        const all = state.overview?.library?.catalog || [];
        const q = (libSearch.value || "").trim().toLowerCase();
        const filtered = q
            ? all.filter((r) =>
                (r.title || "").toLowerCase().includes(q)
                || (r.author || "").toLowerCase().includes(q)
                || (r.isbn || "").toLowerCase().includes(q)
                || (r.resourceType || "").toLowerCase().includes(q))
            : all;

        if (filtered.length === 0) {
            catalogContainer.innerHTML = `<div class="empty-state">No library resources match your search.</div>`;
            return;
        }

        catalogContainer.innerHTML = `
            <div class="table-wrap">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Title</th>
                            <th>Author</th>
                            <th>Type</th>
                            <th>Shelf / ISBN</th>
                            <th>Availability</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((r) => `
                            <tr>
                                <td><strong>${escapeHtml(r.title)}</strong></td>
                                <td>${escapeHtml(r.author || "-")}</td>
                                <td><span class="badge badge-info">${escapeHtml(r.resourceType)}</span></td>
                                <td>${escapeHtml([r.shelfLocation, r.isbn].filter(Boolean).join(" • ") || "-")}</td>
                                <td>
                                    <span class="badge ${r.availableCopies > 0 ? "badge-success" : "badge-warning"}">
                                        ${r.availableCopies} / ${r.totalCopies} available
                                    </span>
                                </td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function renderProfileTab() {
        const st = state.overview?.student;
        const enrollments = state.overview?.enrollments || [];
        const user = authStore.getUser();
        const school = user?.institution || { name: "Your School" };

        if (!st) {
            profileContainer.innerHTML = `<div class="glass-card"><div class="card-body"><div class="empty-state">No linked student profile found.</div></div></div>`;
            return;
        }

        profileContainer.innerHTML = `
            <div id="sp-self-avatar-host" style="grid-column:1 / -1;"></div>
            <div class="glass-card">
                <div class="card-header"><h3>👤 Personal &amp; Academic Details</h3></div>
                <div class="card-body">
                    <div class="stu-profile-header-strip" style="margin-bottom:16px;">
                        <div id="sp-profile-avatar-slot">
                            ${state.photoBlobUrl
                                ? `<img src="${state.photoBlobUrl}" alt="${escapeHtml(st.firstName)}" class="stu-avatar stu-avatar-lg">`
                                : `<span class="stu-avatar stu-avatar-fallback stu-avatar-lg">${escapeHtml(getInitials(st.firstName, st.lastName, "ST"))}</span>`}
                        </div>
                        <div>
                            <div style="font-size:1.05rem;font-weight:800;color:var(--royal-blue-900);">${escapeHtml([st.firstName, st.middleName, st.lastName].filter(Boolean).join(" "))}</div>
                            <div style="font-size:0.84rem;color:var(--text-muted);">${escapeHtml(st.admissionNumber)} &bull; ${escapeHtml(school.name)}</div>
                        </div>
                    </div>
                    <div class="portal-detail-grid">
                        <div><strong>Full Name:</strong> ${escapeHtml([st.firstName, st.middleName, st.lastName].filter(Boolean).join(" "))}</div>
                        <div><strong>Admission No:</strong> ${escapeHtml(st.admissionNumber)}</div>
                        <div><strong>Status:</strong> <span class="badge badge-success">${escapeHtml(st.status || "ACTIVE")}</span></div>
                        <div><strong>Admission Date:</strong> ${escapeHtml(st.admissionDate || "-")}</div>
                        <div><strong>Gender:</strong> ${escapeHtml(st.gender || "-")}</div>
                        <div><strong>Date of Birth:</strong> ${escapeHtml(st.dateOfBirth || "-")}</div>
                        <div><strong>Email:</strong> ${escapeHtml(st.email || user?.email || "-")}</div>
                        <div><strong>Phone:</strong> ${escapeHtml(st.phoneNumber || "-")}</div>
                        <div><strong>Guardian:</strong> ${escapeHtml(st.guardianName || "-")}</div>
                        <div><strong>Guardian Phone:</strong> ${escapeHtml(st.guardianPhone || "-")}</div>
                    </div>
                </div>
            </div>
            <div class="glass-card">
                <div class="card-header"><h3>🔐 Privacy &amp; Enrollment History</h3></div>
                <div class="card-body">
                    <div class="portal-info-note">
                        <strong>Institution:</strong> ${escapeHtml(school.name)} &bull;
                        All results, report cards, attendance, invoices, receipts, and library loans shown here are strictly scoped to your authenticated student account via PostgreSQL Row-Level Security.
                    </div>
                    ${enrollments.length === 0
                        ? `<div class="empty-state">No enrollment history recorded.</div>`
                        : `<div class="table-wrap"><table class="data-table"><thead><tr><th>Year</th><th>Class</th><th>Roll No</th><th>Status</th></tr></thead><tbody>
                            ${enrollments.map((e) => `
                                <tr>
                                    <td>${escapeHtml(e.yearName)}</td>
                                    <td>${escapeHtml(e.unitCode)} — ${escapeHtml(e.unitName)}</td>
                                    <td>${escapeHtml(e.rollNumber || "-")}</td>
                                    <td><span class="badge ${e.enrollmentStatus === "ACTIVE" ? "badge-success" : "badge-info"}">${escapeHtml(e.enrollmentStatus)}</span></td>
                                </tr>
                            `).join("")}
                          </tbody></table></div>`}
                </div>
            </div>
            ${renderChangePasswordCard()}
        `;
        mountSelfAvatarCard(profileContainer.querySelector("#sp-self-avatar-host"), {
            displayName: [st.firstName, st.lastName].filter(Boolean).join(" "),
            initials: getInitials(st.firstName, st.lastName, "ST"),
            onPhotoChanged: async (newKey) => {
                if (state.overview?.student) {
                    state.overview.student.profileImageKey = newKey;
                }
                await loadStudentPhoto();
            }
        });
        bindChangePasswordForm(profileContainer);
    }

    async function loadOverview() {
        state.isBusy = true;
        refreshBtn.disabled = true;
        downloadReportBtn.disabled = true;
        openReportBtn.disabled = true;
        quickPdfBtn.disabled = true;
        try {
            const res = await apiRequest("/portal/student/me");
            state.overview = res?.data || null;
            state.isBusy = false;
            renderHeaderAndKpis();
            renderOverviewTab();
            populateResultsSelectors();
            renderAttendanceTab();
            renderFinanceTab();
            renderLibraryTab();
            renderProfileTab();
            hydrateOwnStudentPhoto();
        } catch (err) {
            state.isBusy = false;
            showBanner("error", err.message || "Unable to load Student Portal data.");
            overviewEnrollment.innerHTML = `<div class="empty-state">${escapeHtml(err.message || "Unable to load student profile.")}</div>`;
            overviewResults.innerHTML = `<div class="empty-state">Results unavailable.</div>`;
            resultsContainer.innerHTML = `<div class="empty-state">Results unavailable.</div>`;
            attContainer.innerHTML = `<div class="empty-state">Attendance unavailable.</div>`;
            invoicesContainer.innerHTML = `<div class="empty-state">Invoices unavailable.</div>`;
            paymentsContainer.innerHTML = `<div class="empty-state">Receipts unavailable.</div>`;
            loansContainer.innerHTML = `<div class="empty-state">Library loans unavailable.</div>`;
            catalogContainer.innerHTML = `<div class="empty-state">Library catalog unavailable.</div>`;
        } finally {
            state.isBusy = false;
            refreshBtn.disabled = false;
        }
    }

    // Bind events once
    tabs.forEach((btn) => btn.addEventListener("click", () => switchTab(btn.dataset.spTab)));
    root.querySelectorAll("[data-sp-jump]").forEach((btn) => {
        btn.addEventListener("click", () => switchTab(btn.dataset.spJump));
    });
    refreshBtn.addEventListener("click", () => { showBanner("", ""); loadOverview(); });
    resEnrollmentSelect.addEventListener("change", () => renderResultsTable());
    resPeriodSelect.addEventListener("change", () => renderResultsTable());
    downloadReportBtn.addEventListener("click", () => downloadOwnReportCardPdf(false, downloadReportBtn));
    openReportBtn.addEventListener("click", () => downloadOwnReportCardPdf(true, openReportBtn));
    quickPdfBtn.addEventListener("click", () => downloadOwnReportCardPdf(false, quickPdfBtn));
    attFilter.addEventListener("change", () => renderAttendanceTab());
    libSearch.addEventListener("input", () => renderLibraryCatalog());

    loadOverview();
}
