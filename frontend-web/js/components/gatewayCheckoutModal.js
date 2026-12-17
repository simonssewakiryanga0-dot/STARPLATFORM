import { apiRequest } from "../core/apiClient.js";
import { escapeHtml } from "./modal.js";
import { showToast } from "./toast.js";

function renderGatewayModal({ title, bodyHtml, type = "info" }) {
    const root = document.getElementById("modal-root");
    if (!root) return;
    root.innerHTML = `
        <div class="modal-overlay" role="dialog" aria-modal="true" aria-labelledby="gw-modal-title">
            <div class="modal-box" style="max-width:580px;width:94%;">
                <div class="modal-header ${type}">
                    <span id="gw-modal-title">${escapeHtml(title)}</span>
                    <button type="button" id="gw-x-close" aria-label="Close"
                            style="background:none;border:none;color:#fff;font-size:1.2rem;cursor:pointer;">✕</button>
                </div>
                <div class="modal-body">${bodyHtml}</div>
            </div>
        </div>
    `;
    root.querySelector("#gw-x-close")?.addEventListener("click", closeGatewayModal);
}

function closeGatewayModal() {
    const root = document.getElementById("modal-root");
    if (root) root.innerHTML = "";
}

function createKey(prefix = "gw") {
    if (window.crypto && typeof window.crypto.randomUUID === "function") {
        return `${prefix}-${window.crypto.randomUUID()}`;
    }
    return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
}

function formatUgx(amount, currency = "UGX") {
    const num = Number(amount || 0);
    return `${currency || "UGX"} ${Math.round(Number.isFinite(num) ? num : 0).toLocaleString("en-US")}`;
}

/**
 * Reusable Option C Flutterwave v3 / Sandbox Async Payment Checkout Modal.
 * Initiates a PENDING gateway intent, displays the hosted Flutterwave link (in live mode)
 * or Sandbox confirmation controls (in sandbox mode), polls/verifies status, and invokes
 * `onSettled(intent)` once webhook/server verification confirms COMPLETED.
 */
