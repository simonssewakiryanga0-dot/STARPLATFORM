import { apiRequest } from "../core/apiClient.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";
import { startGatewayCheckout } from "../components/gatewayCheckoutModal.js";

const METHOD_LABELS = {
    MTN_MOMO: "MTN Mobile Money",
    AIRTEL_MONEY: "Airtel Money",
    CARD: "Visa / Mastercard",
    BANK_TRANSFER: "Bank Transfer",
    MOBILE_MONEY: "Mobile Money",
    ONLINE: "Online",
    CASH: "Cash"
};

function formatUgx(amount, currency = "UGX") {
    const num = Number(amount || 0);
    return `${currency || "UGX"} ${Math.round(Number.isFinite(num) ? num : 0).toLocaleString("en-US")}`;
}

function formatDate(iso) {
    if (!iso) return "Unlimited / Free Tier";
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return String(iso);
    return d.toLocaleDateString("en-UG", { year: "numeric", month: "short", day: "numeric" });
}

function newIdempotencyKey() {
    if (window.crypto && typeof window.crypto.randomUUID === "function") {
        return `subpay-${window.crypto.randomUUID()}`;
    }
    return `subpay-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
}

/**
 * School Admin Self-Service Subscription & Billing Module (sc-billing).
 * Allows schools to view their active STAR PLATFORM plan, expiry date, available UGX plans,
 * pay STAR PLATFORM for renewals/upgrades, and download official Subscription Receipt PDFs.
 */
export async function renderSchoolBillingView() {
    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>👑 Subscription &amp; Billing — STAR PLATFORM</h2>
                    <p>Manage your school's STAR PLATFORM subscription plan, renew or upgrade in UGX, and download official payment receipts.</p>
                </div>
                <button type="button" class="btn btn-ghost" id="sc-bill-refresh">🔄 Refresh</button>
            </section>

            <div id="sc-bill-banner"></div>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">👑</div><div><div class="kpi-value" id="sc-bill-kpi-plan">—</div><div class="kpi-label">Active Plan</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">📅</div><div><div class="kpi-value" id="sc-bill-kpi-expiry">—</div><div class="kpi-label">Valid Until</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">💰</div><div><div class="kpi-value" id="sc-bill-kpi-paid">UGX 0</div><div class="kpi-label">Total Paid to STAR PLATFORM</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">🧾</div><div><div class="kpi-value" id="sc-bill-kpi-count">0</div><div class="kpi-label">Verified Receipts</div></div></div>
            </section>

            <section class="grid-2-1">
                <div class="glass-card">
                    <div class="card-header">
                        <h3>1. Available STAR PLATFORM Plans (UGX)</h3>
                        <span class="badge badge-info" id="sc-bill-plans-badge">0 plans</span>
                    </div>
                    <div class="card-body" id="sc-bill-plans-host">
                        <div class="empty-state">Loading STAR PLATFORM subscription plans...</div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header">
                        <h3>2. Pay Subscription Now (UGX)</h3>
                        <span class="badge badge-success">Instant Activation</span>
                    </div>
                    <div class="card-body">
                        <form id="sc-bill-checkout-form" novalidate>
                            <div class="form-group">
                                <label for="sc-bill-plan">Subscription Plan *</label>
                                <select id="sc-bill-plan" class="form-control" required>
                                    <option value="">-- Select a paid UGX plan --</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label for="sc-bill-periods">Billing Periods (Months / Terms / Years)</label>
                                <input id="sc-bill-periods" type="number" min="1" max="12" value="1" class="form-control" required>
                            </div>
                            <div class="form-group">
                                <label>Total Amount Due</label>
                                <div id="sc-bill-total-preview" style="font-size:1.15rem;font-weight:800;color:var(--brand-royal-blue);padding:6px 0;">UGX 0</div>
                            </div>
                            <div class="form-group">
                                <label for="sc-bill-method">Payment Method *</label>
                                <select id="sc-bill-method" class="form-control" required>
                                    <option value="MTN_MOMO">MTN Mobile Money (UGX)</option>
                                    <option value="AIRTEL_MONEY">Airtel Money (UGX)</option>
                                    <option value="CARD">Visa / Mastercard</option>
                                    <option value="BANK_TRANSFER">Bank Transfer</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label for="sc-bill-phone">Payer Phone Number</label>
                                <input id="sc-bill-phone" type="tel" class="form-control" placeholder="+256 772 000 000" maxlength="30">
                            </div>
                            <div class="form-group">
                                <label for="sc-bill-notes">Reference / Notes (Optional)</label>
                                <input id="sc-bill-notes" type="text" class="form-control" placeholder="e.g. Term 1 2026 platform renewal" maxlength="200">
                            </div>
                            <button type="submit" class="btn btn-success" id="sc-bill-submit-btn" style="width:100%;">
                                💳 Pay Subscription Now
                            </button>
                            <button type="button" class="btn btn-primary" id="sc-bill-gateway-btn" style="width:100%;margin-top:8px;">
                                🌐 Pay via Flutterwave / Mobile Money Gateway
                            </button>
                        </form>
                    </div>
                </div>
            </section>

            <div class="glass-card" style="margin-top:var(--space-4);">
                <div class="card-header">
                    <h3>3. Subscription Payment History &amp; Official Receipts</h3>
                    <span class="badge badge-info" id="sc-bill-history-badge">0 payments</span>
                </div>
                <div class="card-body" id="sc-bill-history-host">
                    <div class="empty-state">Loading subscription payment history...</div>
                </div>
            </div>
        `,
        bind: (root) => {
            const state = {
                overview: null,
                idempotencyKey: newIdempotencyKey()
            };

            const banner = root.querySelector("#sc-bill-banner");
            const kpiPlan = root.querySelector("#sc-bill-kpi-plan");
            const kpiExpiry = root.querySelector("#sc-bill-kpi-expiry");
            const kpiPaid = root.querySelector("#sc-bill-kpi-paid");
            const kpiCount = root.querySelector("#sc-bill-kpi-count");
            const plansBadge = root.querySelector("#sc-bill-plans-badge");
            const plansHost = root.querySelector("#sc-bill-plans-host");
            const historyBadge = root.querySelector("#sc-bill-history-badge");
            const historyHost = root.querySelector("#sc-bill-history-host");
            const planSelect = root.querySelector("#sc-bill-plan");
            const periodsInput = root.querySelector("#sc-bill-periods");
            const totalPreview = root.querySelector("#sc-bill-total-preview");
            const methodSelect = root.querySelector("#sc-bill-method");
            const phoneInput = root.querySelector("#sc-bill-phone");
            const notesInput = root.querySelector("#sc-bill-notes");
            const form = root.querySelector("#sc-bill-checkout-form");
            const submitBtn = root.querySelector("#sc-bill-submit-btn");
            const gatewayBtn = root.querySelector("#sc-bill-gateway-btn");
            const refreshBtn = root.querySelector("#sc-bill-refresh");

            function setBanner(type, message) {
                banner.innerHTML = message
                    ? `<div class="sa-alert ${escapeHtml(type)}" role="alert" style="margin-bottom:var(--space-3);">${escapeHtml(message)}</div>`
                    : "";
            }

            function getPaidPlans() {
                const plans = state.overview?.availablePlans || [];
                return plans.filter((p) => Number(p.priceAmount || 0) > 0 && p.billingInterval !== "FREE");
            }

            function updateTotalPreview() {
                const selected = getPaidPlans().find((p) => p.planCode === planSelect.value);
                const periods = Math.max(1, Math.min(12, parseInt(periodsInput.value || "1", 10) || 1));
                if (!selected) {
                    totalPreview.textContent = "UGX 0";
                    return;
                }
                const total = Number(selected.priceAmount || 0) * periods;
                totalPreview.textContent = formatUgx(total, selected.currencyCode);
            }

            async function downloadReceipt(paymentId, receiptNumber, btn) {
                const orig = btn.textContent;
                btn.disabled = true;
                btn.textContent = "⏳ Downloading...";
                try {
                    const blob = await apiRequest(
                        `/billing/subscription/payments/${encodeURIComponent(paymentId)}/receipt/pdf`,
                        { headers: { Accept: "application/pdf, application/json" } }
                    );
                    if (!(blob instanceof Blob) || blob.size === 0) {
                        throw new Error("Empty receipt PDF returned.");
                    }
                    const url = URL.createObjectURL(blob);
                    const a = document.createElement("a");
                    a.href = url;
                    a.download = `star-subscription-receipt-${receiptNumber || paymentId}.pdf`;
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

            function render() {
                const ov = state.overview;
                if (!ov) return;

                const sub = ov.currentSubscription;
                const ent = ov.entitlements;
                kpiPlan.textContent = sub?.planName || ent?.effectivePlanName || "Free Tier";
                kpiExpiry.textContent = sub?.endsAt ? formatDate(sub.endsAt) : "Free Tier";
                kpiPaid.textContent = formatUgx(ov.totalPaidUgx, ov.currencyCode);
                kpiCount.textContent = String((ov.payments || []).length);

                const allPlans = ov.availablePlans || [];
                const paidPlans = getPaidPlans();
                plansBadge.textContent = `${allPlans.length} plan${allPlans.length === 1 ? "" : "s"}`;

                if (allPlans.length === 0) {
                    plansHost.innerHTML = `<div class="empty-state">No subscription plans configured yet. Contact STAR PLATFORM Super Admin.</div>`;
                } else {
                    plansHost.innerHTML = `
                        <div class="table-wrap">
                            <table class="data-table">
                                <thead>
                                    <tr>
                                        <th>Plan</th>
                                        <th>Interval</th>
                                        <th>Price (UGX)</th>
                                        <th>Action</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    ${allPlans.map((p) => {
                                        const isCurrent = (sub?.planCode || ent?.effectivePlanCode) === p.planCode;
                                        const isPaid = Number(p.priceAmount || 0) > 0 && p.billingInterval !== "FREE";
                                        return `
                                            <tr>
                                                <td>
                                                    <strong>${escapeHtml(p.planName)}</strong>
                                                    ${isCurrent ? `<span class="badge badge-success" style="margin-left:6px;">Current</span>` : ""}
                                                    <div style="font-size:0.82rem;color:var(--text-muted);">${escapeHtml(p.description || p.planCode)}</div>
                                                </td>
                                                <td><span class="badge badge-info">${escapeHtml(p.billingInterval)}</span></td>
                                                <td><strong>${escapeHtml(formatUgx(p.priceAmount, p.currencyCode))}</strong></td>
                                                <td>
                                                    ${isPaid
                                                        ? `<button type="button" class="btn btn-primary btn-sm" data-pick-plan="${escapeHtml(p.planCode)}">Select Plan</button>`
                                                        : `<span class="badge badge-secondary">Included</span>`}
                                                </td>
                                            </tr>
                                        `;
                                    }).join("")}
                                </tbody>
                            </table>
                        </div>
                    `;
                    plansHost.querySelectorAll("[data-pick-plan]").forEach((btn) => {
                        btn.addEventListener("click", () => {
                            planSelect.value = btn.dataset.pickPlan;
                            state.idempotencyKey = newIdempotencyKey();
                            updateTotalPreview();
                            planSelect.focus();
                        });
                    });
                }

                const prevVal = planSelect.value;
                planSelect.innerHTML = `<option value="">-- Select a paid UGX plan --</option>` +
                    paidPlans.map((p) =>
                        `<option value="${escapeHtml(p.planCode)}">${escapeHtml(p.planName)} — ${escapeHtml(formatUgx(p.priceAmount, p.currencyCode))} / ${escapeHtml(p.billingInterval)}</option>`
                    ).join("");
                if (prevVal && paidPlans.some((p) => p.planCode === prevVal)) {
                    planSelect.value = prevVal;
                } else if (paidPlans.length > 0) {
                    planSelect.value = paidPlans[0].planCode;
                }
                updateTotalPreview();

                const payments = ov.payments || [];
                historyBadge.textContent = `${payments.length} payment${payments.length === 1 ? "" : "s"}`;
                if (payments.length === 0) {
                    historyHost.innerHTML = `<div class="empty-state">No STAR PLATFORM subscription payments recorded yet. Use the checkout form above to activate or renew your plan.</div>`;
                } else {
                    historyHost.innerHTML = `
                        <div class="table-wrap">
                            <table class="data-table">
                                <thead>
                                    <tr>
                                        <th>Receipt No</th>
                                        <th>Plan</th>
                                        <th>Amount</th>
                                        <th>Method</th>
                                        <th>Status</th>
                                        <th>Paid Date</th>
                                        <th>Official Receipt</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    ${payments.map((p) => `
                                        <tr>
                                            <td><strong>${escapeHtml(p.receiptNumber)}</strong></td>
                                            <td>${escapeHtml(p.planName)} <small style="color:var(--text-muted);">(${escapeHtml(p.planCode)})</small></td>
                                            <td><strong>${escapeHtml(formatUgx(p.amountUgx, p.currencyCode))}</strong></td>
                                            <td><span class="badge badge-info">${escapeHtml(METHOD_LABELS[p.paymentMethod] || p.paymentMethod)}</span></td>
                                            <td><span class="badge badge-success">${escapeHtml(p.paymentStatus)}</span></td>
                                            <td>${escapeHtml(formatDate(p.paidAt))}</td>
                                            <td>
                                                <button type="button" class="btn btn-outline btn-sm" data-sub-receipt-dl="${escapeHtml(p.id)}" data-receipt-no="${escapeHtml(p.receiptNumber)}">
                                                    📄 Download PDF
                                                </button>
                                            </td>
                                        </tr>
                                    `).join("")}
                                </tbody>
                            </table>
                        </div>
                    `;
                    historyHost.querySelectorAll("[data-sub-receipt-dl]").forEach((btn) => {
                        btn.addEventListener("click", () => downloadReceipt(btn.dataset.subReceiptDl, btn.dataset.receiptNo, btn));
                    });
                }
            }

            async function loadBilling() {
                setBanner("", "");
                refreshBtn.disabled = true;
                try {
                    const res = await apiRequest("/billing/subscription/me");
                    state.overview = res.data;
                    render();
                } catch (err) {
                    setBanner("error", `Unable to load subscription billing: ${err.message}`);
                    plansHost.innerHTML = `<div class="empty-state">${escapeHtml(err.message)}</div>`;
                    historyHost.innerHTML = `<div class="empty-state">${escapeHtml(err.message)}</div>`;
                } finally {
                    refreshBtn.disabled = false;
                }
            }

            planSelect.addEventListener("change", () => {
                state.idempotencyKey = newIdempotencyKey();
                updateTotalPreview();
            });
            periodsInput.addEventListener("input", () => {
                state.idempotencyKey = newIdempotencyKey();
                updateTotalPreview();
            });

            form.addEventListener("submit", async (e) => {
                e.preventDefault();
                setBanner("", "");
                const planCode = planSelect.value;
                const billingPeriods = parseInt(periodsInput.value || "1", 10);
                if (!planCode) {
                    setBanner("warning", "Please select a paid STAR PLATFORM subscription plan.");
                    return;
                }
                if (!billingPeriods || billingPeriods < 1 || billingPeriods > 12) {
                    setBanner("warning", "Billing periods must be between 1 and 12.");
                    return;
                }

                submitBtn.disabled = true;
                submitBtn.textContent = "⏳ Processing Subscription Payment...";
                try {
                    const res = await apiRequest("/billing/subscription/checkout", {
                        method: "POST",
                        body: JSON.stringify({
                            planCode,
                            billingPeriods,
                            paymentMethod: methodSelect.value,
                            payerPhone: phoneInput.value.trim() || null,
                            idempotencyKey: state.idempotencyKey,
                            notes: notesInput.value.trim() || null
                        })
                    });
                    const pay = res.data?.payment;
                    state.idempotencyKey = newIdempotencyKey();
                    notesInput.value = "";
                    setBanner("success", `Subscription activated! Receipt ${pay?.receiptNumber || ""} (${formatUgx(pay?.amountUgx, pay?.currencyCode)}) is ready to download below.`);
                    showToast(`Subscription payment succeeded (${pay?.receiptNumber || ""})`, "success");
                    await loadBilling();
                } catch (err) {
                    setBanner("error", `Subscription checkout failed: ${err.message}`);
                    showToast(err.message, "error");
                } finally {
                    submitBtn.disabled = false;
                    submitBtn.textContent = "💳 Pay Subscription Now";
                }
            });

            gatewayBtn?.addEventListener("click", async () => {
                setBanner("", "");
                const planCode = planSelect.value;
                const billingPeriods = parseInt(periodsInput.value || "1", 10);
                if (!planCode) {
                    setBanner("warning", "Please select a paid STAR PLATFORM subscription plan first.");
                    return;
                }
                gatewayBtn.disabled = true;
                try {
                    await startGatewayCheckout({
                        paymentScope: "SUBSCRIPTION",
                        planCode,
                        billingPeriods,
                        paymentMethod: methodSelect.value,
                        payerPhone: phoneInput.value.trim() || null,
                        notes: notesInput.value.trim() || null,
                        onSettled: async () => {
                            await loadBilling();
                        }
                    });
                } catch (err) {
                    setBanner("error", `Gateway checkout failed: ${err.message}`);
                    showToast(err.message, "error");
                } finally {
                    gatewayBtn.disabled = false;
                }
            });

            refreshBtn.addEventListener("click", loadBilling);
            loadBilling();
        }
    };
}
