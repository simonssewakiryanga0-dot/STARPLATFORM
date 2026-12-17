import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { APP_CONFIG } from "../core/config.js";
import { escapeHtml, showModal } from "../components/modal.js";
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

const PREFS_STORAGE_KEY = "star_platform_parent_notice_prefs_v1";

/**
 * Shared Parent Portal state preserved across all 8 sidebar screens so switching a child
 * stays synchronized on Dashboard, My Children, Results, Attendance, Fees, Library, Notices & Support.
 */
const sharedState = {
    overview: null,
    selectedChildId: null,
    schoolLogoUrl: null,
    schoolLogoKey: null,
    studentPhotoCache: new Map(),
    paymentIdempotencyKey: createIdempotencyKey(),
    notices: null,
    tickets: null
};

function createIdempotencyKey() {
    if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
        return `pay-${crypto.randomUUID()}`;
    }
    return `pay-${Date.now()}-${Math.random().toString(16).slice(2, 14)}`;
}

function formatUgx(amount, currency = "UGX") {
    const n = Number(amount || 0);
    return `${currency || "UGX"} ${n.toLocaleString("en-US", { maximumFractionDigits: 2 })}`;
}

function formatDate(val) {
    if (!val) return "-";
    try {
        const dt = new Date(val);
        if (Number.isNaN(dt.getTime())) return String(val);
        return dt.toLocaleDateString("en-GB", { day: "2-digit", month: "short", year: "numeric" });
    } catch {
        return String(val);
    }
}

function isPayableInvoice(inv) {
    return inv && inv.status !== "PAID" && inv.status !== "CANCELLED" && Number(inv.balance || 0) > 0;
}

function invoiceStatusBadge(inv) {
    if (inv.status === "PAID") return `<span class="badge badge-success">Paid</span>`;
    if (inv.status === "PARTIAL") {
        return inv.overdue
            ? `<span class="badge badge-danger">Partial • Overdue</span>`
            : `<span class="badge badge-warning">Partial</span>`;
    }
    if (inv.status === "CANCELLED") return `<span class="badge badge-danger">Cancelled</span>`;
    return inv.overdue
        ? `<span class="badge badge-danger">Overdue</span>`
        : `<span class="badge badge-danger">Unpaid</span>`;
}

function ticketStatusBadge(status) {
    switch ((status || "").toUpperCase()) {
        case "RESOLVED": return `<span class="badge badge-success">Resolved</span>`;
        case "CLOSED": return `<span class="badge badge-info">Closed</span>`;
        case "IN_PROGRESS": return `<span class="badge badge-warning">In Review</span>`;
        default: return `<span class="badge badge-danger">Open</span>`;
    }
}

function getSelectedChild() {
    const list = sharedState.overview?.children || [];
    if (list.length === 0) return null;
    return list.find((c) => c.student?.id === sharedState.selectedChildId) || list[0];
}

function childDisplayName(child) {
    if (!child?.student) return "Student";
    return [child.student.firstName, child.student.middleName, child.student.lastName].filter(Boolean).join(" ");
}

function childOptionLabel(child) {
    const st = child.student;
    const cls = child.activeClassName ? ` • ${child.activeClassName}` : "";
    return `${st.firstName} ${st.lastName} (${st.admissionNumber}${cls})`;
}

function computeChildAcademicMetrics(child) {
    const results = child?.results || [];
    const avg = results.length > 0
        ? (results.reduce((acc, r) => acc + Number(r.totalScore || 0), 0) / results.length)
        : null;
    const att = child?.attendance || null;
    const loans = child?.library?.borrowings || [];
    const activeLoans = loans.filter((b) => b.status === "BORROWED" || b.status === "ISSUED" || b.overdue).length;
    return { results, avg, att, loans, activeLoans };
}

async function ensureOverviewLoaded(force = false) {
    if (!force && sharedState.overview) {
        return sharedState.overview;
    }
    const res = await apiRequest("/portal/parent/me");
    sharedState.overview = res.data || null;
    const children = sharedState.overview?.children || [];
    if (children.length > 0 && !children.some((c) => c.student?.id === sharedState.selectedChildId)) {
        sharedState.selectedChildId = children[0].student.id;
    }
    const school = sharedState.overview?.school;
    if (school?.logoKey && school?.id && sharedState.schoolLogoKey !== school.logoKey) {
        if (sharedState.schoolLogoUrl) URL.revokeObjectURL(sharedState.schoolLogoUrl);
        sharedState.schoolLogoUrl = await fetchAuthorizedBlobUrl(`/institutions/${encodeURIComponent(school.id)}/media/logo`);
        sharedState.schoolLogoKey = school.logoKey;
    }
    return sharedState.overview;
}

async function getChildPhotoUrl(child) {
    const st = child?.student;
    if (!st?.id || !st?.profileImageKey) return null;
    if (sharedState.studentPhotoCache.has(st.id)) {
        return sharedState.studentPhotoCache.get(st.id);
    }
    const url = await fetchAuthorizedBlobUrl(`/portal/parent/me/students/${encodeURIComponent(st.id)}/photo`);
    if (url) sharedState.studentPhotoCache.set(st.id, url);
    return url;
}

async function downloadReceiptPdf(paymentId, receiptNumber, btn, bannerFn) {
    if (!paymentId) {
        showToast("No verified payment receipt available yet.", "info");
        return;
    }
    const orig = btn ? btn.textContent : "";
    if (btn) {
        btn.disabled = true;
        btn.textContent = "⏳ Downloading...";
    }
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
        if (bannerFn) bannerFn("success", `Official receipt ${receiptNumber || ""} downloaded.`);
        showToast("Official fee receipt PDF downloaded!", "success");
    } catch (err) {
        if (bannerFn) bannerFn("error", `Failed to download receipt PDF: ${err.message}`);
        showToast(err.message, "error");
    } finally {
        if (btn) {
            btn.disabled = false;
            btn.textContent = orig;
        }
    }
}

async function downloadChildReportCardPdf(child, enrollmentId, academicPeriodId, btn, bannerFn) {
    if (!child?.student?.id) {
        showToast("Select a linked student first.", "info");
        return;
    }
    const orig = btn ? btn.textContent : "";
    if (btn) {
        btn.disabled = true;
        btn.textContent = "⏳ Generating PDF...";
    }
    try {
        const params = new URLSearchParams();
        if (enrollmentId) params.set("enrollmentId", enrollmentId);
        if (academicPeriodId) params.set("academicPeriodId", academicPeriodId);
        const query = params.toString() ? `?${params.toString()}` : "";
        const blob = await apiRequest(
            `/portal/parent/me/children/${encodeURIComponent(child.student.id)}/report-card/pdf${query}`,
            { headers: { Accept: "application/pdf, application/json" } }
        );
        if (!(blob instanceof Blob) || blob.size === 0) {
            throw new Error("Server returned an empty report card PDF.");
        }
        const url = URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = `report-card-${child.student.admissionNumber || child.student.id}.pdf`;
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(url), 60000);
        if (bannerFn) bannerFn("success", `Official Report Card PDF downloaded for ${childDisplayName(child)}.`);
        showToast("Official Report Card PDF downloaded!", "success");
    } catch (err) {
        if (bannerFn) bannerFn("error", `Failed to download report card PDF: ${err.message}`);
        showToast(err.message, "error");
    } finally {
        if (btn) {
            btn.disabled = false;
            btn.textContent = orig;
        }
    }
}

function loadNoticePrefs() {
    try {
        const raw = localStorage.getItem(PREFS_STORAGE_KEY);
        if (raw) return JSON.parse(raw);
    } catch {
        // Use defaults
    }
    return { sms: true, email: true, push: true, results: true };
}

function saveNoticePrefs(prefs) {
    try {
        localStorage.setItem(PREFS_STORAGE_KEY, JSON.stringify(prefs));
    } catch {
        // Non-fatal
    }
}

function mapUiMethodToBackend(uiMethod, rawRef) {
    const cleanRef = (rawRef || "").trim();
    if (uiMethod === "MTN_MOMO") {
        return { paymentMethod: "MOBILE_MONEY", providerReference: cleanRef ? `MTN-${cleanRef}` : "MTN-MOMO" };
    }
    if (uiMethod === "AIRTEL_MONEY") {
        return { paymentMethod: "MOBILE_MONEY", providerReference: cleanRef ? `AIRTEL-${cleanRef}` : "AIRTEL-MONEY" };
    }
    return { paymentMethod: uiMethod || "MOBILE_MONEY", providerReference: cleanRef || null };
}

/**
 * Full 8-Screen Parent Portal matching designs/mockups/mockup-40.jpg through mockup-47.jpg.
 * Live endpoints strictly scoped to the authenticated PARENT JWT:
 *  - GET  /api/v1/portal/parent/me
 *  - GET  /api/v1/portal/parent/me/students/{studentId}/photo
 *  - POST /api/v1/portal/parent/me/payments
 *  - GET  /api/v1/portal/parent/me/finance/payments/{paymentId}/receipt/pdf
 *  - GET  /api/v1/notifications
 *  - GET / POST /api/v1/support/tickets
 *  - GET / POST / DELETE /api/v1/auth/me/photo (via selfAvatarCard.js)
 */
export async function renderParentPortal(section = "dashboard", onNavigate = null, focusProfile = false) {
    const user = authStore.getUser();
    const school = user?.institution || { name: "Registered School" };

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>👥 Parent Portal — ${escapeHtml(school.name)}</h2>
                        <p>Monitor your children's academic progress, attendance, UGX fees, receipts, library loans, and school notices.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="portal-alert warning" role="alert">
                            Sign in with a live Parent account connected to the Spring Boot backend to access your linked children, UGX fee payments, and official PDF receipts.
                        </div>
                    </div>
                </div>
            `
        };
    }

    const titles = {
        dashboard:  { icon: "👥", title: "Parent Portal — Child Overview & Fee Payment", sub: "Quick child summary, recent results, and instant UGX school fee payments." },
        children:   { icon: "👨‍👩‍👧‍👦", title: "My Children — Linked Student Profiles", sub: "View all children linked to your guardian account and manage your parent profile picture." },
        results:    { icon: "📋", title: "Results & Report Cards — Academic Performance", sub: "Inspect term subject scores, performance summary, and official school report cards." },
        attendance: { icon: "📅", title: "Attendance — Child Attendance Tracking & History", sub: "Review daily roll-call status, term attendance rate, and teacher remarks." },
        finance:    { icon: "💰", title: "Fees & Payments — UGX Fee Ledger & Mobile Money", sub: "Pay full or partial UGX invoices with idempotency protection and download official PDF receipts." },
        library:    { icon: "📖", title: "Library Loans — Child Borrowed Books & Reading Activity", sub: "Track active borrowed books, return history, and any overdue library fines." },
        notices:    { icon: "📢", title: "School Notices — Official Announcements & Circulars", sub: "Read official announcements from your school and manage notification preferences." },
        support:    { icon: "❓", title: "Help & Support — Guardian Assistance & Inquiries", sub: "Submit inquiries to your school administration and track ticket replies." }
    };
    const meta = titles[section] || titles.dashboard;

    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>${meta.icon} ${escapeHtml(meta.title)}</h2>
                    <p>${escapeHtml(meta.sub)}</p>
                </div>
                <button type="button" class="btn btn-ghost" id="pp-refresh-btn">🔄 Refresh</button>
            </section>
            <div id="pp-banner-area"></div>
            <div id="pp-workspace">
                <div class="glass-card"><div class="card-body"><div class="empty-state">Loading Parent Portal data...</div></div></div>
            </div>
        `,
        bind: (root) => bindParentScreen(root, section, onNavigate, focusProfile)
    };
}