export async function startGatewayCheckout({
    paymentScope,
    studentId = null,
    invoiceId = null,
    planCode = null,
    billingPeriods = 1,
    amount = null,
    paymentMethod = "MTN_MOMO",
    payerPhone = null,
    notes = null,
    onSettled = null
}) {
    const idempotencyKey = createKey(paymentScope === "SUBSCRIPTION" ? "gwsub" : "gwfee");

    const initRes = await apiRequest("/payments/gateway/initiate", {
        method: "POST",
        body: JSON.stringify({
            paymentScope,
            studentId,
            invoiceId,
            planCode,
            billingPeriods,
            amount,
            paymentMethod,
            payerPhone: payerPhone || null,
            idempotencyKey,
            notes: notes || null
        })
    });

    let intent = initRes.data;

    const renderBody = (current, statusBannerHtml = "") => {
        const isCompleted = current.status === "COMPLETED";
        const isFailed = current.status === "FAILED" || current.status === "CANCELLED";
        const isSandbox = current.provider === "SANDBOX";
        const settlementTarget = current.paymentScope === "SUBSCRIPTION"
            ? "STAR PLATFORM Merchant Account (100%)"
            : (current.subaccountId
                ? `School Split Subaccount (${escapeHtml(current.subaccountId)}${Number(current.platformFeePercent || 0) > 0 ? ` • ${current.platformFeePercent}% platform fee` : ""})`
                : "School Collection Account (Default)");

        return `
            <div id="gw-modal-root">
                ${statusBannerHtml}
                <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;background:#f4f8ff;border:1px solid #d5e4fb;border-radius:10px;padding:12px;margin-bottom:14px;font-size:0.9rem;">
                    <div><strong>Reference (tx_ref):</strong><br><code>${escapeHtml(current.txRef)}</code></div>
                    <div><strong>Amount:</strong><br><strong style="color:#0d47a1;">${escapeHtml(formatUgx(current.amountUgx, current.currencyCode))}</strong></div>
                    <div><strong>Gateway Mode:</strong><br><span class="badge ${isSandbox ? "badge-warning" : "badge-info"}">${escapeHtml(current.provider)}</span></div>
                    <div><strong>Status:</strong><br><span class="badge ${isCompleted ? "badge-success" : isFailed ? "badge-danger" : "badge-warning"}">${escapeHtml(current.status)}</span></div>
                    <div style="grid-column:1 / -1;"><strong>Settlement Routing:</strong> ${settlementTarget}</div>
                </div>

                ${current.instructions ? `<p style="font-size:0.88rem;color:var(--text-muted);margin-bottom:12px;">${escapeHtml(current.instructions)}</p>` : ""}

                <div style="display:flex;flex-wrap:wrap;gap:10px;margin-top:10px;">
                    ${!isCompleted && current.checkoutUrl ? `
                        <a href="${escapeHtml(current.checkoutUrl)}" target="_blank" rel="noopener noreferrer" class="btn btn-primary">
                            🌐 Open Flutterwave Checkout (MTN MoMo / Airtel / Card)
                        </a>
                    ` : ""}

                    ${!isCompleted ? `
                        <button type="button" class="btn btn-outline" id="gw-verify-btn">
                            🔄 Verify Payment Status
                        </button>
                    ` : ""}

                    ${!isCompleted && isSandbox ? `
                        <button type="button" class="btn btn-success" id="gw-sandbox-confirm-btn">
                            ✅ Confirm Sandbox Payment (Test Mode)
                        </button>
                    ` : ""}

                    <button type="button" class="btn btn-ghost" id="gw-close-btn">
                        ${isCompleted ? "Done" : "Close"}
                    </button>
                </div>
            </div>
        `;
    };

    const bindModalEvents = (current) => {
        const container = document.getElementById("modal-root");
        if (!container) return;

        container.querySelector("#gw-close-btn")?.addEventListener("click", () => closeGatewayModal());

        const verifyBtn = container.querySelector("#gw-verify-btn");
        verifyBtn?.addEventListener("click", async () => {
            verifyBtn.disabled = true;
            verifyBtn.textContent = "⏳ Checking with Gateway...";
            try {
                const vRes = await apiRequest(`/payments/gateway/intents/${encodeURIComponent(current.id)}/verify`, {
                    method: "POST"
                });
                intent = vRes.data;
                const ok = intent.status === "COMPLETED";
                const banner = ok
                    ? `<div class="sa-alert success" style="margin-bottom:10px;">Payment verified &amp; settled! Receipt PDF is now ready.</div>`
                    : `<div class="sa-alert info" style="margin-bottom:10px;">Current status: <strong>${escapeHtml(intent.status)}</strong>. ${escapeHtml(intent.instructions || "")}</div>`;
                renderGatewayModal({
                    type: ok ? "success" : "info",
                    title: "🌐 Flutterwave / Mobile Money Checkout",
                    bodyHtml: renderBody(intent, banner)
                });
                bindModalEvents(intent);
                if (ok) {
                    showToast("Payment verified and settled!", "success");
                    if (typeof onSettled === "function") await onSettled(intent);
                }
            } catch (err) {
                showToast(err.message, "error");
                verifyBtn.disabled = false;
                verifyBtn.textContent = "🔄 Verify Payment Status";
            }
        });

        const sbxBtn = container.querySelector("#gw-sandbox-confirm-btn");
        sbxBtn?.addEventListener("click", async () => {
            sbxBtn.disabled = true;
            sbxBtn.textContent = "⏳ Settling Sandbox Payment...";
            try {
                const cRes = await apiRequest(`/payments/gateway/intents/${encodeURIComponent(current.id)}/sandbox-confirm`, {
                    method: "POST"
                });
                intent = cRes.data;
                renderGatewayModal({
                    type: "success",
                    title: "✅ Payment Confirmed & Settled",
                    bodyHtml: renderBody(intent, `<div class="sa-alert success" style="margin-bottom:10px;">Sandbox payment confirmed! Balances updated and official Receipt PDF is ready.</div>`)
                });
                bindModalEvents(intent);
                showToast("Payment settled! Receipt PDF ready.", "success");
                if (typeof onSettled === "function") await onSettled(intent);
            } catch (err) {
                showToast(err.message, "error");
                sbxBtn.disabled = false;
                sbxBtn.textContent = "✅ Confirm Sandbox Payment (Test Mode)";
            }
        });
    };

    renderGatewayModal({
        type: "info",
        title: "🌐 Flutterwave / Mobile Money Checkout",
        bodyHtml: renderBody(intent)
    });
    bindModalEvents(intent);
    return intent;
}
