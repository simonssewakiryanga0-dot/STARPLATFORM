import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";

const PAYMENT_METHODS = [
    { value: "CASH", label: "Cash" },
    { value: "MOBILE_MONEY", label: "Mobile Money" },
    { value: "BANK_TRANSFER", label: "Bank Transfer" },
    { value: "ONLINE", label: "Online" }
];

function todayIsoDate() {
    const now = new Date();
    const y = now.getFullYear();
    const m = String(now.getMonth() + 1).padStart(2, "0");
    const d = String(now.getDate()).padStart(2, "0");
    return `${y}-${m}-${d}`;
}

function formatUgx(amount, currency = "UGX") {
    const n = Number(amount || 0);
    return `${currency || "UGX"} ${n.toLocaleString("en-US", { maximumFractionDigits: 2 })}`;
}

function formatMethodLabel(method) {
    const match = PAYMENT_METHODS.find((m) => m.value === method);
    return match ? match.label : (method || "-");
}

function formatUnitLabel(unit) {
    if (!unit) return "All Classes";
    const stream = unit.streamName ? ` (${unit.streamName})` : "";
    return `${unit.unitCode} — ${unit.unitName}${stream}`;
}

function invoiceStatusBadge(invoice) {
    const today = todayIsoDate();
    const isPastDue = (invoice.status === "UNPAID" || invoice.status === "PARTIAL")
        && invoice.dueDate
        && invoice.dueDate < today;

    const pastDueTag = isPastDue ? ` <span class="badge badge-danger">Past Due</span>` : "";

    switch (invoice.status) {
        case "PAID":
            return `<span class="badge badge-success">Paid</span>`;
        case "PARTIAL":
            return `<span class="badge badge-warning">Partially Paid</span>${pastDueTag}`;
        case "CANCELLED":
            return `<span class="badge badge-danger">Cancelled</span>`;
        default:
            return `<span class="badge badge-danger">Unpaid</span>${pastDueTag}`;
    }
}

/**
 * Interactive School Admin UGX Finance Module.
 * Uses ONLY verified existing Spring Boot REST endpoints under /api/v1:
 *  - GET  /api/v1/finance/summary
 *  - GET  /api/v1/finance/fee-structures
 *  - POST /api/v1/finance/fee-structures
 *  - GET  /api/v1/finance/invoices (optional ?studentId={id})
 *  - POST /api/v1/finance/invoices
 *  - GET  /api/v1/finance/payments
 *  - POST /api/v1/finance/payments
 *  - GET  /api/v1/finance/payments/{id}/receipt/pdf
 *  - POST /api/v1/finance/expenses
 *  - GET  /api/v1/students?status=ACTIVE&size=100
 *  - GET  /api/v1/academic-periods
 *  - GET  /api/v1/academic-units
 */
