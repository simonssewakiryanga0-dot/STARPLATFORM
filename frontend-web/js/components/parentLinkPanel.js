import { apiRequest } from "../core/apiClient.js";
import { escapeHtml } from "./modal.js";
import { showToast } from "./toast.js";

/**
 * School Admin Panel: Provision & Link Parent / Guardian Portal Accounts to a Student.
 * Uses strictly own-school endpoints:
 *  - GET    /api/v1/students/{studentId}/parents
 *  - POST   /api/v1/students/{studentId}/parents
 *  - DELETE /api/v1/students/{studentId}/parents/{linkId}
 */
export async function mountParentLinkPanel({ container, student }) {
    if (!container || !student?.id) return;

    container.innerHTML = `
        <div class="glass-card">
            <div class="card-header">
                <h3>👨‍👩‍👧‍👦 Linked Parent / Guardian Portal Accounts</h3>
                <span class="badge badge-info" id="plp-count">Loading...</span>
            </div>
            <div class="card-body">
                <div id="plp-feedback"></div>
                <div id="plp-list" style="margin-bottom:14px;">
                    <div class="empty-state">Loading linked parent accounts...</div>
                </div>
                <form id="plp-form" class="form-grid" autocomplete="off">
                    <div class="form-group">
                        <label class="form-label" for="plp-name">Parent / Guardian Full Name <span class="req">*</span></label>
                        <input id="plp-name" class="form-control" maxlength="180" value="${escapeHtml(student.guardianName || "")}" placeholder="e.g. Grace Namono" required>
                    </div>
                    <div class="form-group">
                        <label class="form-label" for="plp-email">Parent Login Email <span class="req">*</span></label>
                        <input id="plp-email" type="email" class="form-control" maxlength="255" value="${escapeHtml(student.guardianEmail || "")}" placeholder="parent@example.com" required>
                    </div>
                    <div class="form-group">
                        <label class="form-label" for="plp-phone">Phone Number</label>
                        <input id="plp-phone" class="form-control" maxlength="30" value="${escapeHtml(student.guardianPhone || "")}" placeholder="+256 772 ...">
                    </div>
                    <div class="form-group">
                        <label class="form-label" for="plp-rel">Relationship</label>
                        <select id="plp-rel" class="form-control">
                            <option value="GUARDIAN">Guardian</option>
                            <option value="MOTHER">Mother</option>
                            <option value="FATHER">Father</option>
                            <option value="SPONSOR">Sponsor</option>
                        </select>
                    </div>
                    <div class="form-group">
                        <label class="form-label" for="plp-pwd">Temporary Password (Leave blank to auto-generate)</label>
                        <input id="plp-pwd" type="text" minlength="8" maxlength="128" class="form-control" placeholder="Min 8 chars (optional if parent already exists)">
                    </div>
                    <div class="form-group" style="justify-content:center;">
                        <label style="display:flex;align-items:center;gap:8px;font-weight:700;color:var(--royal-blue-900);margin-top:18px;cursor:pointer;">
                            <input type="checkbox" id="plp-primary" checked> Primary Guardian
                        </label>
                    </div>
                    <div class="form-actions" style="grid-column:1 / -1;margin-top:4px;">
                        <button type="submit" id="plp-submit" class="btn btn-success btn-sm">➕ Provision / Link Parent Account</button>
                    </div>
                </form>
            </div>
        </div>
    `;

    const countEl = container.querySelector("#plp-count");
    const feedbackEl = container.querySelector("#plp-feedback");
    const listEl = container.querySelector("#plp-list");
    const formEl = container.querySelector("#plp-form");
    const submitBtn = container.querySelector("#plp-submit");

    function setFeedback(type, html) {
        feedbackEl.innerHTML = html
            ? `<div class="portal-alert ${escapeHtml(type)}" role="alert" style="margin-bottom:12px;">${html}</div>`
            : "";
    }

    async function loadLinks() {
        try {
            const res = await apiRequest(`/students/${encodeURIComponent(student.id)}/parents`);
            const links = res.data || [];
            countEl.textContent = `${links.length} linked`;
            if (links.length === 0) {
                listEl.innerHTML = `<div class="empty-state">No parent portal accounts are linked to this student yet. Use the form below to create or link a parent login.</div>`;
                return;
            }
            listEl.innerHTML = `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead><tr><th>Parent Name</th><th>Login Email</th><th>Relationship</th><th>Status</th><th>Action</th></tr></thead>
                        <tbody>
                            ${links.map((l) => `
                                <tr>
                                    <td><strong>${escapeHtml(l.fullName)}</strong>${l.primaryGuardian ? ` <span class="badge badge-info">Primary</span>` : ""}</td>
                                    <td>${escapeHtml(l.email)}${l.phoneNumber ? `<br><small style="color:var(--text-muted);">${escapeHtml(l.phoneNumber)}</small>` : ""}</td>
                                    <td>${escapeHtml(l.relationship)}</td>
                                    <td><span class="badge badge-success">${escapeHtml(l.accountStatus)}</span></td>
                                    <td><button type="button" class="btn btn-danger btn-sm plp-unlink-btn" data-link-id="${escapeHtml(l.linkId)}">Unlink</button></td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
            listEl.querySelectorAll(".plp-unlink-btn").forEach((btn) => {
                btn.addEventListener("click", async () => {
                    if (!confirm("Unlink this parent account from the student? They will no longer see this student's records.")) return;
                    btn.disabled = true;
                    try {
                        await apiRequest(`/students/${encodeURIComponent(student.id)}/parents/${encodeURIComponent(btn.dataset.linkId)}`, { method: "DELETE" });
                        showToast("Parent unlinked from student.", "info");
                        await loadLinks();
                    } catch (err) {
                        setFeedback("error", escapeHtml(err.message));
                        btn.disabled = false;
                    }
                });
            });
        } catch (err) {
            countEl.textContent = "Error";
            listEl.innerHTML = `<div class="portal-alert error">${escapeHtml(err.message)}</div>`;
        }
    }

    formEl.addEventListener("submit", async (e) => {
        e.preventDefault();
        const fullName = container.querySelector("#plp-name").value.trim();
        const email = container.querySelector("#plp-email").value.trim();
        const phoneNumber = container.querySelector("#plp-phone").value.trim();
        const relationship = container.querySelector("#plp-rel").value;
        const temporaryPassword = container.querySelector("#plp-pwd").value.trim();
        const primaryGuardian = container.querySelector("#plp-primary").checked;

        if (!fullName || !email) {
            setFeedback("error", "Parent full name and email are required.");
            return;
        }
        submitBtn.disabled = true;
        submitBtn.textContent = "⏳ Linking...";
        setFeedback("", "");
        try {
            const res = await apiRequest(`/students/${encodeURIComponent(student.id)}/parents`, {
                method: "POST",
                body: {
                    fullName,
                    email,
                    phoneNumber: phoneNumber || null,
                    relationship,
                    primaryGuardian,
                    temporaryPassword: temporaryPassword || null
                }
            });
            const created = res.data;
            container.querySelector("#plp-pwd").value = "";
            if (created.newlyProvisionedAccount && created.temporaryPassword) {
                setFeedback(
                    "success",
                    `<strong>New Parent Portal Account Created!</strong><br>Email: <code>${escapeHtml(created.email)}</code> &bull; Temporary Password: <code>${escapeHtml(created.temporaryPassword)}</code><br><small>Share these credentials securely with the parent (shown once).</small>`
                );
            } else {
                setFeedback("success", `Existing parent account <strong>${escapeHtml(created.email)}</strong> linked to this student.`);
            }
            showToast("Parent account linked!", "success");
            await loadLinks();
        } catch (err) {
            setFeedback("error", escapeHtml(err.message));
            showToast(err.message, "error");
        } finally {
            submitBtn.disabled = false;
            submitBtn.textContent = "➕ Provision / Link Parent Account";
        }
    });

    await loadLinks();
}