function bindParentScreen(root, section, onNavigate, focusProfile) {
    const refreshBtn = root.querySelector("#pp-refresh-btn");
    const bannerArea = root.querySelector("#pp-banner-area");
    const workspace = root.querySelector("#pp-workspace");

    const go = (targetRoute) => {
        if (typeof onNavigate === "function") {
            onNavigate(targetRoute);
        }
    };

    function showBanner(type, message) {
        bannerArea.innerHTML = message
            ? `<div class="portal-alert ${escapeHtml(type)}" role="alert">${escapeHtml(message)}</div>`
            : "";
    }

    function childSelectorOptions(selectedId) {
        const children = sharedState.overview?.children || [];
        return children.map((c) => `
            <option value="${escapeHtml(c.student.id)}" ${c.student.id === selectedId ? "selected" : ""}>
                ${escapeHtml(childOptionLabel(c))}
            </option>
        `).join("");
    }

    async function renderChildPortraitHtml(child, sizeClass = "pp-child-portrait") {
        const st = child.student;
        const photoUrl = await getChildPhotoUrl(child);
        const initials = getInitials(st.firstName, st.lastName, "ST");
        if (photoUrl) {
            return `<img src="${photoUrl}" alt="${escapeHtml(childDisplayName(child))}" class="${sizeClass}">`;
        }
        return `<span class="${sizeClass === "stu-avatar" ? "stu-avatar stu-avatar-fallback" : "pp-child-portrait-fallback"}">${escapeHtml(initials)}</span>`;
    }

    function renderNoChildrenCard() {
        workspace.innerHTML = `
            <div class="glass-card">
                <div class="card-header"><h3>👨‍👩‍👧‍👦 No Linked Students Yet</h3></div>
                <div class="card-body">
                    <div class="empty-state">
                        No students are currently linked to your parent account. Please contact your School Administrator to link your child's admission number to your guardian profile.
                    </div>
                    <div class="pp-actions-row" style="justify-content:center;">
                        <button type="button" class="btn btn-primary" data-pp-go="parent-support">❓ Contact School Support</button>
                    </div>
                </div>
            </div>
        `;
        bindNavTriggers();
    }

    function bindNavTriggers() {
        workspace.querySelectorAll("[data-pp-go]").forEach((btn) => {
            btn.addEventListener("click", () => {
                if (btn.dataset.selectChild) {
                    sharedState.selectedChildId = btn.dataset.selectChild;
                }
                go(btn.dataset.ppGo);
            });
        });
    }

    function bindChildSwitcher(selectorEl) {
        if (!selectorEl) return;
        selectorEl.addEventListener("change", () => {
            sharedState.selectedChildId = selectorEl.value;
            sharedState.paymentIdempotencyKey = createIdempotencyKey();
            renderActiveScreen();
        });
    }

    // ==================== SCREEN 1: DASHBOARD (mockup-40.jpg) ====================
    async function renderDashboard() {
        const child = getSelectedChild();
        if (!child) return renderNoChildrenCard();

        const st = child.student;
        const curr = child.currencyCode || "UGX";
        const invoices = child.invoices || [];
        const payments = child.payments || [];
        const payable = invoices.filter(isPayableInvoice);
        const defaultInv = payable[0] || null;
        const latestPayment = payments[0] || null;
        const { results, avg, att, activeLoans } = computeChildAcademicMetrics(child);
        const portraitHtml = await renderChildPortraitHtml(child);

        workspace.innerHTML = `
            <div class="pp-grid-3" style="margin-bottom:18px;">
                <!-- 1. Select Child & School Info -->
                <div class="glass-card">
                    <div class="card-header"><h3>👥 1. Select Child &amp; School Info</h3></div>
                    <div class="card-body">
                        <div class="form-group" style="margin-bottom:8px;">
                            <label class="form-label" for="pp-dash-child-sel">Select Linked Child</label>
                            <select id="pp-dash-child-sel" class="form-control">${childSelectorOptions(st.id)}</select>
                        </div>
                        <div class="pp-child-identity-box">
                            ${portraitHtml}
                            <div class="pp-child-meta-list">
                                <div><strong>Parent:</strong> ${escapeHtml(sharedState.overview?.parentName || "-")}</div>
                                <div><strong>Admission No:</strong> ${escapeHtml(st.admissionNumber)}</div>
                                <div><strong>Class:</strong> ${escapeHtml(child.activeClassName || "Not enrolled")}</div>
                                <div><strong>Status:</strong> <span class="badge badge-success">${escapeHtml(st.status || "Active")}</span></div>
                            </div>
                        </div>
                    </div>
                </div>

                <!-- 2. Academic & Attendance Summary -->
                <div class="glass-card">
                    <div class="card-header"><h3>🎓 2. Academic &amp; Attendance Summary</h3></div>
                    <div class="card-body">
                        <div class="pp-mini-kpi-grid">
                            <div class="pp-mini-kpi">
                                <div class="pp-mini-kpi-label">Term Average</div>
                                <div class="pp-mini-kpi-val green">${avg != null ? `${avg.toFixed(1)}%` : "Pending"}</div>
                            </div>
                            <div class="pp-mini-kpi">
                                <div class="pp-mini-kpi-label">Attendance Rate</div>
                                <div class="pp-mini-kpi-val green">${att ? `${Number(att.attendancePercentage || 0).toFixed(1)}%` : "Tracked"}</div>
                            </div>
                            <div class="pp-mini-kpi">
                                <div class="pp-mini-kpi-label">Balance Due</div>
                                <div class="pp-mini-kpi-val ${Number(child.totalBalance) > 0 ? "red" : "green"}">${escapeHtml(formatUgx(child.totalBalance, curr))}</div>
                            </div>
                            <div class="pp-mini-kpi">
                                <div class="pp-mini-kpi-label">Borrowed Books</div>
                                <div class="pp-mini-kpi-val">${activeLoans} Book${activeLoans === 1 ? "" : "s"}</div>
                            </div>
                        </div>
                        <div class="pp-highlight-strip">
                            ✓ ${escapeHtml(sharedState.overview?.school?.name || "Registered School")} • ${invoices.length} Invoice${invoices.length === 1 ? "" : "s"} &bull; ${payments.length} Verified Receipt${payments.length === 1 ? "" : "s"}
                        </div>
                    </div>
                </div>

                <!-- 3. Quick Fee Payment (UGX) -->
                <div class="glass-card">
                    <div class="card-header"><h3>💳 3. Quick Fee Payment (UGX)</h3></div>
                    <div class="card-body">
                        <div id="pp-quick-pay-msg"></div>
                        <form id="pp-quick-pay-form" autocomplete="off">
                            <div class="form-group">
                                <label class="form-label" for="pp-qp-inv">Fee Category / Invoice</label>
                                <select id="pp-qp-inv" class="form-control" ${payable.length === 0 ? "disabled" : ""}>
                                    ${payable.length === 0
                                        ? `<option value="">All invoices fully settled ✓</option>`
                                        : payable.map((inv) => `<option value="${escapeHtml(inv.id)}">${escapeHtml(inv.feeCategory)} — ${escapeHtml(formatUgx(inv.balance, inv.currencyCode))}</option>`).join("")}
                                </select>
                            </div>
                            <div class="pp-method-radios">
                                <label class="pp-method-radio"><input type="radio" name="ppQpMethod" value="MOBILE_MONEY" checked> Mobile Money</label>
                                <label class="pp-method-radio"><input type="radio" name="ppQpMethod" value="BANK_TRANSFER"> Bank Transfer</label>
                                <label class="pp-method-radio"><input type="radio" name="ppQpMethod" value="ONLINE"> Online</label>
                                <label class="pp-method-radio"><input type="radio" name="ppQpMethod" value="CASH"> Cash</label>
                            </div>
                            <div class="form-grid" style="gap:10px;">
                                <div class="form-group" style="margin-bottom:8px;">
                                    <label class="form-label" for="pp-qp-amt">Amount Paid (UGX)</label>
                                    <input id="pp-qp-amt" type="number" min="1" step="any" class="form-control" value="${defaultInv ? escapeHtml(String(defaultInv.balance)) : ""}" placeholder="UGX amount" ${payable.length === 0 ? "disabled" : ""}>
                                </div>
                                <div class="form-group" style="margin-bottom:8px;">
                                    <label class="form-label" for="pp-qp-ref">Phone / Ref</label>
                                    <input id="pp-qp-ref" type="text" maxlength="120" class="form-control" placeholder="077xxxxxxx / Ref" ${payable.length === 0 ? "disabled" : ""}>
                                </div>
                            </div>
                            <button type="submit" id="pp-qp-submit" class="btn btn-success btn-block" ${payable.length === 0 ? "disabled" : ""}>
                                💳 ${payable.length === 0 ? "All Fees Settled" : "Pay Now (UGX)"}
                            </button>
                        </form>
                    </div>
                </div>
            </div>

            <div class="pp-grid-2">
                <!-- 4. Recent Subject Results & Report Card -->
                <div class="glass-card">
                    <div class="card-header"><h3>📊 4. Recent Subject Results &amp; Report Card</h3></div>
                    <div class="card-body">
                        ${results.length === 0
                            ? `<div class="empty-state">Published term results for ${escapeHtml(childDisplayName(child))} will appear here once finalized by the school.</div>`
                            : `<div class="table-wrap"><table class="data-table"><thead><tr><th>Subject</th><th>Total</th><th>Grade</th><th>Remarks</th></tr></thead><tbody>
                                ${results.slice(0, 5).map((r) => `
                                    <tr>
                                        <td><strong>${escapeHtml(r.subjectName)}</strong></td>
                                        <td><strong>${escapeHtml(String(r.totalScore ?? "-"))}</strong></td>
                                        <td><span class="badge badge-success">${escapeHtml(r.gradeLabel || "-")}</span></td>
                                        <td>${escapeHtml(r.remarks || r.passStatus || "-")}</td>
                                    </tr>
                                `).join("")}
                               </tbody></table></div>`}
                        <div class="pp-actions-row">
                            <button type="button" class="btn btn-success btn-sm" data-pp-go="parent-results">📋 View Detailed Report Card</button>
                            <button type="button" class="btn btn-purple btn-sm" id="pp-dash-report-pdf">📄 Download Report Card PDF</button>
                        </div>
                    </div>
                </div>

                <!-- 5. UGX Fee Invoices & Receipts -->
                <div class="glass-card">
                    <div class="card-header"><h3>🧾 5. UGX Fee Invoices &amp; Receipts</h3></div>
                    <div class="card-body">
                        ${invoices.length === 0
                            ? `<div class="empty-state">No UGX fee invoices issued for ${escapeHtml(childDisplayName(child))} yet.</div>`
                            : `<div class="table-wrap"><table class="data-table"><thead><tr><th>Fee Description</th><th>Total Due</th><th>Amount Paid</th><th>Balance (UGX)</th><th>Status</th></tr></thead><tbody>
                                ${invoices.slice(0, 5).map((inv) => `
                                    <tr>
                                        <td><strong>${escapeHtml(inv.feeCategory)}</strong><br><small style="color:var(--text-muted);">${escapeHtml(inv.invoiceNumber)}</small></td>
                                        <td>${escapeHtml(formatUgx(inv.totalAmount, inv.currencyCode))}</td>
                                        <td>${escapeHtml(formatUgx(inv.amountPaid, inv.currencyCode))}</td>
                                        <td><strong>${escapeHtml(formatUgx(inv.balance, inv.currencyCode))}</strong></td>
                                        <td>${invoiceStatusBadge(inv)}</td>
                                    </tr>
                                `).join("")}
                                <tr style="background:#eef5ff;font-weight:800;">
                                    <td>Total Balance</td>
                                    <td>${escapeHtml(formatUgx(child.totalBilled, curr))}</td>
                                    <td>${escapeHtml(formatUgx(child.totalPaid, curr))}</td>
                                    <td>${escapeHtml(formatUgx(child.totalBalance, curr))}</td>
                                    <td><span class="badge ${Number(child.totalBalance) === 0 ? "badge-success" : "badge-warning"}">${Number(child.totalBalance) === 0 ? "Paid" : "Balance Due"}</span></td>
                                </tr>
                               </tbody></table></div>`}
                        <div class="pp-actions-row">
                            <button type="button" class="btn btn-primary btn-sm" data-pp-go="parent-finance">🧾 View Payment History</button>
                            <button type="button" class="btn btn-warning btn-sm" id="pp-dash-latest-rcpt" ${latestPayment ? "" : "disabled"}>📄 Download Latest Receipt PDF</button>
                        </div>
                    </div>
                </div>
            </div>
        `;

        bindChildSwitcher(workspace.querySelector("#pp-dash-child-sel"));
        bindNavTriggers();

        const latestBtn = workspace.querySelector("#pp-dash-latest-rcpt");
        if (latestBtn && latestPayment) {
            latestBtn.addEventListener("click", () =>
                downloadReceiptPdf(latestPayment.id, latestPayment.receiptNumber, latestBtn, showBanner)
            );
        }

        const dashReportBtn = workspace.querySelector("#pp-dash-report-pdf");
        if (dashReportBtn) {
            const activeEnr = (child.enrollments || []).find((e) => e.enrollmentStatus === "ACTIVE") || (child.enrollments || [])[0];
            dashReportBtn.addEventListener("click", () =>
                downloadChildReportCardPdf(child, activeEnr?.id || null, results[0]?.academicPeriodId || null, dashReportBtn, showBanner)
            );
        }

        const qpInv = workspace.querySelector("#pp-qp-inv");
        const qpAmt = workspace.querySelector("#pp-qp-amt");
        const qpRef = workspace.querySelector("#pp-qp-ref");
        const qpForm = workspace.querySelector("#pp-quick-pay-form");
        const qpBtn = workspace.querySelector("#pp-qp-submit");
        const qpMsg = workspace.querySelector("#pp-quick-pay-msg");

        qpInv?.addEventListener("change", () => {
            const chosen = payable.find((i) => i.id === qpInv.value);
            if (chosen) qpAmt.value = String(chosen.balance);
            sharedState.paymentIdempotencyKey = createIdempotencyKey();
        });
        qpAmt?.addEventListener("input", () => {
            sharedState.paymentIdempotencyKey = createIdempotencyKey();
        });

        qpForm?.addEventListener("submit", async (e) => {
            e.preventDefault();
            const chosen = payable.find((i) => i.id === qpInv.value);
            if (!chosen) return;
            const amount = Number(qpAmt.value);
            if (!Number.isFinite(amount) || amount < 1 || amount > Number(chosen.balance)) {
                qpMsg.innerHTML = `<div class="portal-alert error" style="margin-bottom:8px;">Enter an amount between UGX 1 and ${escapeHtml(formatUgx(chosen.balance, chosen.currencyCode))}.</div>`;
                return;
            }
            const methodVal = qpForm.querySelector("input[name='ppQpMethod']:checked")?.value || "MOBILE_MONEY";
            const { paymentMethod, providerReference } = mapUiMethodToBackend(methodVal, qpRef.value);

            qpBtn.disabled = true;
            qpBtn.textContent = "⏳ Processing...";
            qpMsg.innerHTML = "";
            try {
                const res = await apiRequest("/portal/parent/me/payments", {
                    method: "POST",
                    body: {
                        studentId: st.id,
                        invoiceId: chosen.id,
                        amount,
                        paymentMethod,
                        providerReference,
                        idempotencyKey: sharedState.paymentIdempotencyKey,
                        notes: "Quick Fee Payment via Parent Dashboard"
                    }
                });
                sharedState.paymentIdempotencyKey = createIdempotencyKey();
                await ensureOverviewLoaded(true);
                showToast(`Payment ${res.data.receiptNumber} recorded!`, "success");
                showBanner("success", `Payment confirmed (${res.data.receiptNumber}) — Paid ${formatUgx(res.data.amountPaid, res.data.currencyCode)}. Remaining balance: ${formatUgx(res.data.invoiceBalanceRemaining, res.data.currencyCode)}.`);
                await renderDashboard();
            } catch (err) {
                qpMsg.innerHTML = `<div class="portal-alert error" style="margin-bottom:8px;">${escapeHtml(err.message)}</div>`;
                showToast(err.message, "error");
                qpBtn.disabled = false;
                qpBtn.textContent = "💳 Pay Now (UGX)";
            }
        });
    }

    // ==================== SCREEN 2: MY CHILDREN (mockup-41.jpg) ====================
    async function renderMyChildren() {
        const children = sharedState.overview?.children || [];
        const selected = getSelectedChild();
        const user = authStore.getUser();

        const childCardsHtml = children.length === 0
            ? `<div class="empty-state">No students are linked to your parent account yet.</div>`
            : (await Promise.all(children.map(async (c) => {
                const st = c.student;
                const portrait = await renderChildPortraitHtml(c);
                const { avg, att } = computeChildAcademicMetrics(c);
                const hasBalance = Number(c.totalBalance || 0) > 0;
                const isSelected = c.student.id === selected?.student?.id;
                return `
                    <div class="pp-child-profile-card ${isSelected ? "selected" : ""}">
                        <div class="pp-child-profile-head">
                            <span>🎓 ${escapeHtml(childDisplayName(c))} • ${escapeHtml(c.activeClassName || "Enrolled")}</span>
                            <span class="badge badge-success">${escapeHtml(st.status || "Active")}</span>
                        </div>
                        <div class="pp-child-profile-body">
                            <div class="pp-child-profile-flex">
                                ${portrait}
                                <div class="pp-child-meta-list">
                                    <div><strong>Admission No:</strong> ${escapeHtml(st.admissionNumber)}</div>
                                    <div><strong>Class:</strong> ${escapeHtml(c.activeClassName || "Not enrolled")}</div>
                                    <div><strong>Academic Year:</strong> ${escapeHtml(c.academicYearName || "-")}</div>
                                    <div><strong>Term Average:</strong> ${avg != null ? `${avg.toFixed(1)}%` : "Awaiting publication"}</div>
                                    <div><strong>Attendance:</strong> ${att ? `${Number(att.attendancePercentage || 0).toFixed(1)}%` : "Active"}</div>
                                    <div><strong>Outstanding Fees:</strong> <strong style="color:${hasBalance ? "#c62828" : "#137333"};">${escapeHtml(formatUgx(c.totalBalance, c.currencyCode))}</strong></div>
                                </div>
                            </div>
                            <div class="pp-actions-row">
                                <button type="button" class="btn btn-primary btn-sm" data-pp-go="parent-results" data-select-child="${escapeHtml(st.id)}">📋 View Profile &amp; Results</button>
                                ${hasBalance
                                    ? `<button type="button" class="btn btn-success btn-sm" data-pp-go="parent-finance" data-select-child="${escapeHtml(st.id)}">💳 Pay Fees (${escapeHtml(formatUgx(c.totalBalance, c.currencyCode))})</button>`
                                    : `<span class="badge badge-success">✓ Fees Fully Paid</span>`}
                            </div>
                        </div>
                    </div>
                `;
            }))).join("");

        const st = selected?.student;
        workspace.innerHTML = `
            <div class="glass-card" style="margin-bottom:18px;">
                <div class="card-header">
                    <h3>👨‍👩‍👧‍👦 1. Linked Children Overview</h3>
                    <span class="badge badge-info">${children.length} Linked Child${children.length === 1 ? "" : "ren"}</span>
                </div>
                <div class="card-body">
                    <div class="pp-children-cards-grid">${childCardsHtml}</div>
                </div>
            </div>

            <div class="pp-grid-2" style="margin-bottom:18px;">
                <div class="glass-card">
                    <div class="card-header"><h3>📋 2. Selected Child Academic &amp; Guardian Details</h3></div>
                    <div class="card-body">
                        ${!st
                            ? `<div class="empty-state">Select a linked child above to inspect details.</div>`
                            : `<div class="portal-detail-grid">
                                <div><strong>Guardian Name:</strong> ${escapeHtml(sharedState.overview?.parentName || "-")} (${escapeHtml(selected.relationship || "GUARDIAN")})</div>
                                <div><strong>Guardian Email:</strong> ${escapeHtml(sharedState.overview?.parentEmail || user?.email || "-")}</div>
                                <div><strong>Student Name:</strong> ${escapeHtml(childDisplayName(selected))}</div>
                                <div><strong>Admission Date:</strong> ${escapeHtml(formatDate(st.admissionDate))}</div>
                                <div><strong>Class / Roll No:</strong> ${escapeHtml(selected.activeClassName || "-")} ${selected.rollNumber ? `(#${escapeHtml(selected.rollNumber)})` : ""}</div>
                                <div><strong>Primary Contact:</strong> ${escapeHtml(st.guardianPhone || st.phoneNumber || "-")}</div>
                                <div><strong>Home Address:</strong> ${escapeHtml(st.address || "-")}</div>
                                <div><strong>School:</strong> ${escapeHtml(sharedState.overview?.school?.name || "-")}</div>
                            </div>`}
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header"><h3>⚡ 3. Quick Actions &amp; Requests</h3></div>
                    <div class="card-body pp-stack" style="gap:10px;">
                        <button type="button" class="btn btn-primary btn-block" data-pp-go="parent-attendance">📅 View Child Attendance Register</button>
                        <button type="button" class="btn btn-success btn-block" data-pp-go="parent-results">📋 View Term Report Cards</button>
                        <button type="button" class="btn btn-purple btn-block" data-pp-go="parent-finance">💰 Pay School Fees &amp; Download Receipts</button>
                        <button type="button" class="btn btn-warning btn-block" data-pp-go="parent-support">❓ Request Leave / Contact School Admin</button>
                    </div>
                </div>
            </div>

            <!-- Parent Own Profile Picture Upload (selfAvatarCard.js -> /api/v1/auth/me/photo) -->
            <div id="pp-self-avatar-host"></div>

            <!-- Parent Own Change Password Card (changePasswordCard.js -> /api/v1/auth/change-password) -->
            ${renderChangePasswordCard()}
        `;

        bindNavTriggers();
        bindChangePasswordForm(workspace);

        const avatarHost = workspace.querySelector("#pp-self-avatar-host");
        await mountSelfAvatarCard(avatarHost, {
            displayName: sharedState.overview?.parentName || `${user?.firstName || ""} ${user?.lastName || ""}`.trim(),
            initials: getInitials(user?.firstName, user?.lastName, "PR")
        });

        if (focusProfile) {
            avatarHost?.scrollIntoView({ behavior: "smooth", block: "start" });
        }
    }

    // ==================== SCREEN 3: RESULTS & REPORT CARDS (mockup-42.jpg) ====================
    async function renderResults() {
        const child = getSelectedChild();
        if (!child) return renderNoChildrenCard();

        const st = child.student;
        const school = sharedState.overview?.school || {};
        const { results, avg } = computeChildAcademicMetrics(child);
        const totalScoreSum = results.reduce((acc, r) => acc + Number(r.totalScore || 0), 0);
        const maxPossible = results.length * 100;
        const miniAvatar = await renderChildPortraitHtml(child, "stu-avatar");

        workspace.innerHTML = `
            <div class="pp-grid-sidebar">
                <div class="pp-stack">
                    <div class="glass-card">
                        <div class="card-header"><h3>👥 1. Child &amp; Term Filter</h3></div>
                        <div class="card-body">
                            <div class="form-group">
                                <label class="form-label" for="pp-res-child">Select Child *</label>
                                <select id="pp-res-child" class="form-control">${childSelectorOptions(st.id)}</select>
                            </div>
                            <div class="pp-mini-child-strip">
                                ${miniAvatar}
                                <div>
                                    <strong style="color:var(--royal-blue-900);">${escapeHtml(childDisplayName(child))}</strong>
                                    <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(st.admissionNumber)} • ${escapeHtml(child.activeClassName || "Enrolled")}</div>
                                </div>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="pp-res-year">Academic Year</label>
                                <input id="pp-res-year" class="form-control" value="${escapeHtml(child.academicYearName || "2026 – 2027")}" readonly>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="pp-res-period">Academic Term / Period</label>
                                <select id="pp-res-period" class="form-control">
                                    <option value="">All Terms (Latest Published)</option>
                                    ${(child.academicPeriods || []).map((p) => `<option value="${escapeHtml(p.id)}">${escapeHtml(p.periodName)}</option>`).join("")}
                                </select>
                            </div>
                            <button type="button" id="pp-res-refresh" class="btn btn-primary btn-block">🔍 Refresh Preview</button>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>📈 2. Academic Performance Summary</h3></div>
                        <div class="card-body">
                            <div class="pp-mini-kpi-grid">
                                <div class="pp-mini-kpi">
                                    <div class="pp-mini-kpi-label">Average Mark</div>
                                    <div class="pp-mini-kpi-val green">${avg != null ? `${avg.toFixed(1)}%` : "-"}</div>
                                </div>
                                <div class="pp-mini-kpi">
                                    <div class="pp-mini-kpi-label">Subjects Graded</div>
                                    <div class="pp-mini-kpi-val">${results.length}</div>
                                </div>
                                <div class="pp-mini-kpi">
                                    <div class="pp-mini-kpi-label">Total Marks</div>
                                    <div class="pp-mini-kpi-val">${results.length > 0 ? `${totalScoreSum.toFixed(0)} / ${maxPossible}` : "-"}</div>
                                </div>
                                <div class="pp-mini-kpi">
                                    <div class="pp-mini-kpi-label">Class</div>
                                    <div class="pp-mini-kpi-val">${escapeHtml(child.activeClassName || "-")}</div>
                                </div>
                            </div>
                            <div class="pp-highlight-strip">
                                ✓ Official academic data scoped strictly to ${escapeHtml(childDisplayName(child))}.
                            </div>
                        </div>
                    </div>
                </div>

                <div class="pp-stack">
                    <div class="glass-card">
                        <div class="card-header"><h3>📄 3. Official Student Report Card Preview</h3></div>
                        <div class="card-body">
                            <div class="pp-report-paper" id="pp-report-sheet">
                                <div class="pp-report-top">
                                    <img src="${APP_CONFIG.BRAND_LOGO_PATH}" alt="STAR PLATFORM Logo" class="pp-report-logo">
                                    <div class="pp-report-center">
                                        <h4>${escapeHtml(school.name || "Registered School")}</h4>
                                        <div style="font-size:0.84rem;font-weight:700;color:var(--royal-blue-700);">${escapeHtml([school.district, school.countryCode === "UG" ? "Uganda" : school.countryCode].filter(Boolean).join(", "))}</div>
                                        ${school.motto ? `<div style="font-size:0.82rem;font-style:italic;font-weight:700;color:#d32f2f;margin-top:2px;">"${escapeHtml(school.motto)}"</div>` : ""}
                                    </div>
                                    ${sharedState.schoolLogoUrl
                                        ? `<img src="${sharedState.schoolLogoUrl}" alt="School Crest" class="pp-report-logo">`
                                        : `<div class="school-crest-badge">${escapeHtml((school.code || "SC").slice(0, 3))}</div>`}
                                </div>

                                <div style="text-align:center;font-weight:900;color:var(--royal-blue-900);margin-bottom:10px;font-size:0.95rem;">
                                    STUDENT REPORT CARD — ${escapeHtml(child.academicYearName || "CURRENT ACADEMIC YEAR")}
                                </div>

                                <div class="pp-report-meta-grid">
                                    <div><strong>Student Name:</strong> ${escapeHtml(childDisplayName(child))}</div>
                                    <div><strong>Admission No:</strong> ${escapeHtml(st.admissionNumber)}</div>
                                    <div><strong>Class:</strong> ${escapeHtml(child.activeClassName || "-")}</div>
                                    <div><strong>Roll No:</strong> ${escapeHtml(child.rollNumber || "-")}</div>
                                </div>

                                ${results.length === 0
                                    ? `<div class="empty-state">No published subject results are available yet for this term. Once your school publishes term grades, the complete subject breakdown will appear automatically here.</div>`
                                    : `<div class="table-wrap"><table class="data-table"><thead><tr><th>Subject</th><th>Score</th><th>Grade</th><th>Status</th><th>Remarks</th></tr></thead><tbody>
                                        ${results.map((r) => `
                                            <tr>
                                                <td><strong>${escapeHtml(r.subjectName)}</strong></td>
                                                <td><strong>${escapeHtml(String(r.totalScore ?? "-"))}</strong></td>
                                                <td><span class="badge badge-success">${escapeHtml(r.gradeLabel || "-")}</span></td>
                                                <td>${escapeHtml(r.passStatus || r.status || "-")}</td>
                                                <td>${escapeHtml(r.remarks || "-")}</td>
                                            </tr>
                                        `).join("")}
                                       </tbody></table></div>`}
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>ℹ️ 4. Actions</h3></div>
                        <div class="card-body">
                            <div class="pp-actions-row" style="margin-top:0;">
                                <button type="button" class="btn btn-purple" id="pp-res-dl-pdf">📄 Download Report Card PDF</button>
                                <button type="button" class="btn btn-primary" id="pp-res-print">🖨️ Print Report Card</button>
                                <button type="button" class="btn btn-warning" data-pp-go="parent-attendance">📅 View Attendance History</button>
                                <button type="button" class="btn btn-success" data-pp-go="parent-finance">💰 View UGX Fees &amp; Receipts</button>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        `;

        bindChildSwitcher(workspace.querySelector("#pp-res-child"));
        bindNavTriggers();
        workspace.querySelector("#pp-res-refresh")?.addEventListener("click", () => loadAndRender(true));
        workspace.querySelector("#pp-res-print")?.addEventListener("click", () => window.print());

        const periodSel = workspace.querySelector("#pp-res-period");
        const dlPdfBtn = workspace.querySelector("#pp-res-dl-pdf");
        if (dlPdfBtn) {
            const activeEnr = (child.enrollments || []).find((e) => e.enrollmentStatus === "ACTIVE") || (child.enrollments || [])[0];
            dlPdfBtn.addEventListener("click", () =>
                downloadChildReportCardPdf(child, activeEnr?.id || null, periodSel?.value || results[0]?.academicPeriodId || null, dlPdfBtn, showBanner)
            );
        }
    }

    // ==================== SCREEN 4: ATTENDANCE (mockup-43.jpg) ====================
    async function renderAttendance() {
        const child = getSelectedChild();
        if (!child) return renderNoChildrenCard();

        const st = child.student;
        const { att } = computeChildAcademicMetrics(child);
        const records = att?.records || [];
        const pct = Number(att?.attendancePercentage ?? 0);
        const miniAvatar = await renderChildPortraitHtml(child, "stu-avatar");

        workspace.innerHTML = `
            <div class="pp-grid-sidebar">
                <div class="pp-stack">
                    <div class="glass-card">
                        <div class="card-header"><h3>👥 1. Child &amp; Status Filter</h3></div>
                        <div class="card-body">
                            <div class="form-group">
                                <label class="form-label" for="pp-att-child">Select Child *</label>
                                <select id="pp-att-child" class="form-control">${childSelectorOptions(st.id)}</select>
                            </div>
                            <div class="pp-mini-child-strip">
                                ${miniAvatar}
                                <div>
                                    <strong style="color:var(--royal-blue-900);">${escapeHtml(childDisplayName(child))}</strong>
                                    <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(st.admissionNumber)} • ${escapeHtml(child.activeClassName || "Enrolled")}</div>
                                </div>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="pp-att-status">Status Filter</label>
                                <select id="pp-att-status" class="form-control">
                                    <option value="">All Statuses</option>
                                    <option value="PRESENT">Present</option>
                                    <option value="LATE">Late</option>
                                    <option value="ABSENT">Absent</option>
                                    <option value="EXCUSED">Excused</option>
                                </select>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>📅 2. Term Attendance Summary</h3></div>
                        <div class="card-body">
                            <div class="pp-mini-kpi-grid-3">
                                <div class="pp-mini-kpi"><div class="pp-mini-kpi-label">Overall Rate</div><div class="pp-mini-kpi-val green">${att ? `${pct.toFixed(1)}%` : "-"}</div></div>
                                <div class="pp-mini-kpi"><div class="pp-mini-kpi-label">Sessions</div><div class="pp-mini-kpi-val">${att?.totalSessions ?? 0}</div></div>
                                <div class="pp-mini-kpi"><div class="pp-mini-kpi-label">Present</div><div class="pp-mini-kpi-val green">${att?.presentCount ?? 0}</div></div>
                                <div class="pp-mini-kpi"><div class="pp-mini-kpi-label">Late</div><div class="pp-mini-kpi-val amber">${att?.lateCount ?? 0}</div></div>
                                <div class="pp-mini-kpi"><div class="pp-mini-kpi-label">Absent</div><div class="pp-mini-kpi-val red">${att?.absentCount ?? 0}</div></div>
                                <div class="pp-mini-kpi"><div class="pp-mini-kpi-label">Excused</div><div class="pp-mini-kpi-val">${att?.excusedCount ?? 0}</div></div>
                            </div>
                            <div class="pp-progress-track"><div class="pp-progress-fill" style="width:${Math.min(100, Math.max(0, pct))}%;"></div></div>
                            <div class="pp-highlight-strip">
                                ✓ Attendance tracking synced from ${escapeHtml(sharedState.overview?.school?.name || "your school")} roll-call sessions.
                            </div>
                        </div>
                    </div>
                </div>

                <div class="pp-stack">
                    <div class="glass-card">
                        <div class="card-header"><h3>📋 3. Daily Attendance Register History</h3></div>
                        <div class="card-body" id="pp-att-table-host"></div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>⚡ 4. Quick Actions</h3></div>
                        <div class="card-body">
                            <div class="pp-actions-row" style="margin-top:0;">
                                <button type="button" class="btn btn-purple" id="pp-att-print">🖨️ Print Attendance Summary</button>
                                <button type="button" class="btn btn-success" data-pp-go="parent-support">📅 Request Excused Absence</button>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        `;

        const tableHost = workspace.querySelector("#pp-att-table-host");
        const statusSel = workspace.querySelector("#pp-att-status");

        function drawAttendanceTable() {
            const filter = statusSel.value;
            const visible = filter ? records.filter((r) => (r.status || "").toUpperCase() === filter) : records;
            if (visible.length === 0) {
                tableHost.innerHTML = `<div class="empty-state">No attendance roll-call entries recorded yet for ${escapeHtml(childDisplayName(child))}${filter ? ` matching "${escapeHtml(filter)}"` : ""}.</div>`;
                return;
            }
            tableHost.innerHTML = `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead><tr><th>Date</th><th>Session</th><th>Class</th><th>Status</th><th>Teacher Remarks</th></tr></thead>
                        <tbody>
                            ${visible.map((r) => {
                                const upper = (r.status || "").toUpperCase();
                                const badgeCls = upper === "PRESENT" ? "badge-success" : upper === "LATE" ? "badge-warning" : upper === "EXCUSED" ? "badge-info" : "badge-danger";
                                return `
                                    <tr>
                                        <td><strong>${escapeHtml(formatDate(r.sessionDate))}</strong></td>
                                        <td>${escapeHtml(r.sessionType || "Roll Call")}</td>
                                        <td>${escapeHtml(r.className || child.activeClassName || "-")}</td>
                                        <td><span class="badge ${badgeCls}">${escapeHtml(r.status || "-")}</span></td>
                                        <td>${escapeHtml(r.remarks || "-")}</td>
                                    </tr>
                                `;
                            }).join("")}
                        </tbody>
                    </table>
                </div>
            `;
        }

        drawAttendanceTable();
        statusSel.addEventListener("change", drawAttendanceTable);
        bindChildSwitcher(workspace.querySelector("#pp-att-child"));
        bindNavTriggers();
        workspace.querySelector("#pp-att-print")?.addEventListener("click", () => window.print());
    }

    // ==================== SCREEN 5: FEES & PAYMENTS (mockup-44.jpg) ====================
    async function renderFinance() {
        const child = getSelectedChild();
        if (!child) return renderNoChildrenCard();

        const st = child.student;
        const curr = child.currencyCode || "UGX";
        const invoices = child.invoices || [];
        const payments = child.payments || [];
        const payable = invoices.filter(isPayableInvoice);
        const defaultInv = payable[0] || null;
        const miniAvatar = await renderChildPortraitHtml(child, "stu-avatar");

        workspace.innerHTML = `
            <div class="pp-grid-sidebar">
                <div class="pp-stack">
                    <!-- 1. Child & Fee Selection -->
                    <div class="glass-card">
                        <div class="card-header"><h3>👥 1. Child &amp; Fee Selection</h3></div>
                        <div class="card-body">
                            <div class="form-group">
                                <label class="form-label" for="pp-fin-child">Select Child *</label>
                                <select id="pp-fin-child" class="form-control">${childSelectorOptions(st.id)}</select>
                            </div>
                            <div class="pp-mini-child-strip">
                                ${miniAvatar}
                                <div>
                                    <strong style="color:var(--royal-blue-900);">${escapeHtml(childDisplayName(child))}</strong>
                                    <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(st.admissionNumber)} • ${escapeHtml(child.activeClassName || "Enrolled")}</div>
                                </div>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="pp-fin-invoice">Outstanding Invoice *</label>
                                <select id="pp-fin-invoice" class="form-control" ${payable.length === 0 ? "disabled" : ""}>
                                    ${payable.length === 0
                                        ? `<option value="">All invoices are settled ✓</option>`
                                        : payable.map((inv) => `<option value="${escapeHtml(inv.id)}">${escapeHtml(inv.invoiceNumber)} — ${escapeHtml(inv.feeCategory)} (Bal: ${escapeHtml(formatUgx(inv.balance, inv.currencyCode))})</option>`).join("")}
                                </select>
                            </div>
                            <div class="pp-balance-callout">
                                <span>Outstanding Balance:</span>
                                <strong>${escapeHtml(formatUgx(child.totalBalance, curr))}</strong>
                            </div>
                        </div>
                    </div>

                    <!-- 2. Pay Fees Online / Mobile Money -->
                    <div class="glass-card" id="pp-fin-pay-card">
                        <div class="card-header"><h3>💳 2. Pay Fees Online / Mobile Money</h3></div>
                        <div class="card-body">
                            <div id="pp-fin-pay-feedback"></div>
                            <form id="pp-fin-pay-form" autocomplete="off">
                                <label class="form-label">Payment Method *</label>
                                <div class="pp-method-radios">
                                    <label class="pp-method-radio"><input type="radio" name="ppFinMethod" value="MTN_MOMO" checked> MTN Mobile Money</label>
                                    <label class="pp-method-radio"><input type="radio" name="ppFinMethod" value="AIRTEL_MONEY"> Airtel Money</label>
                                    <label class="pp-method-radio"><input type="radio" name="ppFinMethod" value="BANK_TRANSFER"> Bank Transfer</label>
                                    <label class="pp-method-radio"><input type="radio" name="ppFinMethod" value="ONLINE"> Card / Online</label>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="pp-fin-phone">Phone Number / Provider Ref</label>
                                    <input id="pp-fin-phone" type="text" maxlength="120" class="form-control" placeholder="+256 772 123456 or Bank Ref" ${payable.length === 0 ? "disabled" : ""}>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="pp-fin-amount">Amount to Pay (UGX — Full or Partial) *</label>
                                    <input id="pp-fin-amount" type="number" min="1" step="any" class="form-control" value="${defaultInv ? escapeHtml(String(defaultInv.balance)) : ""}" placeholder="Enter UGX amount" ${payable.length === 0 ? "disabled" : ""}>
                                    ${payable.length > 0 ? `
                                        <div style="display:flex;gap:8px;margin-top:6px;">
                                            <button type="button" class="btn btn-outline btn-sm" id="pp-fin-full">Full Balance</button>
                                            <button type="button" class="btn btn-outline btn-sm" id="pp-fin-half">50% Partial</button>
                                        </div>` : ""}
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="pp-fin-notes">Notes (Optional)</label>
                                    <input id="pp-fin-notes" type="text" maxlength="500" class="form-control" placeholder="e.g. Term 1 tuition installment" ${payable.length === 0 ? "disabled" : ""}>
                                </div>
                                <p style="font-size:0.78rem;color:var(--text-muted);margin:0 0 10px;">Protected against duplicate submission with automatic idempotency key.</p>
                                <button type="submit" id="pp-fin-submit" class="btn btn-success btn-block" ${payable.length === 0 ? "disabled" : ""}>
                                    💳 ${defaultInv ? `Pay Now (${escapeHtml(formatUgx(defaultInv.balance, defaultInv.currencyCode))})` : "All Invoices Settled"}
                                </button>
                                <button type="button" id="pp-fin-gateway-btn" class="btn btn-primary btn-block" style="margin-top:8px;" ${payable.length === 0 ? "disabled" : ""}>
                                    🌐 Pay via Flutterwave / Mobile Money Gateway
                                </button>
                            </form>
                        </div>
                    </div>
                </div>

                <div class="pp-stack">
                    <!-- 3. Term Fee Breakdown & Invoices (UGX) -->
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>🧾 3. Term Fee Breakdown &amp; Invoices (UGX)</h3>
                            <span class="badge badge-info">${invoices.length} invoice${invoices.length === 1 ? "" : "s"}</span>
                        </div>
                        <div class="card-body">
                            ${invoices.length === 0
                                ? `<div class="empty-state">No fee invoices issued for ${escapeHtml(childDisplayName(child))} yet.</div>`
                                : `<div class="table-wrap"><table class="data-table"><thead><tr><th>Fee Description</th><th>Total Due</th><th>Amount Paid</th><th>Balance (UGX)</th><th>Status</th><th>Action</th></tr></thead><tbody>
                                    ${invoices.map((inv) => `
                                        <tr>
                                            <td><strong>${escapeHtml(inv.feeCategory)}</strong><br><small style="color:var(--text-muted);">${escapeHtml(inv.invoiceNumber)} ${inv.dueDate ? `• Due ${escapeHtml(inv.dueDate)}` : ""}</small></td>
                                            <td>${escapeHtml(formatUgx(inv.totalAmount, inv.currencyCode))}</td>
                                            <td>${escapeHtml(formatUgx(inv.amountPaid, inv.currencyCode))}</td>
                                            <td><strong>${escapeHtml(formatUgx(inv.balance, inv.currencyCode))}</strong></td>
                                            <td>${invoiceStatusBadge(inv)}</td>
                                            <td>${isPayableInvoice(inv) ? `<button type="button" class="btn btn-success btn-sm pp-pick-inv" data-inv-id="${escapeHtml(inv.id)}">💳 Pay</button>` : `<span style="font-size:0.78rem;color:var(--text-muted);">Settled</span>`}</td>
                                        </tr>
                                    `).join("")}
                                    <tr style="background:#eef5ff;font-weight:800;">
                                        <td colspan="6">Total Due: ${escapeHtml(formatUgx(child.totalBilled, curr))} &nbsp;|&nbsp; Paid: ${escapeHtml(formatUgx(child.totalPaid, curr))} &nbsp;|&nbsp; Balance: ${escapeHtml(formatUgx(child.totalBalance, curr))}</td>
                                    </tr>
                                   </tbody></table></div>`}
                        </div>
                    </div>

                    <!-- 4. Verified Payment Receipts -->
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>📄 4. Verified Payment Receipts</h3>
                            <span class="badge badge-info">${payments.length} receipt${payments.length === 1 ? "" : "s"}</span>
                        </div>
                        <div class="card-body">
                            ${payments.length === 0
                                ? `<div class="empty-state">No fee payments recorded for ${escapeHtml(childDisplayName(child))} yet.</div>`
                                : `<div class="table-wrap"><table class="data-table"><thead><tr><th>Receipt No.</th><th>Date</th><th>Amount (UGX)</th><th>Method</th><th>Action</th></tr></thead><tbody>
                                    ${payments.map((p) => `
                                        <tr>
                                            <td><strong>${escapeHtml(p.receiptNumber)}</strong><br><small style="color:var(--text-muted);">${escapeHtml(p.invoiceNumber)} • ${escapeHtml(p.feeCategory)}</small></td>
                                            <td>${escapeHtml(formatDate(p.paymentDate))}</td>
                                            <td><strong>${escapeHtml(formatUgx(p.amountPaid, p.currencyCode))}</strong></td>
                                            <td>${escapeHtml(PAYMENT_METHOD_LABELS[p.paymentMethod] || p.paymentMethod)}</td>
                                            <td><button type="button" class="btn btn-purple btn-sm pp-dl-rcpt-btn" data-payment-id="${escapeHtml(p.id)}" data-receipt-no="${escapeHtml(p.receiptNumber)}">📄 Download PDF</button></td>
                                        </tr>
                                    `).join("")}
                                   </tbody></table></div>`}
                        </div>
                    </div>

                    <!-- 5. Quick Actions -->
                    <div class="glass-card">
                        <div class="card-header"><h3>⚡ 5. Quick Actions</h3></div>
                        <div class="card-body">
                            <div class="pp-actions-row" style="margin-top:0;">
                                <button type="button" class="btn btn-primary" id="pp-fin-print">🖨️ Print Fee Statement</button>
                                <button type="button" class="btn btn-warning" data-pp-go="parent-support">📅 Request Fee Payment Plan</button>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        `;

        bindChildSwitcher(workspace.querySelector("#pp-fin-child"));
        bindNavTriggers();

        const invSel = workspace.querySelector("#pp-fin-invoice");
        const amtInput = workspace.querySelector("#pp-fin-amount");
        const phoneInput = workspace.querySelector("#pp-fin-phone");
        const notesInput = workspace.querySelector("#pp-fin-notes");
        const submitBtn = workspace.querySelector("#pp-fin-submit");
        const feedbackEl = workspace.querySelector("#pp-fin-pay-feedback");
        const payForm = workspace.querySelector("#pp-fin-pay-form");

        const updateSubmitLabel = () => {
            const val = Number(amtInput?.value || 0);
            if (submitBtn && !submitBtn.disabled) {
                submitBtn.textContent = val > 0 ? `💳 Pay Now (${formatUgx(val, curr)})` : "💳 Pay Now (UGX)";
            }
        };

        invSel?.addEventListener("change", () => {
            const chosen = payable.find((i) => i.id === invSel.value);
            if (chosen) {
                amtInput.value = String(chosen.balance);
                sharedState.paymentIdempotencyKey = createIdempotencyKey();
                updateSubmitLabel();
            }
        });

        amtInput?.addEventListener("input", () => {
            sharedState.paymentIdempotencyKey = createIdempotencyKey();
            updateSubmitLabel();
        });

        workspace.querySelector("#pp-fin-full")?.addEventListener("click", () => {
            const chosen = payable.find((i) => i.id === invSel.value);
            if (chosen) {
                amtInput.value = String(chosen.balance);
                sharedState.paymentIdempotencyKey = createIdempotencyKey();
                updateSubmitLabel();
            }
        });

        workspace.querySelector("#pp-fin-half")?.addEventListener("click", () => {
            const chosen = payable.find((i) => i.id === invSel.value);
            if (chosen && Number(chosen.balance) >= 2) {
                amtInput.value = String(Math.floor(Number(chosen.balance) / 2));
                sharedState.paymentIdempotencyKey = createIdempotencyKey();
                updateSubmitLabel();
            }
        });

        workspace.querySelectorAll(".pp-pick-inv").forEach((btn) => {
            btn.addEventListener("click", () => {
                invSel.value = btn.dataset.invId;
                invSel.dispatchEvent(new Event("change"));
                workspace.querySelector("#pp-fin-pay-card")?.scrollIntoView({ behavior: "smooth", block: "start" });
                amtInput?.focus();
            });
        });

        workspace.querySelectorAll(".pp-dl-rcpt-btn").forEach((btn) => {
            btn.addEventListener("click", () =>
                downloadReceiptPdf(btn.dataset.paymentId, btn.dataset.receiptNo, btn, showBanner)
            );
        });

        workspace.querySelector("#pp-fin-print")?.addEventListener("click", () => window.print());

        const gwBtn = workspace.querySelector("#pp-fin-gateway-btn");
        gwBtn?.addEventListener("click", async () => {
            const chosen = payable.find((i) => i.id === invSel.value);
            if (!chosen) {
                feedbackEl.innerHTML = `<div class="portal-alert error" style="margin-bottom:10px;">Select an outstanding invoice first.</div>`;
                return;
            }
            const amount = Number(amtInput.value);
            if (!Number.isFinite(amount) || amount < 1) {
                feedbackEl.innerHTML = `<div class="portal-alert error" style="margin-bottom:10px;">Payment amount must be at least UGX 1.</div>`;
                return;
            }
            if (amount > Number(chosen.balance)) {
                feedbackEl.innerHTML = `<div class="portal-alert error" style="margin-bottom:10px;">Amount cannot exceed remaining balance of ${escapeHtml(formatUgx(chosen.balance, chosen.currencyCode))}.</div>`;
                return;
            }
            const methodRaw = payForm.querySelector("input[name='ppFinMethod']:checked")?.value || "MTN_MOMO";
            gwBtn.disabled = true;
            feedbackEl.innerHTML = "";
            try {
                await startGatewayCheckout({
                    paymentScope: "STUDENT_FEE",
                    studentId: st.id,
                    invoiceId: chosen.id,
                    amount,
                    paymentMethod: methodRaw === "ONLINE" ? "CARD" : methodRaw,
                    payerPhone: phoneInput.value.trim() || null,
                    notes: notesInput.value.trim() || null,
                    onSettled: async () => {
                        await ensureOverviewLoaded(true);
                        await renderFinance();
                    }
                });
            } catch (err) {
                feedbackEl.innerHTML = `<div class="portal-alert error" style="margin-bottom:10px;">Gateway checkout failed: ${escapeHtml(err.message)}</div>`;
                showToast(err.message, "error");
            } finally {
                gwBtn.disabled = false;
            }
        });

        payForm?.addEventListener("submit", async (e) => {
            e.preventDefault();
            const chosen = payable.find((i) => i.id === invSel.value);
            if (!chosen) {
                feedbackEl.innerHTML = `<div class="portal-alert error" style="margin-bottom:10px;">Select an outstanding invoice first.</div>`;
                return;
            }
            const amount = Number(amtInput.value);
            if (!Number.isFinite(amount) || amount < 1) {
                feedbackEl.innerHTML = `<div class="portal-alert error" style="margin-bottom:10px;">Payment amount must be at least UGX 1.</div>`;
                return;
            }
            if (amount > Number(chosen.balance)) {
                feedbackEl.innerHTML = `<div class="portal-alert error" style="margin-bottom:10px;">Amount cannot exceed remaining balance of ${escapeHtml(formatUgx(chosen.balance, chosen.currencyCode))}.</div>`;
                return;
            }
            const methodRaw = payForm.querySelector("input[name='ppFinMethod']:checked")?.value || "MTN_MOMO";
            const { paymentMethod, providerReference } = mapUiMethodToBackend(methodRaw, phoneInput.value);

            submitBtn.disabled = true;
            submitBtn.textContent = "⏳ Processing Payment...";
            feedbackEl.innerHTML = "";
            try {
                const res = await apiRequest("/portal/parent/me/payments", {
                    method: "POST",
                    body: {
                        studentId: st.id,
                        invoiceId: chosen.id,
                        amount,
                        paymentMethod,
                        providerReference,
                        idempotencyKey: sharedState.paymentIdempotencyKey,
                        notes: notesInput.value.trim() || null
                    }
                });
                const paidData = res.data;
                sharedState.paymentIdempotencyKey = createIdempotencyKey();
                await ensureOverviewLoaded(true);
                showToast(`Payment ${paidData.receiptNumber} confirmed!`, "success");
                await renderFinance();
                const newFb = workspace.querySelector("#pp-fin-pay-feedback");
                if (newFb) {
                    newFb.innerHTML = `
                        <div class="portal-alert success" role="alert" style="margin-bottom:12px;">
                            <strong>Payment Confirmed (${escapeHtml(paidData.receiptNumber)})</strong> — Paid ${escapeHtml(formatUgx(paidData.amountPaid, paidData.currencyCode))}. Balance left: <strong>${escapeHtml(formatUgx(paidData.invoiceBalanceRemaining, paidData.currencyCode))}</strong>.
                            <div style="margin-top:8px;">
                                <button type="button" class="btn btn-purple btn-sm" id="pp-fin-instant-pdf">📄 Download Official Receipt PDF</button>
                            </div>
                        </div>`;
                    const instantBtn = newFb.querySelector("#pp-fin-instant-pdf");
                    instantBtn?.addEventListener("click", () =>
                        downloadReceiptPdf(paidData.paymentId, paidData.receiptNumber, instantBtn, showBanner)
                    );
                }
            } catch (err) {
                feedbackEl.innerHTML = `<div class="portal-alert error" style="margin-bottom:10px;">Payment failed (invoice unchanged): ${escapeHtml(err.message)}</div>`;
                showToast(err.message, "error");
                submitBtn.disabled = false;
                updateSubmitLabel();
            }
        });
    }

    // ==================== SCREEN 6: LIBRARY LOANS (mockup-45.jpg) ====================
    async function renderLibrary() {
        const child = getSelectedChild();
        if (!child) return renderNoChildrenCard();

        const st = child.student;
        const { loans, activeLoans } = computeChildAcademicMetrics(child);
        const returnedCount = loans.filter((b) => (b.status || "").toUpperCase() === "RETURNED").length;
        const overdueCount = loans.filter((b) => b.overdue).length;
        const totalFines = loans.reduce((acc, b) => acc + Number(b.fineAmount || 0), 0);
        const miniAvatar = await renderChildPortraitHtml(child, "stu-avatar");

        workspace.innerHTML = `
            <div class="pp-grid-sidebar">
                <div class="pp-stack">
                    <div class="glass-card">
                        <div class="card-header"><h3>👥 1. Child &amp; Status Filter</h3></div>
                        <div class="card-body">
                            <div class="form-group">
                                <label class="form-label" for="pp-lib-child">Select Child *</label>
                                <select id="pp-lib-child" class="form-control">${childSelectorOptions(st.id)}</select>
                            </div>
                            <div class="pp-mini-child-strip">
                                ${miniAvatar}
                                <div>
                                    <strong style="color:var(--royal-blue-900);">${escapeHtml(childDisplayName(child))}</strong>
                                    <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(st.admissionNumber)} • ${escapeHtml(child.activeClassName || "Enrolled")}</div>
                                </div>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="pp-lib-status">Loan Status</label>
                                <select id="pp-lib-status" class="form-control">
                                    <option value="">All Loans (Active &amp; Past)</option>
                                    <option value="ACTIVE">Active Loans Only</option>
                                    <option value="RETURNED">Returned Books Only</option>
                                </select>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>📖 2. Child Library Summary</h3></div>
                        <div class="card-body">
                            <div class="pp-mini-kpi-grid">
                                <div class="pp-mini-kpi"><div class="pp-mini-kpi-label">Active Loans</div><div class="pp-mini-kpi-val">${activeLoans} Book${activeLoans === 1 ? "" : "s"}</div></div>
                                <div class="pp-mini-kpi"><div class="pp-mini-kpi-label">Returned Books</div><div class="pp-mini-kpi-val green">${returnedCount} Book${returnedCount === 1 ? "" : "s"}</div></div>
                                <div class="pp-mini-kpi"><div class="pp-mini-kpi-label">Overdue Books</div><div class="pp-mini-kpi-val ${overdueCount > 0 ? "red" : "green"}">${overdueCount} Book${overdueCount === 1 ? "" : "s"}</div></div>
                                <div class="pp-mini-kpi"><div class="pp-mini-kpi-label">Library Fines</div><div class="pp-mini-kpi-val ${totalFines > 0 ? "red" : "green"}">${escapeHtml(formatUgx(totalFines, "UGX"))}</div></div>
                            </div>
                            <div class="pp-highlight-strip">
                                ${overdueCount === 0 && totalFines === 0
                                    ? "✓ Child library record is clear with zero overdue books or unpaid fines."
                                    : `⚠️ ${overdueCount} overdue book(s) — contact the school librarian to return or settle fines.`}
                            </div>
                        </div>
                    </div>
                </div>

                <div class="pp-stack">
                    <div class="glass-card">
                        <div class="card-header"><h3>📚 3. Active &amp; Past Book Loans</h3></div>
                        <div class="card-body" id="pp-lib-table-host"></div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>⚡ 4. Quick Actions</h3></div>
                        <div class="card-body">
                            <div class="pp-actions-row" style="margin-top:0;">
                                <button type="button" class="btn btn-purple" id="pp-lib-print">🖨️ Print Loan History</button>
                                <button type="button" class="btn btn-warning" data-pp-go="parent-support">⚠️ Report Lost / Damaged Book</button>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        `;

        const tableHost = workspace.querySelector("#pp-lib-table-host");
        const statusSel = workspace.querySelector("#pp-lib-status");

        function drawLoans() {
            const f = statusSel.value;
            const visible = f === "ACTIVE"
                ? loans.filter((b) => (b.status || "").toUpperCase() !== "RETURNED")
                : f === "RETURNED"
                    ? loans.filter((b) => (b.status || "").toUpperCase() === "RETURNED")
                    : loans;
            if (visible.length === 0) {
                tableHost.innerHTML = `<div class="empty-state">No library book loans recorded for ${escapeHtml(childDisplayName(child))} yet.</div>`;
                return;
            }
            tableHost.innerHTML = `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead><tr><th>Book Title</th><th>Author</th><th>Issue Date</th><th>Due Date</th><th>Return Date</th><th>Status</th><th>Fine (UGX)</th></tr></thead>
                        <tbody>
                            ${visible.map((b) => `
                                <tr>
                                    <td><strong>${escapeHtml(b.resourceTitle || b.title || "-")}</strong></td>
                                    <td>${escapeHtml(b.author || "-")}</td>
                                    <td>${escapeHtml(formatDate(b.issueDate))}</td>
                                    <td>${escapeHtml(formatDate(b.dueDate))}</td>
                                    <td>${escapeHtml(formatDate(b.returnDate))}</td>
                                    <td><span class="badge ${b.overdue ? "badge-danger" : (b.status === "RETURNED" ? "badge-success" : "badge-info")}">${escapeHtml(b.overdue ? "Overdue" : (b.status || "Active"))}</span></td>
                                    <td>${escapeHtml(formatUgx(b.fineAmount || 0, "UGX"))}</td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
        }

        drawLoans();
        statusSel.addEventListener("change", drawLoans);
        bindChildSwitcher(workspace.querySelector("#pp-lib-child"));
        bindNavTriggers();
        workspace.querySelector("#pp-lib-print")?.addEventListener("click", () => window.print());
    }

    // ==================== SCREEN 7: SCHOOL NOTICES (mockup-46.jpg) ====================
    async function renderNotices() {
        const prefs = loadNoticePrefs();
        workspace.innerHTML = `
            <div class="pp-grid-sidebar">
                <div class="pp-stack">
                    <div class="glass-card">
                        <div class="card-header"><h3>🔍 1. Filter Notices &amp; Announcements</h3></div>
                        <div class="card-body">
                            <div class="form-group">
                                <label class="form-label" for="pp-not-search">Search Circulars</label>
                                <input id="pp-not-search" type="text" class="form-control" placeholder="Search title or message...">
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="pp-not-type">Notice Type</label>
                                <select id="pp-not-type" class="form-control">
                                    <option value="">All Categories</option>
                                    <option value="ANNOUNCEMENT">Announcement</option>
                                    <option value="URGENT">Urgent</option>
                                    <option value="EVENT">Event</option>
                                    <option value="FINANCE">Finance</option>
                                </select>
                            </div>
                            <button type="button" id="pp-not-apply" class="btn btn-primary btn-block">🔍 Filter Notices</button>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>✉️ 2. Notification Preferences</h3></div>
                        <div class="card-body">
                            <label class="pp-pref-check"><input type="checkbox" id="pp-pref-sms" ${prefs.sms ? "checked" : ""}> SMS Alerts for Emergency Notices</label>
                            <label class="pp-pref-check"><input type="checkbox" id="pp-pref-email" ${prefs.email ? "checked" : ""}> Email Digests for School Circulars</label>
                            <label class="pp-pref-check"><input type="checkbox" id="pp-pref-push" ${prefs.push ? "checked" : ""}> Mobile App Push Notifications</label>
                            <label class="pp-pref-check"><input type="checkbox" id="pp-pref-results" ${prefs.results ? "checked" : ""}> Results &amp; Report Card Releases</label>
                            <div style="font-size:0.78rem;color:var(--text-muted);margin-top:10px;">
                                Notifications sent to primary guardian:<br>
                                <strong>${escapeHtml(sharedState.overview?.parentName || "-")}</strong> (${escapeHtml(sharedState.overview?.parentEmail || "-")})
                            </div>
                        </div>
                    </div>
                </div>

                <div class="pp-stack">
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>📢 3. Recent School Circulars &amp; Notices</h3>
                            <span class="badge badge-info" id="pp-not-count">Loading...</span>
                        </div>
                        <div class="card-body" id="pp-not-feed">
                            <div class="empty-state">Loading official announcements from your school...</div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>⚡ 4. Quick Actions</h3></div>
                        <div class="card-body">
                            <div class="pp-actions-row" style="margin-top:0;">
                                <button type="button" class="btn btn-purple" id="pp-not-reload">🔄 Reload Circulars</button>
                                <button type="button" class="btn btn-warning" data-pp-go="parent-support">📞 Contact School Admin Office</button>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        `;

        const feedEl = workspace.querySelector("#pp-not-feed");
        const countEl = workspace.querySelector("#pp-not-count");
        const searchEl = workspace.querySelector("#pp-not-search");
        const typeEl = workspace.querySelector("#pp-not-type");

        ["sms", "email", "push", "results"].forEach((k) => {
            workspace.querySelector(`#pp-pref-${k}`)?.addEventListener("change", () => {
                const updated = {
                    sms: workspace.querySelector("#pp-pref-sms").checked,
                    email: workspace.querySelector("#pp-pref-email").checked,
                    push: workspace.querySelector("#pp-pref-push").checked,
                    results: workspace.querySelector("#pp-pref-results").checked
                };
                saveNoticePrefs(updated);
                showToast("Notification preferences saved.", "success");
            });
        });

        function drawFeed() {
            const list = sharedState.notices || [];
            const q = searchEl.value.trim().toLowerCase();
            const typeVal = typeEl.value.toUpperCase();
            const filtered = list.filter((n) => {
                const matchesQ = !q || `${n.title || ""} ${n.message || ""}`.toLowerCase().includes(q);
                const matchesType = !typeVal || (n.notificationType || "").toUpperCase().includes(typeVal) || (n.priority || "").toUpperCase() === typeVal;
                return matchesQ && matchesType;
            });
            countEl.textContent = `${filtered.length} notice${filtered.length === 1 ? "" : "s"}`;
            if (filtered.length === 0) {
                feedEl.innerHTML = `<div class="empty-state">No official school notices match your current filter.</div>`;
                return;
            }
            feedEl.innerHTML = filtered.map((n) => {
                const pri = (n.priority || "NORMAL").toUpperCase();
                const cls = pri === "HIGH" || pri === "URGENT" ? "important" : "event";
                const badgeCls = pri === "HIGH" || pri === "URGENT" ? "badge-danger" : "badge-success";
                return `
                    <article class="pp-notice-card ${cls}">
                        <h4>${escapeHtml(n.title || "School Notice")}</h4>
                        <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin-bottom:8px;font-size:0.78rem;color:var(--text-muted);">
                            <span class="badge ${badgeCls}">${escapeHtml(n.notificationType || pri)}</span>
                            <span>📅 ${escapeHtml(formatDate(n.createdAt))}</span>
                            ${n.targetAudience ? `<span>• Audience: ${escapeHtml(n.targetAudience)}</span>` : ""}
                        </div>
                        <p style="margin:0;font-size:0.88rem;line-height:1.55;color:var(--text-primary);">${escapeHtml(n.message || "")}</p>
                    </article>
                `;
            }).join("");
        }

        async function fetchNotices() {
            try {
                const res = await apiRequest("/notifications");
                sharedState.notices = res.data || [];
                drawFeed();
            } catch (err) {
                countEl.textContent = "Error";
                feedEl.innerHTML = `<div class="portal-alert error">${escapeHtml(err.message)}</div>`;
            }
        }

        workspace.querySelector("#pp-not-apply")?.addEventListener("click", drawFeed);
        searchEl?.addEventListener("input", drawFeed);
        typeEl?.addEventListener("change", drawFeed);
        workspace.querySelector("#pp-not-reload")?.addEventListener("click", fetchNotices);
        bindNavTriggers();
        await fetchNotices();
    }

    // ==================== SCREEN 8: HELP & SUPPORT (mockup-47.jpg) ====================
    async function renderSupport() {
        const children = sharedState.overview?.children || [];
        const selected = getSelectedChild();
        const school = sharedState.overview?.school || {};

        workspace.innerHTML = `
            <div class="pp-grid-sidebar">
                <div class="pp-stack">
                    <!-- 1. Submit Support Ticket / Inquiry -->
                    <div class="glass-card">
                        <div class="card-header"><h3>📝 1. Submit Support Ticket / Inquiry</h3></div>
                        <div class="card-body">
                            <div id="pp-sup-msg"></div>
                            <form id="pp-sup-form" autocomplete="off">
                                ${children.length > 0 ? `
                                    <div class="form-group">
                                        <label class="form-label" for="pp-sup-child">Select Child</label>
                                        <select id="pp-sup-child" class="form-control">${childSelectorOptions(selected?.student?.id)}</select>
                                    </div>` : ""}
                                <div class="form-group">
                                    <label class="form-label" for="pp-sup-cat">Inquiry Category *</label>
                                    <select id="pp-sup-cat" class="form-control" required>
                                        <option value="FEES_BILLING">Fees &amp; Mobile Money Billing</option>
                                        <option value="ACADEMIC">Academic &amp; Results</option>
                                        <option value="ATTENDANCE">Attendance &amp; Leave Request</option>
                                        <option value="LIBRARY">Library Loans</option>
                                        <option value="PORTAL_ACCESS">Portal Access</option>
                                        <option value="OTHER">Other Inquiry</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="pp-sup-subj">Subject *</label>
                                    <input id="pp-sup-subj" type="text" maxlength="200" class="form-control" placeholder="e.g. Mobile Money fee payment confirmation" required>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="pp-sup-desc">Description / Details *</label>
                                    <textarea id="pp-sup-desc" rows="4" class="form-control" placeholder="Describe your inquiry clearly..." required></textarea>
                                </div>
                                <button type="submit" id="pp-sup-submit" class="btn btn-success btn-block">✈️ Submit Inquiry</button>
                            </form>
                        </div>
                    </div>

                    <!-- 2. Direct School Contacts -->
                    <div class="glass-card">
                        <div class="card-header"><h3>📞 2. Direct School Contacts</h3></div>
                        <div class="card-body">
                            <div class="pp-contact-item"><strong>🏫 School:</strong> ${escapeHtml(school.name || "Registered School")}</div>
                            <div class="pp-contact-item"><strong>📧 Official Email:</strong> ${escapeHtml(school.email || "Contact school office")}</div>
                            <div class="pp-contact-item"><strong>☎️ Phone Line:</strong> ${escapeHtml(school.phoneNumber || "Contact school reception")}</div>
                            <div class="pp-contact-item"><strong>📍 Address:</strong> ${escapeHtml([school.physicalAddress, school.district].filter(Boolean).join(", ") || "-")}</div>
                            ${school.website ? `<div class="pp-contact-item"><strong>🌐 Website:</strong> ${escapeHtml(school.website)}</div>` : ""}
                        </div>
                    </div>
                </div>

                <div class="pp-stack">
                    <!-- 3. My Support Ticket History -->
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>📋 3. My Support Ticket History</h3>
                            <span class="badge badge-info" id="pp-sup-count">Loading...</span>
                        </div>
                        <div class="card-body" id="pp-sup-table-host">
                            <div class="empty-state">Loading support ticket history...</div>
                        </div>
                    </div>

                    <!-- 4. Quick Actions & FAQs -->
                    <div class="glass-card">
                        <div class="card-header"><h3>⚡ 4. Quick Actions &amp; FAQs</h3></div>
                        <div class="card-body">
                            <div class="pp-actions-row" style="margin-top:0;">
                                <button type="button" class="btn btn-purple" id="pp-sup-reload">🔄 Refresh Tickets</button>
                                <button type="button" class="btn btn-success" data-pp-go="parent-finance">💰 Go to Fees &amp; Receipts</button>
                                <button type="button" class="btn btn-warning" data-pp-go="parent-notices">📢 View School Notices</button>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        `;

        const tableHost = workspace.querySelector("#pp-sup-table-host");
        const countEl = workspace.querySelector("#pp-sup-count");
        const formEl = workspace.querySelector("#pp-sup-form");
        const msgEl = workspace.querySelector("#pp-sup-msg");
        const submitBtn = workspace.querySelector("#pp-sup-submit");

        function drawTickets() {
            const list = sharedState.tickets || [];
            countEl.textContent = `${list.length} ticket${list.length === 1 ? "" : "s"}`;
            if (list.length === 0) {
                tableHost.innerHTML = `<div class="empty-state">You have not submitted any support inquiries yet.</div>`;
                return;
            }
            tableHost.innerHTML = `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead><tr><th>Ticket ID</th><th>Subject</th><th>Category</th><th>Date</th><th>Status</th><th>Action</th></tr></thead>
                        <tbody>
                            ${list.map((tk) => `
                                <tr>
                                    <td><strong>${escapeHtml(tk.ticketNumber || (tk.id || "").slice(0, 8))}</strong></td>
                                    <td>${escapeHtml(tk.subject || "-")}</td>
                                    <td>${escapeHtml(tk.category || "-")}</td>
                                    <td>${escapeHtml(formatDate(tk.createdAt))}</td>
                                    <td>${ticketStatusBadge(tk.status)}</td>
                                    <td><button type="button" class="btn btn-primary btn-sm pp-view-tk-btn" data-tk-id="${escapeHtml(tk.id)}">View Reply</button></td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
            tableHost.querySelectorAll(".pp-view-tk-btn").forEach((btn) => {
                btn.addEventListener("click", () => {
                    const tk = list.find((item) => item.id === btn.dataset.tkId);
                    if (!tk) return;
                    showModal({
                        type: "info",
                        title: `Ticket: ${tk.subject || "Inquiry"}`,
                        message: `${tk.description || ""}\n\nStatus: ${tk.status || "OPEN"}${tk.resolutionNotes ? `\n\nSchool Reply:\n${tk.resolutionNotes}` : "\n\nNo official reply yet — the school office is reviewing your ticket."}`,
                        confirmText: "Close"
                    });
                });
            });
        }

        async function fetchTickets() {
            try {
                const res = await apiRequest("/support/tickets");
                sharedState.tickets = res.data || [];
                drawTickets();
            } catch (err) {
                countEl.textContent = "Error";
                tableHost.innerHTML = `<div class="portal-alert error">${escapeHtml(err.message)}</div>`;
            }
        }

        formEl?.addEventListener("submit", async (e) => {
            e.preventDefault();
            const cat = workspace.querySelector("#pp-sup-cat").value;
            const subj = workspace.querySelector("#pp-sup-subj").value.trim();
            const rawDesc = workspace.querySelector("#pp-sup-desc").value.trim();
            const childSel = workspace.querySelector("#pp-sup-child");
            const childNote = childSel && childSel.selectedOptions[0]
                ? `[Child: ${childSel.selectedOptions[0].textContent.trim()}]\n`
                : "";
            if (!subj || !rawDesc) {
                msgEl.innerHTML = `<div class="portal-alert error" style="margin-bottom:8px;">Subject and description are required.</div>`;
                return;
            }
            submitBtn.disabled = true;
            submitBtn.textContent = "⏳ Submitting...";
            msgEl.innerHTML = "";
            try {
                await apiRequest("/support/tickets", {
                    method: "POST",
                    body: {
                        category: cat,
                        subject: subj,
                        description: `${childNote}${rawDesc}`,
                        priority: "NORMAL"
                    }
                });
                formEl.reset();
                msgEl.innerHTML = `<div class="portal-alert success" style="margin-bottom:8px;">Inquiry submitted to your school successfully!</div>`;
                showToast("Support inquiry submitted!", "success");
                await fetchTickets();
            } catch (err) {
                msgEl.innerHTML = `<div class="portal-alert error" style="margin-bottom:8px;">${escapeHtml(err.message)}</div>`;
                showToast(err.message, "error");
            } finally {
                submitBtn.disabled = false;
                submitBtn.textContent = "✈️ Submit Inquiry";
            }
        });

        workspace.querySelector("#pp-sup-reload")?.addEventListener("click", fetchTickets);
        bindNavTriggers();
        await fetchTickets();
    }

    async function renderActiveScreen() {
        switch (section) {
            case "children":   return renderMyChildren();
            case "results":    return renderResults();
            case "attendance": return renderAttendance();
            case "finance":    return renderFinance();
            case "library":    return renderLibrary();
            case "notices":    return renderNotices();
            case "support":    return renderSupport();
            case "dashboard":
            default:           return renderDashboard();
        }
    }

    async function loadAndRender(force = false) {
        showBanner("", "");
        refreshBtn.disabled = true;
        refreshBtn.textContent = "⏳ Loading...";
        try {
            await ensureOverviewLoaded(force);
            await renderActiveScreen();
        } catch (err) {
            showBanner("error", `Unable to load Parent Portal: ${err.message}`);
            workspace.innerHTML = `<div class="glass-card"><div class="card-body"><div class="empty-state">${escapeHtml(err.message)}</div></div></div>`;
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = "🔄 Refresh";
        }
    }

    refreshBtn.addEventListener("click", () => loadAndRender(true));
    loadAndRender(false);
}
