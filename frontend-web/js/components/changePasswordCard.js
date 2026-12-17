import { apiRequest } from "../core/apiClient.js";
import { escapeHtml } from "./modal.js";
import { showToast } from "./toast.js";

/**
 * Reusable Change Password card matching STAR PLATFORM adminProfileView.js styling.
 * Works for ANY authenticated role (Teacher, Student, Parent, School Admin, Super Admin)
 * via POST /api/v1/auth/change-password using apiRequest() & authStore JWT handling.
 */
export function renderChangePasswordCard() {
    return `
        <div class="glass-card" id="change-password-card" style="grid-column:1 / -1;margin-top:var(--space-4);">
            <div class="card-header">
                <h3>🔒 Change Password</h3>
                <span class="badge badge-info">Account Security</span>
            </div>
            <div class="card-body">
                <p style="font-size:0.88rem;color:var(--text-muted);margin-bottom:var(--space-3);">
                    Update your temporary or current password to a strong personal password (minimum 8 characters). Changing your password automatically signs out other active devices.
                </p>
                <div id="cp-feedback" aria-live="polite"></div>
                <form id="portal-change-password-form" novalidate>
                    <div class="grid-3" style="display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:14px;">
                        <div class="form-group">
                            <label for="cp-current">Current Password *</label>
                            <input type="password" class="form-control" id="cp-current" name="currentPassword" required autocomplete="current-password" placeholder="Enter your current password" />
                        </div>
                        <div class="form-group">
                            <label for="cp-new">New Password *</label>
                            <input type="password" class="form-control" id="cp-new" name="newPassword" minlength="8" maxlength="128" required autocomplete="new-password" placeholder="Minimum 8 characters" />
                        </div>
                        <div class="form-group">
                            <label for="cp-confirm">Confirm New Password *</label>
                            <input type="password" class="form-control" id="cp-confirm" name="confirmPassword" minlength="8" maxlength="128" required autocomplete="new-password" placeholder="Re-enter new password" />
                        </div>
                    </div>
                    <div style="margin-top:12px;">
                        <button type="submit" class="btn btn-primary" id="cp-submit-btn">
                            🔑 Update Password
                        </button>
                    </div>
                </form>
            </div>
        </div>
    `;
}

/**
 * Binds the reusable Change Password form inside the given container (or document).
 * Prevents duplicate listener attachment if a view re-renders.
 */
export function bindChangePasswordForm(root = document) {
    const scope = root && typeof root.querySelector === "function" ? root : document;
    const form = scope.querySelector("#portal-change-password-form");
    if (!form || form.dataset.cpBound === "true") return;
    form.dataset.cpBound = "true";

    const feedback = scope.querySelector("#cp-feedback");
    const currentInput = scope.querySelector("#cp-current");
    const newInput = scope.querySelector("#cp-new");
    const confirmInput = scope.querySelector("#cp-confirm");
    const submitBtn = scope.querySelector("#cp-submit-btn");

    const showFeedback = (type, message) => {
        if (!feedback) return;
        feedback.innerHTML = message
            ? `<div class="sa-alert ${escapeHtml(type)}" role="alert" style="margin-bottom:12px;">${escapeHtml(message)}</div>`
            : "";
    };

    form.addEventListener("submit", async (e) => {
        e.preventDefault();
        showFeedback("", "");

        const currentPassword = currentInput?.value || "";
        const newPassword = newInput?.value || "";
        const confirmPassword = confirmInput?.value || "";

        if (!currentPassword) {
            showFeedback("warning", "Please enter your current password.");
            currentInput?.focus();
            return;
        }
        if (newPassword.length < 8) {
            showFeedback("warning", "New password must be at least 8 characters long.");
            newInput?.focus();
            return;
        }
        if (newPassword !== confirmPassword) {
            showFeedback("error", "New passwords do not match.");
            confirmInput?.focus();
            return;
        }
        if (newPassword === currentPassword) {
            showFeedback("warning", "New password must be different from your current password.");
            newInput?.focus();
            return;
        }

        const origLabel = submitBtn ? submitBtn.textContent : "🔑 Update Password";
        if (submitBtn) {
            submitBtn.disabled = true;
            submitBtn.textContent = "⏳ Updating Password...";
        }

        try {
            await apiRequest("/auth/change-password", {
                method: "POST",
                body: JSON.stringify({ currentPassword, newPassword })
            });
            showFeedback("success", "Password updated successfully! Your new password is active immediately.");
            showToast("Password updated successfully!", "success");
            form.reset();
        } catch (err) {
            const msg = err?.message || "Failed to update password.";
            showFeedback("error", msg);
            showToast(msg, "error");
        } finally {
            if (submitBtn) {
                submitBtn.disabled = false;
                submitBtn.textContent = origLabel;
            }
        }
    });
}