export async function renderFinanceView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>School Finance (UGX) — ${escapeHtml(schoolName)}</h2>
                        <p>Manage fee structures, student invoices, UGX payments, expenses, and official PDF receipts.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="finance-alert warning" role="alert">
                            Sign in with a live School Admin or Accountant account connected to the Spring Boot backend to manage fee structures, invoices, payments, and PDF receipts for your school.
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
                    <h2>School Finance (UGX)</h2>
                    <p>Manage fee structures, student invoices, payments, and PDF fee receipts for ${escapeHtml(schoolName)} (strictly isolated to your institution).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="fin-refresh-btn">🔄 Refresh All</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card green"><div class="kpi-icon">💰</div><div><div class="kpi-value" id="fin-kpi-income">UGX 0</div><div class="kpi-label">Total Income Collected</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">⏳</div><div><div class="kpi-value" id="fin-kpi-pending">UGX 0</div><div class="kpi-label" id="fin-kpi-rate">Pending Fees (0% Paid)</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">📉</div><div><div class="kpi-value" id="fin-kpi-expenses">UGX 0</div><div class="kpi-label">Total Expenses</div></div></div>
                <div class="kpi-card blue"><div class="kpi-icon">🧮</div><div><div class="kpi-value" id="fin-kpi-net">UGX 0</div><div class="kpi-label">Net Balance</div></div></div>
            </section>

            <div id="fin-banner-area"></div>

            <div class="finance-tabs" role="tablist" aria-label="Finance Sections">
                <button type="button" class="finance-tab active" data-fin-tab="invoices" role="tab" aria-selected="true">🧾 Invoices &amp; Payments</button>
                <button type="button" class="finance-tab" data-fin-tab="payments" role="tab" aria-selected="false">📄 Payment History &amp; Receipts</button>
                <button type="button" class="finance-tab" data-fin-tab="structures" role="tab" aria-selected="false">🏷️ Fee Structures</button>
                <button type="button" class="finance-tab" data-fin-tab="expenses" role="tab" aria-selected="false">📉 Record Expense</button>
            </div>

            <!-- TAB 1: Invoices & Record Payment -->
            <div class="finance-panel" data-fin-panel="invoices">
                <div class="grid-2">
                    <div class="glass-card">
                        <div class="card-header"><h3>➕ Create Student Invoice</h3></div>
                        <div class="card-body">
                            <form id="fin-invoice-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="fin-inv-student">Student <span class="req">*</span></label>
                                    <select class="form-control" id="fin-inv-student" name="studentId" required>
                                        <option value="">Loading students...</option>
                                    </select>
                                </div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="fin-inv-period">Academic Period (Optional)</label>
                                        <select class="form-control" id="fin-inv-period" name="academicPeriodId">
                                            <option value="">None / General</option>
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="fin-inv-preset">Fill from Fee Structure</label>
                                        <select class="form-control" id="fin-inv-preset">
                                            <option value="">Manual entry...</option>
                                        </select>
                                    </div>
                                </div>

                                <div class="form-group">
                                    <label class="form-label" for="fin-inv-category">Fee Category <span class="req">*</span></label>
                                    <input class="form-control" id="fin-inv-category" name="feeCategory" maxlength="120" required placeholder="e.g. Tuition Fee - Term 1">
                                </div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="fin-inv-amount">Total Amount (UGX) <span class="req">*</span></label>
                                        <input class="form-control" type="number" id="fin-inv-amount" name="totalAmount" min="1" step="100" required placeholder="500000">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="fin-inv-due">Due Date</label>
                                        <input class="form-control" type="date" id="fin-inv-due" name="dueDate" value="${todayIsoDate()}">
                                    </div>
                                </div>

                                <button type="submit" class="btn btn-primary btn-block" id="fin-inv-submit-btn">🧾 Generate Invoice</button>
                            </form>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>💳 Record Fee Payment</h3></div>
                        <div class="card-body">
                            <form id="fin-payment-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="fin-pay-invoice">Open Invoice <span class="req">*</span></label>
                                    <select class="form-control" id="fin-pay-invoice" name="invoiceId" required>
                                        <option value="">No unpaid/partial invoices available</option>
                                    </select>
                                </div>

                                <div id="fin-pay-balance-note" class="finance-balance-note" style="display:none;"></div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="fin-pay-amount">Amount Paid (UGX) <span class="req">*</span></label>
                                        <input class="form-control" type="number" id="fin-pay-amount" name="amountPaid" min="1" step="100" required placeholder="250000">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="fin-pay-method">Payment Method <span class="req">*</span></label>
                                        <select class="form-control" id="fin-pay-method" name="paymentMethod" required>
                                            ${PAYMENT_METHODS.map((m) => `<option value="${m.value}">${escapeHtml(m.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                </div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="fin-pay-date">Payment Date</label>
                                        <input class="form-control" type="date" id="fin-pay-date" name="paymentDate" value="${todayIsoDate()}">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="fin-pay-notes">Reference / Notes</label>
                                        <input class="form-control" id="fin-pay-notes" name="notes" placeholder="e.g. MTN MoMo TXN #...">
                                    </div>
                                </div>

                                <button type="submit" class="btn btn-success btn-block" id="fin-pay-submit-btn">✅ Record Payment</button>
                            </form>

                            <div id="fin-last-receipt-bar" style="display:none;margin-top:12px;"></div>
                        </div>
                    </div>
                </div>

                <div class="glass-card" style="margin-top:18px;">
                    <div class="card-header">
                        <h3>📋 Invoice History</h3>
                        <span class="badge badge-info" id="fin-inv-count-badge">0 invoices</span>
                    </div>
                    <div class="card-body">
                        <div class="toolbar">
                            <div class="toolbar-filters">
                                <select class="form-control" id="fin-filter-student" style="max-width:260px;">
                                    <option value="">All Students</option>
                                </select>
                                <select class="form-control" id="fin-filter-status" style="max-width:200px;">
                                    <option value="">All Statuses</option>
                                    <option value="UNPAID">Unpaid</option>
                                    <option value="PARTIAL">Partially Paid</option>
                                    <option value="PAID">Paid</option>
                                    <option value="CANCELLED">Cancelled</option>
                                </select>
                            </div>
                        </div>
                        <div id="fin-invoices-table-container">
                            <div class="empty-state">Loading student invoices...</div>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 2: Payment History & PDF Receipts -->
            <div class="finance-panel" data-fin-panel="payments" style="display:none;">
                <div class="glass-card">
                    <div class="card-header">
                        <h3>📄 Payment History &amp; Official PDF Receipts</h3>
                        <span class="badge badge-info" id="fin-pay-count-badge">0 payments</span>
                    </div>
                    <div class="card-body">
                        <div class="toolbar">
                            <div class="toolbar-filters">
                                <input type="search" class="form-control" id="fin-pay-search" placeholder="Search by receipt #, student, or method..." style="max-width:300px;">
                                <select class="form-control" id="fin-pay-filter-method" style="max-width:200px;">
                                    <option value="">All Methods</option>
                                    ${PAYMENT_METHODS.map((m) => `<option value="${m.value}">${escapeHtml(m.label)}</option>`).join("")}
                                </select>
                            </div>
                        </div>
                        <div id="fin-payments-table-container">
                            <div class="empty-state">Loading payment history...</div>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 3: Fee Structures -->
            <div class="finance-panel" data-fin-panel="structures" style="display:none;">
                <div class="grid-2-1">
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>🏷️ Configured Fee Structures</h3>
                            <span class="badge badge-info" id="fin-fs-count-badge">0 structures</span>
                        </div>
                        <div class="card-body" id="fin-fs-table-container">
                            <div class="empty-state">Loading fee structures...</div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>➕ Create Fee Structure</h3></div>
                        <div class="card-body">
                            <form id="fin-fs-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="fin-fs-category">Fee Category <span class="req">*</span></label>
                                    <input class="form-control" id="fin-fs-category" name="feeCategory" maxlength="120" required placeholder="e.g. Tuition Fee, Boarding Fee">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="fin-fs-amount">Amount (UGX) <span class="req">*</span></label>
                                    <input class="form-control" type="number" id="fin-fs-amount" name="amount" min="0" step="100" required placeholder="850000">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="fin-fs-unit">Class / Academic Unit (Optional)</label>
                                    <select class="form-control" id="fin-fs-unit" name="academicUnitId">
                                        <option value="">All Classes</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="fin-fs-period">Academic Period (Optional)</label>
                                    <select class="form-control" id="fin-fs-period" name="academicPeriodId">
                                        <option value="">All Periods</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="fin-fs-desc">Description</label>
                                    <textarea class="form-control" id="fin-fs-desc" name="description" rows="2" placeholder="Optional details..."></textarea>
                                </div>
                                <button type="submit" class="btn btn-primary btn-block" id="fin-fs-submit-btn">💾 Save Fee Structure</button>
                            </form>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 4: Record School Expense -->
            <div class="finance-panel" data-fin-panel="expenses" style="display:none;">
                <div class="glass-card">
                    <div class="card-header"><h3>📉 Record School Expense (UGX)</h3></div>
                    <div class="card-body">
                        <form id="fin-expense-form" class="form-grid" novalidate>
                            <div class="form-group">
                                <label class="form-label" for="fin-exp-cat">Expense Category <span class="req">*</span></label>
                                <input class="form-control" id="fin-exp-cat" name="category" maxlength="120" required placeholder="e.g. Utilities, Lab Supplies, Maintenance">
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="fin-exp-amount">Amount (UGX) <span class="req">*</span></label>
                                <input class="form-control" type="number" id="fin-exp-amount" name="amount" min="1" step="100" required placeholder="150000">
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="fin-exp-date">Expense Date</label>
                                <input class="form-control" type="date" id="fin-exp-date" name="expenseDate" value="${todayIsoDate()}">
                            </div>
                            <div class="form-group full-width">
                                <label class="form-label" for="fin-exp-desc">Description <span class="req">*</span></label>
                                <textarea class="form-control" id="fin-exp-desc" name="description" rows="2" required placeholder="Describe the expense..."></textarea>
                            </div>
                            <div class="form-actions full-width">
                                <button type="submit" class="btn btn-danger" id="fin-exp-submit-btn">📉 Record Expense</button>
                            </div>
                        </form>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => {
            initFinanceController(root);
        }
    };
}

function initFinanceController(root) {
    const bannerArea = root.querySelector("#fin-banner-area");
    const refreshBtn = root.querySelector("#fin-refresh-btn");

    const kpiIncome = root.querySelector("#fin-kpi-income");
    const kpiPending = root.querySelector("#fin-kpi-pending");
    const kpiRate = root.querySelector("#fin-kpi-rate");
    const kpiExpenses = root.querySelector("#fin-kpi-expenses");
    const kpiNet = root.querySelector("#fin-kpi-net");

    const invForm = root.querySelector("#fin-invoice-form");
    const invStudentSelect = root.querySelector("#fin-inv-student");
    const invPeriodSelect = root.querySelector("#fin-inv-period");
    const invPresetSelect = root.querySelector("#fin-inv-preset");
    const invCategoryInput = root.querySelector("#fin-inv-category");
    const invAmountInput = root.querySelector("#fin-inv-amount");
    const invDueInput = root.querySelector("#fin-inv-due");
    const invSubmitBtn = root.querySelector("#fin-inv-submit-btn");

    const payForm = root.querySelector("#fin-payment-form");
    const payInvoiceSelect = root.querySelector("#fin-pay-invoice");
    const payBalanceNote = root.querySelector("#fin-pay-balance-note");
    const payAmountInput = root.querySelector("#fin-pay-amount");
    const payMethodSelect = root.querySelector("#fin-pay-method");
    const payDateInput = root.querySelector("#fin-pay-date");
    const payNotesInput = root.querySelector("#fin-pay-notes");
    const paySubmitBtn = root.querySelector("#fin-pay-submit-btn");
    const lastReceiptBar = root.querySelector("#fin-last-receipt-bar");

    const filterStudentSelect = root.querySelector("#fin-filter-student");
    const filterStatusSelect = root.querySelector("#fin-filter-status");
    const invCountBadge = root.querySelector("#fin-inv-count-badge");
    const invoicesTableContainer = root.querySelector("#fin-invoices-table-container");

    const paySearchInput = root.querySelector("#fin-pay-search");
    const payMethodFilter = root.querySelector("#fin-pay-filter-method");
    const payCountBadge = root.querySelector("#fin-pay-count-badge");
    const paymentsTableContainer = root.querySelector("#fin-payments-table-container");

    const fsForm = root.querySelector("#fin-fs-form");
    const fsCategoryInput = root.querySelector("#fin-fs-category");
    const fsAmountInput = root.querySelector("#fin-fs-amount");
    const fsUnitSelect = root.querySelector("#fin-fs-unit");
    const fsPeriodSelect = root.querySelector("#fin-fs-period");
    const fsDescInput = root.querySelector("#fin-fs-desc");
    const fsSubmitBtn = root.querySelector("#fin-fs-submit-btn");
    const fsCountBadge = root.querySelector("#fin-fs-count-badge");
    const fsTableContainer = root.querySelector("#fin-fs-table-container");

    const expenseForm = root.querySelector("#fin-expense-form");
    const expCatInput = root.querySelector("#fin-exp-cat");
    const expAmountInput = root.querySelector("#fin-exp-amount");
    const expDateInput = root.querySelector("#fin-exp-date");
    const expDescInput = root.querySelector("#fin-exp-desc");
    const expSubmitBtn = root.querySelector("#fin-exp-submit-btn");

    const state = {
        summary: null,
        students: [],
        studentMap: new Map(),
        periods: [],
        periodMap: new Map(),
        units: [],
        unitMap: new Map(),
        feeStructures: [],
        invoices: [],
        invoiceMap: new Map(),
        payments: []
    };

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        const role = type === "error" || type === "warning" ? "alert" : "status";
        bannerArea.innerHTML = `<div class="finance-alert ${type}" role="${role}">${escapeHtml(message)}</div>`;
    }

    function activateTab(tabName) {
        root.querySelectorAll("[data-fin-tab]").forEach((btn) => {
            const active = btn.dataset.finTab === tabName;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        root.querySelectorAll("[data-fin-panel]").forEach((panel) => {
            panel.style.display = panel.dataset.finPanel === tabName ? "block" : "none";
        });
    }

    function renderSummary() {
        const s = state.summary || {
            totalIncome: 0, totalExpenses: 0, netBalance: 0, pendingFees: 0, collectionRatePercent: 0, currencyCode: "UGX"
        };
        const curr = s.currencyCode || "UGX";
        kpiIncome.textContent = formatUgx(s.totalIncome, curr);
        kpiPending.textContent = formatUgx(s.pendingFees, curr);
        kpiRate.textContent = `Pending Fees (${s.collectionRatePercent ?? 0}% Paid)`;
        kpiExpenses.textContent = formatUgx(s.totalExpenses, curr);
        kpiNet.textContent = formatUgx(s.netBalance, curr);
    }

    function renderFeeStructures() {
        fsCountBadge.textContent = `${state.feeStructures.length} structure${state.feeStructures.length === 1 ? "" : "s"}`;

        invPresetSelect.innerHTML = `<option value="">Manual entry...</option>` + state.feeStructures.map((f) => `
            <option value="${escapeHtml(f.id)}">
                ${escapeHtml(f.feeCategory)} — ${escapeHtml(formatUgx(f.amount, f.currencyCode))}
            </option>
        `).join("");

        if (state.feeStructures.length === 0) {
            fsTableContainer.innerHTML = `<div class="empty-state">No fee structures configured yet. Add your first fee structure on the right.</div>`;
            return;
        }

        fsTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Fee Category</th>
                            <th>Class / Unit</th>
                            <th>Academic Period</th>
                            <th>Amount</th>
                            <th>Description</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${state.feeStructures.map((f) => {
                            const unit = state.unitMap.get(f.academicUnitId);
                            const period = state.periodMap.get(f.academicPeriodId);
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(f.feeCategory)}</strong></td>
                                    <td>${escapeHtml(unit ? formatUnitLabel(unit) : "All Classes")}</td>
                                    <td>${escapeHtml(period ? period.periodName : "All Periods")}</td>
                                    <td><strong>${escapeHtml(formatUgx(f.amount, f.currencyCode))}</strong></td>
                                    <td>${escapeHtml(f.description || "-")}</td>
                                    <td>
                                        <button type="button" class="btn btn-ghost btn-sm" data-use-fs="${escapeHtml(f.id)}">Use for Invoice</button>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        fsTableContainer.querySelectorAll("[data-use-fs]").forEach((btn) => {
            btn.addEventListener("click", () => {
                const fs = state.feeStructures.find((f) => f.id === btn.dataset.useFs);
                if (!fs) return;
                activateTab("invoices");
                invPresetSelect.value = fs.id;
                invCategoryInput.value = fs.feeCategory;
                invAmountInput.value = String(fs.amount);
                if (fs.academicPeriodId) invPeriodSelect.value = fs.academicPeriodId;
                invStudentSelect.focus();
            });
        });
    }

    function renderOpenInvoiceSelector(preferredInvoiceId = null) {
        const openInvoices = state.invoices.filter((inv) => inv.status === "UNPAID" || inv.status === "PARTIAL");
        const prevVal = preferredInvoiceId || payInvoiceSelect.value;

        if (openInvoices.length === 0) {
            payInvoiceSelect.innerHTML = `<option value="">No unpaid or partially paid invoices</option>`;
            payBalanceNote.style.display = "none";
            paySubmitBtn.disabled = true;
            return;
        }

        paySubmitBtn.disabled = false;
        const chosen = openInvoices.find((i) => i.id === prevVal) || openInvoices[0];
        payInvoiceSelect.innerHTML = openInvoices.map((inv) => {
            const st = state.studentMap.get(inv.studentId);
            const studentLabel = st ? `${st.admissionNumber} ${st.firstName} ${st.lastName}` : inv.studentId.slice(0, 8);
            return `
                <option value="${escapeHtml(inv.id)}" ${inv.id === chosen.id ? "selected" : ""}>
                    ${escapeHtml(inv.invoiceNumber)} • ${escapeHtml(studentLabel)} • Bal: ${escapeHtml(formatUgx(inv.balance, inv.currencyCode))}
                </option>
            `;
        }).join("");

        syncSelectedInvoiceBalance();
    }

    function syncSelectedInvoiceBalance() {
        const inv = state.invoiceMap.get(payInvoiceSelect.value);
        if (!inv) {
            payBalanceNote.style.display = "none";
            return;
        }
        payBalanceNote.style.display = "block";
        payBalanceNote.innerHTML = `Selected <strong>${escapeHtml(inv.invoiceNumber)}</strong> (${escapeHtml(inv.feeCategory)}): Remaining balance <strong>${escapeHtml(formatUgx(inv.balance, inv.currencyCode))}</strong>`;
        payAmountInput.max = String(inv.balance);
        payAmountInput.value = String(inv.balance);
    }

    function renderInvoicesTable() {
        const studentFilter = filterStudentSelect.value;
        const statusFilter = filterStatusSelect.value;

        const filtered = state.invoices.filter((inv) => {
            if (studentFilter && inv.studentId !== studentFilter) return false;
            if (statusFilter && inv.status !== statusFilter) return false;
            return true;
        });

        invCountBadge.textContent = `${filtered.length} invoice${filtered.length === 1 ? "" : "s"}`;

        if (filtered.length === 0) {
            invoicesTableContainer.innerHTML = state.invoices.length === 0
                ? `<div class="empty-state">No student invoices created yet. Generate an invoice above to begin fee collection.</div>`
                : `<div class="empty-state">No invoices match the selected filters.</div>`;
            return;
        }

        invoicesTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Invoice No.</th>
                            <th>Student</th>
                            <th>Fee Category</th>
                            <th>Total</th>
                            <th>Paid</th>
                            <th>Balance</th>
                            <th>Due Date</th>
                            <th>Status</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((inv) => {
                            const st = state.studentMap.get(inv.studentId);
                            const stLabel = st ? `${st.firstName} ${st.lastName} (${st.admissionNumber})` : inv.studentId.slice(0, 8);
                            const canPay = inv.status === "UNPAID" || inv.status === "PARTIAL";
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(inv.invoiceNumber)}</strong></td>
                                    <td>${escapeHtml(stLabel)}</td>
                                    <td>${escapeHtml(inv.feeCategory)}</td>
                                    <td>${escapeHtml(formatUgx(inv.totalAmount, inv.currencyCode))}</td>
                                    <td>${escapeHtml(formatUgx(inv.amountPaid, inv.currencyCode))}</td>
                                    <td><strong>${escapeHtml(formatUgx(inv.balance, inv.currencyCode))}</strong></td>
                                    <td>${escapeHtml(inv.dueDate || "-")}</td>
                                    <td>${invoiceStatusBadge(inv)}</td>
                                    <td>
                                        ${canPay
                                            ? `<button type="button" class="btn btn-success btn-sm" data-pay-invoice="${escapeHtml(inv.id)}">💳 Pay</button>`
                                            : `<span style="font-size:0.8rem;color:#5b708b;">Settled</span>`}
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        invoicesTableContainer.querySelectorAll("[data-pay-invoice]").forEach((btn) => {
            btn.addEventListener("click", () => {
                renderOpenInvoiceSelector(btn.dataset.payInvoice);
                payAmountInput.focus();
                payForm.scrollIntoView({ behavior: "smooth", block: "nearest" });
            });
        });
    }

    function renderPaymentsTable() {
        const q = (paySearchInput.value || "").trim().toLowerCase();
        const methodVal = payMethodFilter.value;

        const filtered = state.payments.filter((p) => {
            if (methodVal && p.paymentMethod !== methodVal) return false;
            if (q) {
                const st = state.studentMap.get(p.studentId);
                const inv = state.invoiceMap.get(p.invoiceId);
                const hay = [
                    p.receiptNumber,
                    p.paymentMethod,
                    p.notes,
                    st?.firstName,
                    st?.lastName,
                    st?.admissionNumber,
                    inv?.invoiceNumber
                ].filter(Boolean).join(" ").toLowerCase();
                if (!hay.includes(q)) return false;
            }
            return true;
        });

        payCountBadge.textContent = `${filtered.length} payment${filtered.length === 1 ? "" : "s"}`;

        if (filtered.length === 0) {
            paymentsTableContainer.innerHTML = state.payments.length === 0
                ? `<div class="empty-state">No fee payments recorded yet. Record a payment under <strong>Invoices &amp; Payments</strong> to generate official PDF receipts.</div>`
                : `<div class="empty-state">No payments match your search or filter.</div>`;
            return;
        }

        paymentsTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Receipt No.</th>
                            <th>Payment Date</th>
                            <th>Student</th>
                            <th>Invoice</th>
                            <th>Amount Paid</th>
                            <th>Method</th>
                            <th>Notes</th>
                            <th>PDF Receipt</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((p) => {
                            const st = state.studentMap.get(p.studentId);
                            const inv = state.invoiceMap.get(p.invoiceId);
                            const stLabel = st ? `${st.firstName} ${st.lastName} (${st.admissionNumber})` : p.studentId.slice(0, 8);
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(p.receiptNumber)}</strong></td>
                                    <td>${escapeHtml(p.paymentDate || "-")}</td>
                                    <td>${escapeHtml(stLabel)}</td>
                                    <td>${escapeHtml(inv ? inv.invoiceNumber : p.invoiceId.slice(0, 8))}</td>
                                    <td><strong>${escapeHtml(formatUgx(p.amountPaid, p.currencyCode))}</strong></td>
                                    <td><span class="badge badge-info">${escapeHtml(formatMethodLabel(p.paymentMethod))}</span></td>
                                    <td>${escapeHtml(p.notes || "-")}</td>
                                    <td>
                                        <div class="finance-row-actions">
                                            <button type="button" class="btn btn-primary btn-sm" data-receipt-download="${escapeHtml(p.id)}" data-receipt-no="${escapeHtml(p.receiptNumber)}">📄 Download</button>
                                            <button type="button" class="btn btn-ghost btn-sm" data-receipt-open="${escapeHtml(p.id)}" data-receipt-no="${escapeHtml(p.receiptNumber)}">👁️ Open</button>
                                        </div>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        paymentsTableContainer.querySelectorAll("[data-receipt-download]").forEach((btn) => {
            btn.addEventListener("click", () => fetchReceiptPdf(btn.dataset.receiptDownload, btn.dataset.receiptNo, false, btn));
        });
        paymentsTableContainer.querySelectorAll("[data-receipt-open]").forEach((btn) => {
            btn.addEventListener("click", () => fetchReceiptPdf(btn.dataset.receiptOpen, btn.dataset.receiptNo, true, btn));
        });
    }

    async function fetchReceiptPdf(paymentId, receiptNumber, openInNewTab, triggerBtn) {
        const origText = triggerBtn ? triggerBtn.textContent : "";
        if (triggerBtn) {
            triggerBtn.disabled = true;
            triggerBtn.textContent = "⏳ Loading...";
        }
        try {
            const blob = await apiRequest(`/finance/payments/${encodeURIComponent(paymentId)}/receipt/pdf`);
            if (!(blob instanceof Blob) || blob.size === 0) {
                throw new Error("Empty PDF receipt returned by server.");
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
            showToast(`PDF receipt ${receiptNumber || ""} ready!`, "success");
        } catch (err) {
            showBanner("error", `Failed to download PDF receipt: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            if (triggerBtn) {
                triggerBtn.textContent = origText;
                triggerBtn.disabled = false;
            }
        }
    }

    async function refreshFinanceData() {
        const [summaryRes, fsRes, invRes, payRes] = await Promise.all([
            apiRequest("/finance/summary"),
            apiRequest("/finance/fee-structures"),
            apiRequest("/finance/invoices"),
            apiRequest("/finance/payments")
        ]);

        state.summary = summaryRes.data;
        state.feeStructures = fsRes.data || [];
        state.invoices = invRes.data || [];
        state.invoiceMap.clear();
        state.invoices.forEach((inv) => state.invoiceMap.set(inv.id, inv));
        state.payments = payRes.data || [];

        renderSummary();
        renderFeeStructures();
        renderOpenInvoiceSelector();
        renderInvoicesTable();
        renderPaymentsTable();
    }

    async function bootstrapData() {
        showBanner("", "");
        try {
            const [studentsRes, periodsRes, unitsRes] = await Promise.all([
                apiRequest("/students?status=ACTIVE&size=100"),
                apiRequest("/academic-periods"),
                apiRequest("/academic-units")
            ]);

            state.students = studentsRes.data?.items || [];
            state.studentMap.clear();
            state.students.forEach((s) => state.studentMap.set(s.id, s));

            state.periods = periodsRes.data || [];
            state.periodMap.clear();
            state.periods.forEach((p) => state.periodMap.set(p.id, p));

            state.units = unitsRes.data || [];
            state.unitMap.clear();
            state.units.forEach((u) => state.unitMap.set(u.id, u));

            const studentOptions = state.students.map((s) => `
                <option value="${escapeHtml(s.id)}">${escapeHtml(s.admissionNumber)} — ${escapeHtml(s.firstName)} ${escapeHtml(s.lastName)}</option>
            `).join("");
            invStudentSelect.innerHTML = state.students.length === 0
                ? `<option value="">No active students registered yet</option>`
                : studentOptions;
            filterStudentSelect.innerHTML = `<option value="">All Students</option>` + studentOptions;

            const periodOptions = state.periods.map((p) => `
                <option value="${escapeHtml(p.id)}">${escapeHtml(p.periodName)} (${escapeHtml(p.status)})</option>
            `).join("");
            invPeriodSelect.innerHTML = `<option value="">None / General</option>` + periodOptions;
            fsPeriodSelect.innerHTML = `<option value="">All Periods</option>` + periodOptions;

            fsUnitSelect.innerHTML = `<option value="">All Classes</option>` + state.units.map((u) => `
                <option value="${escapeHtml(u.id)}">${escapeHtml(formatUnitLabel(u))}</option>
            `).join("");

            await refreshFinanceData();
        } catch (err) {
            showBanner("error", `Failed to load school finance data: ${err.message}`);
            invoicesTableContainer.innerHTML = `<div class="empty-state">Unable to load finance records.</div>`;
        }
    }

    invPresetSelect.addEventListener("change", () => {
        const fs = state.feeStructures.find((f) => f.id === invPresetSelect.value);
        if (!fs) return;
        invCategoryInput.value = fs.feeCategory;
        invAmountInput.value = String(fs.amount);
        if (fs.academicPeriodId) invPeriodSelect.value = fs.academicPeriodId;
    });

    payInvoiceSelect.addEventListener("change", () => syncSelectedInvoiceBalance());

    invForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const studentId = invStudentSelect.value;
        const feeCategory = (invCategoryInput.value || "").trim();
        const totalAmount = Number(invAmountInput.value);

        if (!studentId) {
            showBanner("error", "Please select a student for the invoice.");
            return;
        }
        if (!feeCategory) {
            showBanner("error", "Fee category is required.");
            return;
        }
        if (!Number.isFinite(totalAmount) || totalAmount < 1) {
            showBanner("error", "Total amount must be at least UGX 1.");
            return;
        }

        invSubmitBtn.disabled = true;
        invSubmitBtn.textContent = "⏳ Generating Invoice...";
        try {
            const res = await apiRequest("/finance/invoices", {
                method: "POST",
                body: JSON.stringify({
                    studentId,
                    academicPeriodId: invPeriodSelect.value || null,
                    feeCategory,
                    totalAmount,
                    dueDate: invDueInput.value || null
                })
            });
            const created = res.data;
            invCategoryInput.value = "";
            invAmountInput.value = "";
            invPresetSelect.value = "";
            showBanner("success", `Invoice ${created.invoiceNumber} created for ${formatUgx(created.totalAmount, created.currencyCode)}.`);
            showToast(`Invoice ${created.invoiceNumber} generated!`, "success");
            await refreshFinanceData();
            renderOpenInvoiceSelector(created.id);
        } catch (err) {
            showBanner("error", `Failed to create invoice: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            invSubmitBtn.disabled = false;
            invSubmitBtn.textContent = "🧾 Generate Invoice";
        }
    });

    payForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const invoiceId = payInvoiceSelect.value;
        const amountPaid = Number(payAmountInput.value);
        const paymentMethod = payMethodSelect.value;
        const invoice = state.invoiceMap.get(invoiceId);

        if (!invoiceId || !invoice) {
            showBanner("error", "Please select an open invoice to record a payment.");
            return;
        }
        if (!Number.isFinite(amountPaid) || amountPaid < 1) {
            showBanner("error", "Payment amount must be at least UGX 1.");
            return;
        }
        if (amountPaid > Number(invoice.balance)) {
            showBanner("error", `Payment cannot exceed remaining balance of ${formatUgx(invoice.balance, invoice.currencyCode)}.`);
            return;
        }

        paySubmitBtn.disabled = true;
        paySubmitBtn.textContent = "⏳ Recording Payment...";
        try {
            const res = await apiRequest("/finance/payments", {
                method: "POST",
                body: JSON.stringify({
                    invoiceId,
                    amountPaid,
                    paymentMethod,
                    paymentDate: payDateInput.value || null,
                    notes: (payNotesInput.value || "").trim() || null
                })
            });
            const payment = res.data;
            payNotesInput.value = "";
            showBanner("success", `Payment ${payment.receiptNumber} recorded: ${formatUgx(payment.amountPaid, payment.currencyCode)} via ${formatMethodLabel(payment.paymentMethod)}.`);
            showToast(`Receipt ${payment.receiptNumber} created!`, "success");

            lastReceiptBar.style.display = "block";
            lastReceiptBar.innerHTML = `
                <div class="finance-alert success" style="margin-bottom:0;display:flex;align-items:center;justify-content:space-between;gap:10px;flex-wrap:wrap;">
                    <span>Receipt <strong>${escapeHtml(payment.receiptNumber)}</strong> ready!</span>
                    <div class="finance-row-actions">
                        <button type="button" class="btn btn-primary btn-sm" id="fin-dl-latest-pdf">📄 Download PDF Receipt</button>
                        <button type="button" class="btn btn-ghost btn-sm" id="fin-open-latest-pdf">👁️ Open PDF</button>
                    </div>
                </div>
            `;
            lastReceiptBar.querySelector("#fin-dl-latest-pdf").addEventListener("click", (ev) =>
                fetchReceiptPdf(payment.id, payment.receiptNumber, false, ev.currentTarget));
            lastReceiptBar.querySelector("#fin-open-latest-pdf").addEventListener("click", (ev) =>
                fetchReceiptPdf(payment.id, payment.receiptNumber, true, ev.currentTarget));

            await refreshFinanceData();
        } catch (err) {
            showBanner("error", `Failed to record payment: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            paySubmitBtn.disabled = false;
            paySubmitBtn.textContent = "✅ Record Payment";
        }
    });

    fsForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const feeCategory = (fsCategoryInput.value || "").trim();
        const amount = Number(fsAmountInput.value);
        if (!feeCategory) {
            showBanner("error", "Fee category is required.");
            return;
        }
        if (!Number.isFinite(amount) || amount < 0) {
            showBanner("error", "Fee structure amount must be 0 or greater.");
            return;
        }

        fsSubmitBtn.disabled = true;
        fsSubmitBtn.textContent = "⏳ Saving...";
        try {
            const res = await apiRequest("/finance/fee-structures", {
                method: "POST",
                body: JSON.stringify({
                    academicPeriodId: fsPeriodSelect.value || null,
                    academicUnitId: fsUnitSelect.value || null,
                    feeCategory,
                    amount,
                    description: (fsDescInput.value || "").trim() || null
                })
            });
            fsForm.reset();
            showBanner("success", `Fee structure "${res.data.feeCategory}" (${formatUgx(res.data.amount, res.data.currencyCode)}) saved.`);
            showToast("Fee structure created!", "success");
            await refreshFinanceData();
        } catch (err) {
            showBanner("error", `Failed to create fee structure: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            fsSubmitBtn.disabled = false;
            fsSubmitBtn.textContent = "💾 Save Fee Structure";
        }
    });

    expenseForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const category = (expCatInput.value || "").trim();
        const description = (expDescInput.value || "").trim();
        const amount = Number(expAmountInput.value);
        if (!category || !description || !Number.isFinite(amount) || amount < 1) {
            showBanner("error", "Category, description, and amount (at least UGX 1) are required.");
            return;
        }
        expSubmitBtn.disabled = true;
        expSubmitBtn.textContent = "⏳ Recording...";
        try {
            const res = await apiRequest("/finance/expenses", {
                method: "POST",
                body: JSON.stringify({
                    category,
                    description,
                    amount,
                    expenseDate: expDateInput.value || null
                })
            });
            expenseForm.reset();
            expDateInput.value = todayIsoDate();
            showBanner("success", `Expense "${res.data.category}" (${formatUgx(res.data.amount, res.data.currencyCode)}) recorded.`);
            showToast("Expense recorded!", "success");
            await refreshFinanceData();
        } catch (err) {
            showBanner("error", `Failed to record expense: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            expSubmitBtn.disabled = false;
            expSubmitBtn.textContent = "📉 Record Expense";
        }
    });

    root.querySelectorAll("[data-fin-tab]").forEach((btn) => {
        btn.addEventListener("click", () => activateTab(btn.dataset.finTab));
    });
    filterStudentSelect.addEventListener("change", () => renderInvoicesTable());
    filterStatusSelect.addEventListener("change", () => renderInvoicesTable());
    paySearchInput.addEventListener("input", () => renderPaymentsTable());
    payMethodFilter.addEventListener("change", () => renderPaymentsTable());
    refreshBtn.addEventListener("click", () => bootstrapData());

    bootstrapData();
}
