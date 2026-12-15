import { apiRequest } from "../core/apiClient.js";
import { escapeHtml, showModal } from "./modal.js";
import { showToast } from "./toast.js";

const TEACHER_ROLES = [
    { value: "TEACHER", label: "Teacher (Primary / Secondary)" },
    { value: "LECTURER", label: "Lecturer (College / University)" },
    { value: "INSTRUCTOR", label: "Instructor (Vocational / Technical)" }
];

function formatDateTime(iso) {
    if (!iso) return "Never signed in yet";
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

function statusBadge(status) {
    if (status === "ACTIVE") {
        return `<span class="badge badge-success">Active</span>`;
    }
    if (status === "SUSPENDED" || status === "LOCKED") {
        return `<span class="badge badge-danger">${escapeHtml(status)}</span>`;
    }
    return `<span class="badge badge-warning">${escapeHtml(status || "Unknown")}</span>`;
}

/**
 * Reusable School Admin Portal Login Account Provisioning & Lifecycle Panel.
 * Supports Teacher (/teachers/{id}/portal-account) and Student (/students/{id}/portal-account).
 * Displays one-time temporary passwords cleanly with copy-to-clipboard support.
 */
export function mountPortalAccountPanel({
    container,
    entityType,
    entityId,
    displayName,
    defaultUsername,
    defaultEmail,
    onAccountChanged
}) {
    if (!container || !entityId) return;

    const isTeacher = entityType === "teacher";
    const basePath = isTeacher
        ? `/teachers/${encodeURIComponent(entityId)}/portal-account`
        : `/students/${encodeURIComponent(entityId)}/portal-account`;
    const roleLabel = isTeacher ? "Teacher" : "Student";

    // Guard against stale async callbacks when switching profiles quickly
    const mountToken = `${entityType}:${entityId}:${Date.now()}:${Math.random()}`;
    container.dataset.portalMountToken = mountToken;

    let currentStatus = null;
    let lastCredentials = null;
    let busy = false;

    function isStillMounted() {
        return container.dataset.portalMountToken === mountToken;
    }

    function renderCredentialsBox(creds) {
        if (!creds) return "";
        return `
            <div class="portal-cred-box" role="status" aria-live="polite">
                <div class="portal-cred-header">
                    <strong>🔑 One-Time Portal Login Credentials</strong>
                    <button type="button" class="btn btn-primary btn-sm" data-pa-copy>📋 Copy Credentials</button>
                </div>
                <p class="portal-cred-warn">
                    This temporary password is shown <strong>once only</strong> and cannot be retrieved again. Share it securely with ${escapeHtml(displayName || roleLabel)}.
                </p>
                <div class="portal-cred-grid">
                    <div><span>Username / ID</span><code>${escapeHtml(creds.username)}</code></div>
                    <div><span>Login Email</span><code>${escapeHtml(creds.email)}</code></div>
                    <div><span>Temporary Password</span><code class="portal-cred-secret">${escapeHtml(creds.temporaryPassword)}</code></div>
                    <div><span>Portal Role</span><code>${escapeHtml(creds.roleName)}</code></div>
                </div>
            </div>
        `;
    }

    function render() {
        if (!isStillMounted()) return;

        if (!currentStatus) {
            container.innerHTML = `
                <div class="glass-card">
                    <div class="card-header">
                        <h3>🔐 ${escapeHtml(roleLabel)} Portal Login Account</h3>
                        <span class="badge badge-info">Loading...</span>
                    </div>
                    <div class="card-body"><div class="empty-state">Checking portal login status...</div></div>
                </div>
            `;
            return;
        }

        if (!currentStatus.linked) {
            container.innerHTML = `
                <div class="glass-card">
                    <div class="card-header">
                        <h3>🔐 ${escapeHtml(roleLabel)} Portal Login Account</h3>
                        <span class="badge badge-warning">Not Provisioned</span>
                    </div>
                    <div class="card-body">
                        <div class="portal-info-note">
                            Provision a secure portal login so <strong>${escapeHtml(displayName || roleLabel)}</strong> can sign in to the ${escapeHtml(roleLabel)} Portal using their registration number/username or email.
                        </div>
                        <form data-pa-provision-form novalidate>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label">Login Username / Code <span class="req">*</span></label>
                                    <input class="form-control" name="username" maxlength="100" required
                                        value="${escapeHtml(defaultUsername || "")}"
                                        placeholder="${isTeacher ? "e.g. KSA-TEA-002" : "e.g. KSA-2026-0005"}">
                                </div>
                                <div class="form-group">
                                    <label class="form-label">Login Email <span class="req">*</span></label>
                                    <input class="form-control" type="email" name="email" maxlength="255" required
                                        value="${escapeHtml(defaultEmail || "")}"
                                        placeholder="user@yourschool.ac.ug">
                                </div>
                                ${isTeacher ? `
                                    <div class="form-group">
                                        <label class="form-label">Portal Role</label>
                                        <select class="form-control" name="roleName">
                                            ${TEACHER_ROLES.map((r) => `<option value="${r.value}">${escapeHtml(r.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                ` : `
                                    <div class="form-group">
                                        <label class="form-label">Portal Role</label>
                                        <input class="form-control" value="STUDENT (Fixed)" disabled>
                                    </div>
                                `}
                                <div class="form-group">
                                    <label class="form-label">Temporary Password (Leave blank to auto-generate)</label>
                                    <input class="form-control" type="text" name="temporaryPassword" maxlength="128" autocomplete="off"
                                        placeholder="Auto-generates strong 12-char password if blank">
                                </div>
                            </div>
                            <button type="submit" class="btn btn-primary" data-pa-provision-btn ${busy ? "disabled" : ""}>
                                ${busy ? "⏳ Provisioning..." : `🔐 Provision ${escapeHtml(roleLabel)} Login`}
                            </button>
                        </form>
                    </div>
                </div>
            `;

            const form = container.querySelector("[data-pa-provision-form]");
            form?.addEventListener("submit", async (e) => {
                e.preventDefault();
                if (busy) return;
                const fd = new FormData(form);
                const username = String(fd.get("username") || "").trim();
                const email = String(fd.get("email") || "").trim();
                const temporaryPassword = String(fd.get("temporaryPassword") || "").trim();
                const roleName = isTeacher ? String(fd.get("roleName") || "TEACHER") : "STUDENT";

                if (!username) {
                    showToast("Please enter a login username or registration code.", "error");
                    return;
                }
                if (!email || !email.includes("@")) {
                    showToast("Please enter a valid login email address.", "error");
                    return;
                }

                busy = true;
                render();
                try {
                    const res = await apiRequest(basePath, {
                        method: "POST",
                        body: JSON.stringify({
                            username,
                            email,
                            temporaryPassword: temporaryPassword || null,
                            roleName
                        })
                    });
                    lastCredentials = res.data;
                    showToast(`${roleLabel} portal login provisioned!`, "success");
                    await refreshStatus(false);
                    if (typeof onAccountChanged === "function") {
                        onAccountChanged();
                    }
                } catch (err) {
                    showToast(err.message || "Could not provision portal account.", "error");
                } finally {
                    busy = false;
                    render();
                }
            });
            return;
        }

        const isActive = currentStatus.accountStatus === "ACTIVE" && currentStatus.membershipStatus === "ACTIVE";
        container.innerHTML = `
            <div class="glass-card">
                <div class="card-header">
                    <h3>🔐 ${escapeHtml(roleLabel)} Portal Login Account</h3>
                    <div>${statusBadge(isActive ? "ACTIVE" : "SUSPENDED")}</div>
                </div>
                <div class="card-body">
                    ${renderCredentialsBox(lastCredentials)}
                    <div class="portal-detail-grid" style="margin-bottom:var(--space-4);">
                        <div><strong>Login Username:</strong><br><code>${escapeHtml(currentStatus.username || "-")}</code></div>
                        <div><strong>Login Email:</strong><br>${escapeHtml(currentStatus.email || "-")}</div>
                        <div><strong>Assigned Role:</strong><br><span class="badge badge-info">${escapeHtml(currentStatus.roleName || roleLabel.toUpperCase())}</span></div>
                        <div><strong>Last Sign-In:</strong><br>${escapeHtml(formatDateTime(currentStatus.lastLoginAt))}</div>
                    </div>

                    <div class="portal-toolbar" style="margin-bottom:0;">
                        <div class="portal-toolbar-actions">
                            <button type="button" class="btn btn-primary btn-sm" data-pa-reset-btn ${busy ? "disabled" : ""}>
                                🔑 Reset Password &amp; Revoke Sessions
                            </button>
                            <button type="button" class="btn ${isActive ? "btn-danger" : "btn-success"} btn-sm" data-pa-status-btn ${busy ? "disabled" : ""}>
                                ${isActive ? "⏸️ Suspend Portal Access" : "▶️ Reactivate Portal Access"}
                            </button>
                        </div>
                        <span class="portal-muted">Passkeys/passwords are BCrypt-hashed &amp; tenant-scoped.</span>
                    </div>
                </div>
            </div>
        `;

        container.querySelector("[data-pa-copy]")?.addEventListener("click", async () => {
            if (!lastCredentials) return;
            const text = [
                `STAR PLATFORM — ${roleLabel} Portal Login`,
                `Username: ${lastCredentials.username}`,
                `Email: ${lastCredentials.email}`,
                `Temporary Password: ${lastCredentials.temporaryPassword}`
            ].join("\n");
            try {
                await navigator.clipboard.writeText(text);
                showToast("Login credentials copied to clipboard!", "success");
            } catch {
                showToast("Copy blocked by browser — please copy manually from the box.", "info");
            }
        });

        container.querySelector("[data-pa-reset-btn]")?.addEventListener("click", () => {
            showModal({
                type: "info",
                title: `Reset ${roleLabel} Portal Password?`,
                message: `This will generate a new strong temporary password for ${currentStatus.username} and immediately sign them out of all active devices.`,
                confirmText: "Reset Password",
                onConfirm: async () => {
                    busy = true;
                    render();
                    try {
                        const res = await apiRequest(`${basePath}/reset-password`, {
                            method: "POST",
                            body: JSON.stringify({})
                        });
                        lastCredentials = res.data;
                        showToast("Portal password reset and active sessions revoked.", "success");
                        await refreshStatus(false);
                    } catch (err) {
                        showToast(err.message || "Failed to reset password.", "error");
                    } finally {
                        busy = false;
                        render();
                    }
                }
            });
        });

        container.querySelector("[data-pa-status-btn]")?.addEventListener("click", () => {
            const targetStatus = isActive ? "SUSPENDED" : "ACTIVE";
            showModal({
                type: isActive ? "danger" : "success",
                title: isActive ? `Suspend ${roleLabel} Portal Access?` : `Reactivate ${roleLabel} Portal Access?`,
                message: isActive
                    ? `Suspending ${currentStatus.username} will revoke active sessions and prevent sign-in until reactivated.`
                    : `Reactivating ${currentStatus.username} will restore immediate access to their portal.`,
                confirmText: isActive ? "Suspend Access" : "Reactivate Access",
                onConfirm: async () => {
                    busy = true;
                    render();
                    try {
                        const res = await apiRequest(`${basePath}/status`, {
                            method: "PATCH",
                            body: JSON.stringify({ status: targetStatus })
                        });
                        currentStatus = res.data;
                        showToast(`Portal access ${targetStatus === "ACTIVE" ? "reactivated" : "suspended"}.`, "success");
                        if (typeof onAccountChanged === "function") {
                            onAccountChanged();
                        }
                    } catch (err) {
                        showToast(err.message || "Failed to update portal access status.", "error");
                    } finally {
                        busy = false;
                        render();
                    }
                }
            });
        });
    }

    async function refreshStatus(clearCreds = true) {
        if (clearCreds) lastCredentials = null;
        try {
            const res = await apiRequest(basePath);
            if (!isStillMounted()) return;
            currentStatus = res.data || { linked: false };
            render();
        } catch (err) {
            if (!isStillMounted()) return;
            container.innerHTML = `
                <div class="glass-card">
                    <div class="card-header"><h3>🔐 ${escapeHtml(roleLabel)} Portal Login Account</h3></div>
                    <div class="card-body"><div class="portal-alert error">${escapeHtml(err.message || "Could not load portal account status.")}</div></div>
                </div>
            `;
        }
    }

    render();
    refreshStatus(true);
}
