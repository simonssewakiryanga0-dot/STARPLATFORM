import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";
import { fetchAuthorizedBlobUrl, getInitials } from "../core/mediaHelper.js";

const PAYMENT_METHOD_LABELS = {
    CASH: "Cash",
    MOBILE_MONEY: "Mobile Money",
    BANK_TRANSFER: "Bank Transfer",
    ONLINE: "Online"
};

function generateIdempotencyKey() {
    if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
        return `pay-${crypto.randomUUID()}`;
    }
    return `pay-${Date.now()}-${Math.random().toString(16).slice(2, 14)}`;
}

function isPayableInvoice(inv) {
    return inv && inv.status !== "PAID" && inv.status !== "CANCELLED" && Number(inv.balance || 0) > 0;
}

function formatUgx(amount, currency = "UGX") {
    const n = Number(amount || 0);
    return `${currency || "UGX"} ${n.toLocaleString("en-US", { maximumFractionDigits: 2 })}`;
}

function invoiceStatusBadge(inv) {
    const overdueTag = inv.overdue ? ` <span class="badge badge-danger">Overdue</span>` : "";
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

/**
 * Live Parent Portal Module (Phase 4).
 * Strictly scoped to the authenticated PARENT account's linked children:
 *  - GET /api/v1/portal/parent/me
 *  - GET /api/v1/institutions/{schoolId}/media/logo
 *  - GET /api/v1/portal/parent/me/students/{studentId}/photo
 *  - GET /api/v1/portal/parent/me/finance/payments/{paymentId}/receipt/pdf
 */
export async function renderParentPortal(initialTab = "overview") {
    const user = authStore.getUser();
    const school = user?.institution || { name: "Registered School" };
    const safeTab = ["overview", "invoices", "payments"].includes(initialTab) ? initialTab : "overview";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Parent Portal — ${escapeHtml(school.name)}</h2>
                        <p>View your children's fee balances, invoices, and official UGX payment receipts.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="portal-alert warning" role="alert">
                            Sign in with a live Parent account connected to the Spring Boot backend to view your linked children, fee balances, invoices, and receipts.
                        </div>
                    </div>
                </div>
            `
        };
    }

    return {
        html: `
            <section class="hero-banner parent-branded-header" id="pr-hero-banner">
                <div class="stu-hero-identity">
                    <div id="pr-school-logo-slot" class="parent-school-logo-wrap">
                        <span class="school-crest-badge">${escapeHtml((school.code || "SC").slice(0, 3))}</span>
                    </div>
                    <div>
                        <h2 id="pr-school-title">${escapeHtml(school.name)} — Parent Portal</h2>
                        <p id="pr-school-sub">Welcome, ${escapeHtml(user?.firstName || "Parent")} &bull; Strictly isolated to your linked children.</p>
                    </div>
                </div>
                <button type="button" class="btn btn-ghost" id="pr-refresh-btn">🔄 Refresh</button>
            </section>

            <div id="pr-banner-area"></div>

            <!-- Child Selector Bar (shown when parent has 1+ linked children) -->
            <div id="pr-child-switcher-bar" class="parent-child-switcher" style="display:none;"></div>

            <!-- Selected Student Card -->
            <div id="pr-student-card-host" style="margin-bottom:18px;">
                <div class="glass-card"><div class="card-body"><div class="empty-state">Loading linked student profile...</div></div></div>
            </div>

            <!-- Fee Balance Summary KPIs -->
            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">🧾</div><div><div class="kpi-value" id="pr-kpi-billed">UGX 0</div><div class="kpi-label">Total Billed</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="pr-kpi-paid">UGX 0</div><div class="kpi-label">Total Paid</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">💰</div><div><div class="kpi-value" id="pr-kpi-balance">UGX 0</div><div class="kpi-label">Fee Balance Due</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">📄</div><div><div class="kpi-value" id="pr-kpi-invoices">0</div><div class="kpi-label" id="pr-kpi-overdue-sub">Invoices</div></div></div>
            </section>

            <div class="portal-tabs" role="tablist" aria-label="Parent Portal Sections">
                <button type="button" class="portal-tab ${safeTab === "overview" ? "active" : ""}" data-pr-tab="overview" role="tab">🏠 Overview</button>
                <button type="button" class="portal-tab ${safeTab === "invoices" ? "active" : ""}" data-pr-tab="invoices" role="tab">🧾 Invoices</button>
                <button type="button" class="portal-tab ${safeTab === "payments" ? "active" : ""}" data-pr-tab="payments" role="tab">💳 Payment History &amp; Receipts</button>
            </div>

            <div class="portal-panel" data-pr-panel="overview" ${safeTab === "overview" ? "" : "hidden"}>
                <div class="glass-card" style="margin-bottom:18px;">
                    <div class="card-header">
                        <h3>🧾 Outstanding &amp; Recent Invoices</h3>
                        <button type="button" class="btn btn-ghost btn-sm" data-pr-jump="invoices">View All Invoices →</button>
                    </div>
                    <div class="card-body" id="pr-overview-invoices"><div class="empty-state">Loading invoices...</div></div>
                </div>
                <div class="glass-card">
                    <div class="card-header">
                        <h3>💳 Recent Fee Payments</h3>
                        <button type="button" class="btn btn-ghost btn-sm" data-pr-jump="payments">View All Receipts →</button>
                    </div>
                    <div class="card-body" id="pr-overview-payments"><div class="empty-state">Loading payment history...</div></div>
                </div>
            </div>

            <div class="portal-panel" data-pr-panel="invoices" ${safeTab === "invoices" ? "" : "hidden"}>
                <div class="glass-card" id="pr-pay-card" style="margin-bottom:18px;">
                    <div class="card-header">
                        <h3>💳 Pay School Fees (Full or Partial UGX)</h3>
                        <span class="badge badge-info" id="pr-pay-student-badge">Select an invoice</span>
                    </div>
                    <div class="card-body">
                        <div id="pr-pay-feedback"></div>
                        <form id="pr-pay-form" class="form-grid" autocomplete="off">
                            <div class="form-group">
                                <label for="pr-pay-invoice">Outstanding Invoice *</label>
                                <select id="pr-pay-invoice" class="form-control" required>
                                    <option value="">Loading outstanding invoices...</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label for="pr-pay-amount">Payment Amount (UGX) *</label>
                                <input id="pr-pay-amount" type="number" min="1" step="any" class="form-control" placeholder="Enter full or partial amount" required>
                                <div style="display:flex;gap:8px;margin-top:6px;flex-wrap:wrap;">
                                    <button type="button" class="btn btn-ghost btn-sm" id="pr-pay-fill-full">Pay Full Balance</button>
                                    <button type="button" class="btn btn-ghost btn-sm" id="pr-pay-fill-half">Pay 50% Partial</button>
                                </div>
                            </div>
                            <div class="form-group">
                                <label for="pr-pay-method">Payment Method *</label>
                                <select id="pr-pay-method" class="form-control" required>
                                    <option value="MOBILE_MONEY">Mobile Money (MTN / Airtel)</option>
                                    <option value="BANK_TRANSFER">Bank Transfer</option>
                                    <option value="ONLINE">Online Card / Gateway</option>
                                    <option value="CASH">Cash</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label for="pr-pay-ref">Provider Reference (Optional)</label>
                                <input id="pr-pay-ref" type="text" maxlength="120" class="form-control" placeholder="e.g. MOMO-2026-88412 or Bank Slip Ref">
                            </div>
                            <div class="form-group" style="grid-column:1 / -1;">
                                <label for="pr-pay-notes">Payment Notes (Optional)</label>
                                <input id="pr-pay-notes" type="text" maxlength="500" class="form-control" placeholder="e.g. Term 1 tuition installment">
                            </div>
                            <div class="form-actions" style="grid-column:1 / -1;display:flex;align-items:center;gap:10px;flex-wrap:wrap;">
                                <button type="submit" class="btn btn-primary" id="pr-pay-submit-btn">💳 Submit Fee Payment</button>
                                <span style="font-size:0.8rem;color:var(--text-muted);">Protected against duplicate charges with automatic idempotency key.</span>
                            </div>
                        </form>
                    </div>
                </div>
                <div class="glass-card">
                    <div class="card-header">
                        <h3>🧾 All Fee Invoices</h3>
                        <span class="badge badge-info" id="pr-inv-count-badge">0 invoices</span>
                    </div>
                    <div class="card-body" id="pr-all-invoices"><div class="empty-state">Loading invoices...</div></div>
                </div>
            </div>

            <div class="portal-panel" data-pr-panel="payments" ${safeTab === "payments" ? "" : "hidden"}>
                <div class="glass-card">
                    <div class="card-header">
                        <h3>💳 Payment History &amp; Official PDF Receipts</h3>
                        <span class="badge badge-info" id="pr-pay-count-badge">0 payments</span>
                    </div>
                    <div class="card-body" id="pr-all-payments"><div class="empty-state">Loading payments...</div></div>
                </div>
            </div>
        `,
        bind: (root) => bindParentPortal(root, safeTab)
    };
}

function bindParentPortal(root, initialTab) {
    const state = {
        activeTab: initialTab,
        overview: null,
        selectedStudentId: null,
        selectedPayInvoiceId: null,
        paymentIdempotencyKey: generateIdempotencyKey(),
        submittingPayment: false,
        schoolLogoUrl: null,
        studentPhotoCache: new Map()
    };

    const heroBanner = root.querySelector("#pr-hero-banner");
    const schoolLogoSlot = root.querySelector("#pr-school-logo-slot");
    const schoolTitle = root.querySelector("#pr-school-title");
    const schoolSub = root.querySelector("#pr-school-sub");
    const refreshBtn = root.querySelector("#pr-refresh-btn");
    const bannerArea = root.querySelector("#pr-banner-area");
    const switcherBar = root.querySelector("#pr-child-switcher-bar");
    const studentCardHost = root.querySelector("#pr-student-card-host");

    const kpiBilled = root.querySelector("#pr-kpi-billed");
    const kpiPaid = root.querySelector("#pr-kpi-paid");
    const kpiBalance = root.querySelector("#pr-kpi-balance");
    const kpiInvoices = root.querySelector("#pr-kpi-invoices");
    const kpiOverdueSub = root.querySelector("#pr-kpi-overdue-sub");

    const overviewInvoices = root.querySelector("#pr-overview-invoices");
    const overviewPayments = root.querySelector("#pr-overview-payments");
    const allInvoices = root.querySelector("#pr-all-invoices");
    const allPayments = root.querySelector("#pr-all-payments");
    const invCountBadge = root.querySelector("#pr-inv-count-badge");
    const payCountBadge = root.querySelector("#pr-pay-count-badge");

    const payCard = root.querySelector("#pr-pay-card");
    const payStudentBadge = root.querySelector("#pr-pay-student-badge");
    const payFeedback = root.querySelector("#pr-pay-feedback");
    const payForm = root.querySelector("#pr-pay-form");
    const payInvoiceSelect = root.querySelector("#pr-pay-invoice");
    const payAmountInput = root.querySelector("#pr-pay-amount");
    const payMethodSelect = root.querySelector("#pr-pay-method");
    const payRefInput = root.querySelector("#pr-pay-ref");
    const payNotesInput = root.querySelector("#pr-pay-notes");
    const paySubmitBtn = root.querySelector("#pr-pay-submit-btn");
    const payFillFullBtn = root.querySelector("#pr-pay-fill-full");
    const payFillHalfBtn = root.querySelector("#pr-pay-fill-half");

    const tabs = Array.from(root.querySelectorAll("[data-pr-tab]"));
    const panels = Array.from(root.querySelectorAll("[data-pr-panel]"));

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="portal-alert ${escapeHtml(type)}" role="alert">${escapeHtml(message)}</div>`;
    }

    function showPayFeedback(type, htmlContent) {
        if (!htmlContent) {
            payFeedback.innerHTML = "";
            return;
        }
        payFeedback.innerHTML = `<div class="portal-alert ${escapeHtml(type)}" role="alert" style="margin-bottom:12px;">${htmlContent}</div>`;
    }

    function resetPaymentIntentKey() {
        state.paymentIdempotencyKey = generateIdempotencyKey();
    }

    function syncPaymentForm(child) {
        if (!child) {
            payStudentBadge.textContent = "No linked student";
            payInvoiceSelect.innerHTML = `<option value="">No linked student</option>`;
            payForm.style.display = "none";
            return;
        }
        const st = child.student;
        const fullName = [st.firstName, st.lastName].filter(Boolean).join(" ");
        const payable = (child.invoices || []).filter(isPayableInvoice);
        payStudentBadge.textContent = `${fullName} (${st.admissionNumber})`;

        if (payable.length === 0) {
            payInvoiceSelect.innerHTML = `<option value="">All invoices are settled</option>`;
            payAmountInput.value = "";
            paySubmitBtn.disabled = true;
            payFillFullBtn.disabled = true;
            payFillHalfBtn.disabled = true;
            payForm.style.display = "grid";
            return;
        }

        const currentSelection = payable.find((inv) => inv.id === state.selectedPayInvoiceId) || payable[0];
        state.selectedPayInvoiceId = currentSelection.id;
        payInvoiceSelect.innerHTML = payable.map((inv) => {
            const label = `${inv.invoiceNumber} — ${inv.feeCategory} (Balance: ${formatUgx(inv.balance, inv.currencyCode)})`;
            return `<option value="${escapeHtml(inv.id)}" ${inv.id === currentSelection.id ? "selected" : ""}>${escapeHtml(label)}</option>`;
        }).join("");

        payAmountInput.max = String(currentSelection.balance);
        if (!payAmountInput.value || Number(payAmountInput.value) > Number(currentSelection.balance)) {
            payAmountInput.value = String(currentSelection.balance);
        }
        paySubmitBtn.disabled = state.submittingPayment;
        payFillFullBtn.disabled = false;
        payFillHalfBtn.disabled = false;
        payForm.style.display = "grid";
    }

    function openPayInvoice(invoiceId) {
        const child = getSelectedChild();
        if (!child) return;
        const inv = (child.invoices || []).find((i) => i.id === invoiceId && isPayableInvoice(i));
        if (!inv) return;
        state.selectedPayInvoiceId = inv.id;
        resetPaymentIntentKey();
        showPayFeedback("", "");
        switchTab("invoices");
        syncPaymentForm(child);
        payAmountInput.value = String(inv.balance);
        payCard?.scrollIntoView({ behavior: "smooth", block: "start" });
        payAmountInput.focus();
    }

    function switchTab(tabName) {
        state.activeTab = tabName;
        tabs.forEach((btn) => {
            btn.classList.toggle("active", btn.dataset.prTab === tabName);
        });
        panels.forEach((panel) => {
            panel.hidden = panel.dataset.prPanel !== tabName;
        });
    }

    function getSelectedChild() {
        const list = state.overview?.children || [];
        if (list.length === 0) return null;
        return list.find((c) => c.student?.id === state.selectedStudentId) || list[0];
    }

    async function applySchoolBrandingHeader() {
        const school = state.overview?.school;
        if (!school) return;
        const primary = school.primaryColor || "#0d47a1";
        const accent = school.loginAccentColor || "#041d4d";
        heroBanner.style.background = `linear-gradient(135deg, ${accent}, ${primary})`;
        schoolTitle.textContent = `${school.name} — Parent Portal`;
        schoolSub.textContent = `${state.overview.parentName || "Parent"}${school.motto ? ` • "${school.motto}"` : ""}`;

        if (state.schoolLogoUrl) {
            URL.revokeObjectURL(state.schoolLogoUrl);
            state.schoolLogoUrl = null;
        }
        if (school.logoKey && school.id) {
            state.schoolLogoUrl = await fetchAuthorizedBlobUrl(`/institutions/${encodeURIComponent(school.id)}/media/logo`);
        }
        if (state.schoolLogoUrl) {
            schoolLogoSlot.innerHTML = `<img src="${state.schoolLogoUrl}" alt="${escapeHtml(school.name)} Logo" class="parent-school-logo-img">`;
        } else {
            schoolLogoSlot.innerHTML = `<span class="school-crest-badge">${escapeHtml((school.code || "SC").slice(0, 3))}</span>`;
        }
    }

    async function renderSelectedChild() {
        const child = getSelectedChild();
        const children = state.overview?.children || [];

        if (children.length > 1) {
            switcherBar.style.display = "flex";
            switcherBar.innerHTML = children.map((c) => {
                const active = c.student.id === child?.student?.id;
                const name = `${c.student.firstName} ${c.student.lastName}`.trim();
                return `
                    <button type="button" class="btn ${active ? "btn-primary" : "btn-outline"} btn-sm pr-child-pill" data-child-id="${escapeHtml(c.student.id)}">
                        🎓 ${escapeHtml(name)} (${escapeHtml(c.student.admissionNumber)})
                    </button>
                `;
            }).join("");
            switcherBar.querySelectorAll(".pr-child-pill").forEach((btn) => {
                btn.addEventListener("click", () => {
                    state.selectedStudentId = btn.dataset.childId;
                    state.selectedPayInvoiceId = null;
                    resetPaymentIntentKey();
                    showPayFeedback("", "");
                    renderSelectedChild();
                });
            });
        } else {
            switcherBar.style.display = "none";
        }

        if (!child) {
            studentCardHost.innerHTML = `
                <div class="glass-card">
                    <div class="card-body">
                        <div class="empty-state">No students are currently linked to your parent account. Please contact your School Administrator to link your child.</div>
                    </div>
                </div>
            `;
            kpiBilled.textContent = "UGX 0";
            kpiPaid.textContent = "UGX 0";
            kpiBalance.textContent = "UGX 0";
            kpiInvoices.textContent = "0";
            kpiOverdueSub.textContent = "Invoices";
            overviewInvoices.innerHTML = `<div class="empty-state">No linked students yet.</div>`;
            overviewPayments.innerHTML = `<div class="empty-state">No payment history yet.</div>`;
            allInvoices.innerHTML = `<div class="empty-state">No fee invoices found.</div>`;
            allPayments.innerHTML = `<div class="empty-state">No payments recorded yet.</div>`;
            syncPaymentForm(null);
            return;
        }

        const st = child.student;
        const fullName = [st.firstName, st.middleName, st.lastName].filter(Boolean).join(" ");
        const initials = getInitials(st.firstName, st.lastName, "ST");
        const secondaryColor = state.overview?.school?.secondaryColor || "#d50000";

        let photoUrl = state.studentPhotoCache.get(st.id) || null;
        if (st.profileImageKey && !photoUrl) {
            photoUrl = await fetchAuthorizedBlobUrl(`/portal/parent/me/students/${encodeURIComponent(st.id)}/photo`);
            if (photoUrl) state.studentPhotoCache.set(st.id, photoUrl);
        }

        studentCardHost.innerHTML = `
            <div class="glass-card">
                <div class="card-body parent-student-card">
                    ${photoUrl
                        ? `<img src="${photoUrl}" alt="${escapeHtml(fullName)}" class="stu-avatar stu-avatar-lg">`
                        : `<span class="stu-avatar stu-avatar-fallback stu-avatar-lg">${escapeHtml(initials)}</span>`}
                    <div style="flex:1;">
                        <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
                            <h3 style="margin:0;color:var(--royal-blue-900);">${escapeHtml(fullName)}</h3>
                            <span class="badge badge-info" style="background:${escapeHtml(secondaryColor)};color:#fff;">${escapeHtml(child.relationship || "GUARDIAN")}</span>
                            <span class="badge badge-success">${escapeHtml(st.status || "ACTIVE")}</span>
                        </div>
                        <div style="font-size:0.86rem;color:var(--text-muted);margin-top:4px;">
                            <strong>Admission No.:</strong> ${escapeHtml(st.admissionNumber)}
                            &bull; <strong>Class:</strong> ${escapeHtml(child.activeClassName || "Not enrolled")}
                            ${child.academicYearName ? `&bull; <strong>Year:</strong> ${escapeHtml(child.academicYearName)}` : ""}
                        </div>
                    </div>
                </div>
            </div>
        `;

        const curr = child.currencyCode || "UGX";
        const invoices = child.invoices || [];
        const payments = child.payments || [];
        const overdueCount = invoices.filter((i) => i.overdue).length;

        kpiBilled.textContent = formatUgx(child.totalBilled, curr);
        kpiPaid.textContent = formatUgx(child.totalPaid, curr);
        kpiBalance.textContent = formatUgx(child.totalBalance, curr);
        kpiInvoices.textContent = String(invoices.length);
        kpiOverdueSub.textContent = overdueCount > 0 ? `${overdueCount} Overdue Invoice${overdueCount === 1 ? "" : "s"}` : "Total Invoices";

        invCountBadge.textContent = `${invoices.length} invoice${invoices.length === 1 ? "" : "s"}`;
        payCountBadge.textContent = `${payments.length} payment${payments.length === 1 ? "" : "s"}`;

        const renderInvoicesHtml = (rows) => {
            if (rows.length === 0) {
                return `<div class="empty-state">No fee invoices issued for ${escapeHtml(fullName)} yet.</div>`;
            }
            return `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead>
                            <tr>
                                <th>Invoice No.</th>
                                <th>Category</th>
                                <th>Total</th>
                                <th>Paid</th>
                                <th>Balance</th>
                                <th>Due Date</th>
                                <th>Status</th>
                                <th>Action</th>
                            </tr>
                        </thead>
                        <tbody>
                            ${rows.map((inv) => `
                                <tr>
                                    <td><strong>${escapeHtml(inv.invoiceNumber)}</strong></td>
                                    <td>${escapeHtml(inv.feeCategory)}</td>
                                    <td>${escapeHtml(formatUgx(inv.totalAmount, inv.currencyCode))}</td>
                                    <td>${escapeHtml(formatUgx(inv.amountPaid, inv.currencyCode))}</td>
                                    <td><strong>${escapeHtml(formatUgx(inv.balance, inv.currencyCode))}</strong></td>
                                    <td>${escapeHtml(inv.dueDate || "-")}</td>
                                    <td>${invoiceStatusBadge(inv)}</td>
                                    <td>
                                        ${isPayableInvoice(inv)
                                            ? `<button type="button" class="btn btn-primary btn-sm pr-pay-now-btn" data-invoice-id="${escapeHtml(inv.id)}">💳 Pay Now</button>`
                                            : `<span style="font-size:0.8rem;color:var(--text-muted);">Settled</span>`}
                                    </td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
        };

        const renderPaymentsHtml = (rows) => {
            if (rows.length === 0) {
                return `<div class="empty-state">No fee payments recorded for ${escapeHtml(fullName)} yet.</div>`;
            }
            return `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead>
                            <tr>
                                <th>Receipt No.</th>
                                <th>Invoice</th>
                                <th>Amount Paid</th>
                                <th>Method</th>
                                <th>Date</th>
                                <th>Official Receipt</th>
                            </tr>
                        </thead>
                        <tbody>
                            ${rows.map((p) => `
                                <tr>
                                    <td><strong>${escapeHtml(p.receiptNumber)}</strong></td>
                                    <td>${escapeHtml(p.invoiceNumber)} (${escapeHtml(p.feeCategory)})</td>
                                    <td><strong>${escapeHtml(formatUgx(p.amountPaid, p.currencyCode))}</strong></td>
                                    <td>${escapeHtml(PAYMENT_METHOD_LABELS[p.paymentMethod] || p.paymentMethod)}</td>
                                    <td>${escapeHtml(p.paymentDate || "-")}</td>
                                    <td>
                                        <button type="button" class="btn btn-primary btn-sm pr-receipt-dl-btn" data-payment-id="${escapeHtml(p.id)}" data-receipt-no="${escapeHtml(p.receiptNumber)}">📄 Download PDF</button>
                                    </td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
        };

        overviewInvoices.innerHTML = renderInvoicesHtml(invoices.slice(0, 5));
        allInvoices.innerHTML = renderInvoicesHtml(invoices);
        overviewPayments.innerHTML = renderPaymentsHtml(payments.slice(0, 5));
        allPayments.innerHTML = renderPaymentsHtml(payments);
        syncPaymentForm(child);

        root.querySelectorAll(".pr-pay-now-btn").forEach((btn) => {
            btn.addEventListener("click", () => openPayInvoice(btn.dataset.invoiceId));
        });

        root.querySelectorAll(".pr-receipt-dl-btn").forEach((btn) => {
            btn.addEventListener("click", () => downloadReceiptPdf(btn.dataset.paymentId, btn.dataset.receiptNo, btn));
        });
    }

    async function downloadReceiptPdf(paymentId, receiptNumber, btn) {
        const orig = btn.textContent;
        btn.disabled = true;
        btn.textContent = "⏳ Downloading...";
        try {
            const blob = await apiRequest(`/portal/parent/me/finance/payments/${encodeURIComponent(paymentId)}/receipt/pdf`, {
                headers: { Accept: "application/pdf, application/json" }
            });
            if (!(blob instanceof Blob) || blob.size === 0) {
                throw new Error("Server returned an empty PDF receipt.");
            }
            const url = URL.createObjectURL(blob);
            const a = document.createElement("a");
            a.href = url;
            a.download = `fee-receipt-${receiptNumber || paymentId}.pdf`;
            document.body.appendChild(a);
            a.click();
            a.remove();
            setTimeout(() => URL.revokeObjectURL(url), 60000);
            showBanner("success", `Official receipt ${receiptNumber || ""} downloaded.`);
            showToast("Fee receipt PDF downloaded!", "success");
        } catch (err) {
            showBanner("error", `Failed to download receipt PDF: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            btn.disabled = false;
            btn.textContent = orig;
        }
    }

    async function loadOverview() {
        showBanner("", "");
        refreshBtn.disabled = true;
        refreshBtn.textContent = "⏳ Loading...";
        try {
            const res = await apiRequest("/portal/parent/me");
            state.overview = res.data || null;
            if (!state.selectedStudentId && state.overview?.children?.length > 0) {
                state.selectedStudentId = state.overview.children[0].student.id;
            }
            await applySchoolBrandingHeader();
            await renderSelectedChild();
        } catch (err) {
            showBanner("error", `Unable to load Parent Portal: ${err.message}`);
            studentCardHost.innerHTML = `<div class="glass-card"><div class="card-body"><div class="empty-state">${escapeHtml(err.message)}</div></div></div>`;
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = "🔄 Refresh";
        }
    }

    payInvoiceSelect.addEventListener("change", () => {
        state.selectedPayInvoiceId = payInvoiceSelect.value;
        resetPaymentIntentKey();
        showPayFeedback("", "");
        const child = getSelectedChild();
        const inv = (child?.invoices || []).find((i) => i.id === state.selectedPayInvoiceId);
        if (inv) {
            payAmountInput.max = String(inv.balance);
            payAmountInput.value = String(inv.balance);
        }
    });

    payAmountInput.addEventListener("input", () => {
        resetPaymentIntentKey();
    });

    payFillFullBtn.addEventListener("click", () => {
        const child = getSelectedChild();
        const inv = (child?.invoices || []).find((i) => i.id === payInvoiceSelect.value);
        if (inv) {
            payAmountInput.value = String(inv.balance);
            resetPaymentIntentKey();
        }
    });

    payFillHalfBtn.addEventListener("click", () => {
        const child = getSelectedChild();
        const inv = (child?.invoices || []).find((i) => i.id === payInvoiceSelect.value);
        if (inv && Number(inv.balance) >= 2) {
            payAmountInput.value = String(Math.floor(Number(inv.balance) / 2));
            resetPaymentIntentKey();
        }
    });

    payForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        if (state.submittingPayment) return;
        const child = getSelectedChild();
        if (!child) return;

        const invoiceId = payInvoiceSelect.value;
        const inv = (child.invoices || []).find((i) => i.id === invoiceId);
        if (!inv || !isPayableInvoice(inv)) {
            showPayFeedback("error", "Please select an outstanding invoice to pay.");
            return;
        }

        const amountNum = Number(payAmountInput.value);
        if (!Number.isFinite(amountNum) || amountNum < 1) {
            showPayFeedback("error", "Payment amount must be at least UGX 1.");
            return;
        }
        if (amountNum > Number(inv.balance)) {
            showPayFeedback("error", `Payment amount cannot exceed remaining balance of ${escapeHtml(formatUgx(inv.balance, inv.currencyCode))}.`);
            return;
        }

        state.submittingPayment = true;
        paySubmitBtn.disabled = true;
        paySubmitBtn.textContent = "⏳ Processing Payment...";
        showPayFeedback("", "");

        try {
            const res = await apiRequest("/portal/parent/me/payments", {
                method: "POST",
                body: {
                    studentId: child.student.id,
                    invoiceId: inv.id,
                    amount: amountNum,
                    paymentMethod: payMethodSelect.value,
                    providerReference: payRefInput.value.trim() || null,
                    idempotencyKey: state.paymentIdempotencyKey,
                    notes: payNotesInput.value.trim() || null
                }
            });
            const data = res.data;
            resetPaymentIntentKey();
            payRefInput.value = "";
            payNotesInput.value = "";
            await loadOverview();
            showToast(`Payment ${data.receiptNumber} recorded!`, "success");
            showPayFeedback(
                "success",
                `<div style="display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap;">
                    <div>
                        <strong>Payment Confirmed (${escapeHtml(data.receiptNumber)})</strong> — Paid ${escapeHtml(formatUgx(data.amountPaid, data.currencyCode))} on invoice ${escapeHtml(data.invoiceNumber)}. Remaining balance: <strong>${escapeHtml(formatUgx(data.invoiceBalanceRemaining, data.currencyCode))}</strong> (${escapeHtml(data.invoiceStatus)}).
                    </div>
                    <button type="button" class="btn btn-primary btn-sm" id="pr-pay-success-dl">📄 Download Receipt PDF</button>
                </div>`
            );
            const dlBtn = root.querySelector("#pr-pay-success-dl");
            if (dlBtn) {
                dlBtn.addEventListener("click", () => downloadReceiptPdf(data.paymentId, data.receiptNumber, dlBtn));
            }
        } catch (err) {
            // Keep invoice state and preserve state.paymentIdempotencyKey so safe retries do not double-charge
            showPayFeedback("error", `Payment failed (invoice unchanged): ${escapeHtml(err.message)}`);
            showToast(err.message, "error");
        } finally {
            state.submittingPayment = false;
            const currentChild = getSelectedChild();
            const hasPayable = (currentChild?.invoices || []).some(isPayableInvoice);
            paySubmitBtn.disabled = !hasPayable;
            paySubmitBtn.textContent = "💳 Submit Fee Payment";
        }
    });

    tabs.forEach((btn) => btn.addEventListener("click", () => switchTab(btn.dataset.prTab)));
    root.querySelectorAll("[data-pr-jump]").forEach((btn) => {
        btn.addEventListener("click", () => switchTab(btn.dataset.prJump));
    });
    refreshBtn.addEventListener("click", () => loadOverview());

    loadOverview();
}
