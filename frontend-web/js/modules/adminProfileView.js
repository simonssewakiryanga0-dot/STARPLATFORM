import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { APP_CONFIG } from "../core/config.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";
import {
    MAX_AVATAR_BYTES,
    fetchAuthorizedBlobUrl,
    formatFileSize,
    getInitials,
    validatePhotoFile
} from "../core/mediaHelper.js";

function isValidEmail(val) {
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(val);
}

/**
 * Self-service Administrator Profile & Security Module (Phase 3)
 * Available to SUPER_ADMIN and SCHOOL_ADMIN:
 *  - GET    /api/v1/auth/me/profile
 *  - PATCH  /api/v1/auth/me/profile (full name, unique email, phone)
 *  - POST   /api/v1/auth/me/photo   (upload / replace avatar, JPG/PNG/WebP max 2 MB)
 *  - DELETE /api/v1/auth/me/photo   (remove avatar)
 *  - GET    /api/v1/auth/me/photo   (authorized image stream)
 *  - POST   /api/v1/auth/change-password (current password verification + new password)
 */
export async function renderAdminProfileView() {
    const user = authStore.getUser();
    const roleLabel = user?.superAdmin ? "Super Administrator" : "School Administrator";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>My Account Profile — ${escapeHtml(roleLabel)}</h2>
                        <p>Manage your personal details, profile picture, and password.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="settings-alert warning" role="alert">
                            Sign in with a live administrator account to edit your profile, upload a profile picture, or change your password.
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
                    <h2>My Account Profile &amp; Security</h2>
                    <p>${escapeHtml(roleLabel)} &bull; Update your name, unique email, phone number, profile picture, and account password.</p>
                </div>
                <button type="button" class="btn btn-ghost" id="ap-refresh-btn">🔄 Refresh</button>
            </section>

            <div id="ap-banner-area"></div>

            <div class="grid-2" style="margin-bottom:18px;">
                <!-- Profile Details Form -->
                <div class="glass-card">
                    <div class="card-header">
                        <h3>👤 Account Details</h3>
                        <span class="badge badge-info" id="ap-role-badge">${escapeHtml(roleLabel)}</span>
                    </div>
                    <div class="card-body">
                        <form id="ap-details-form" novalidate>
                            <div class="form-group">
                                <label class="form-label" for="ap-fullname">Full Name <span class="req">*</span></label>
                                <input class="form-control" id="ap-fullname" name="fullName" maxlength="200" required placeholder="e.g. Simon Ssewakiryanga">
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="ap-email">Email Address (Must be Unique) <span class="req">*</span></label>
                                <input class="form-control" type="email" id="ap-email" name="email" maxlength="255" required placeholder="admin@school.ug">
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="ap-phone">Phone Number</label>
                                <input class="form-control" id="ap-phone" name="phoneNumber" maxlength="30" placeholder="+256 700 ...">
                            </div>
                            <div class="settings-form-actions">
                                <button type="submit" class="btn btn-primary" id="ap-details-save-btn">💾 Save Profile</button>
                                <button type="button" class="btn btn-outline" id="ap-details-cancel-btn">↩️ Cancel</button>
                            </div>
                        </form>
                    </div>
                </div>

                <!-- Profile Picture Card -->
                <div class="glass-card">
                    <div class="card-header">
                        <h3>📷 Profile Picture</h3>
                        <span class="badge badge-info" id="ap-photo-badge">Checking...</span>
                    </div>
                    <div class="card-body">
                        <div class="stu-photo-layout">
                            <div class="stu-photo-current" id="ap-photo-current-box">
                                <div class="empty-state">Loading avatar...</div>
                            </div>
                            <form id="ap-photo-form" class="stu-photo-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="ap-photo-file">Upload or Replace Picture (JPG, PNG, WebP — max 2 MB)</label>
                                    <input class="form-control" type="file" id="ap-photo-file" name="file" accept="image/png,image/jpeg,image/webp,.png,.jpg,.jpeg,.webp">
                                </div>
                                <div id="ap-photo-preview" class="stu-photo-preview-wrap" style="display:none;"></div>
                                <div class="settings-form-actions" style="margin-top:10px;">
                                    <button type="submit" class="btn btn-success btn-sm" id="ap-photo-save-btn">📤 Save Picture</button>
                                    <button type="button" class="btn btn-outline btn-sm" id="ap-photo-cancel-btn">Cancel</button>
                                    <button type="button" class="btn btn-danger btn-sm" id="ap-photo-remove-btn" style="display:none;">🗑️ Remove</button>
                                </div>
                            </form>
                        </div>
                    </div>
                </div>
            </div>

            <!-- Password Change Card -->
            <div class="glass-card">
                <div class="card-header">
                    <h3>🔐 Change Password</h3>
                    <span class="badge badge-warning">Revokes other active sessions</span>
                </div>
                <div class="card-body">
                    <form id="ap-password-form" novalidate>
                        <div class="form-grid">
                            <div class="form-group full-width">
                                <label class="form-label" for="ap-cur-pwd">Current Password <span class="req">*</span></label>
                                <input class="form-control" type="password" id="ap-cur-pwd" name="currentPassword" required autocomplete="current-password" placeholder="Enter your current password">
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="ap-new-pwd">New Password (min 8 characters) <span class="req">*</span></label>
                                <input class="form-control" type="password" id="ap-new-pwd" name="newPassword" minlength="8" maxlength="128" required autocomplete="new-password" placeholder="Enter a strong new password">
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="ap-confirm-pwd">Confirm New Password <span class="req">*</span></label>
                                <input class="form-control" type="password" id="ap-confirm-pwd" name="confirmPassword" minlength="8" maxlength="128" required autocomplete="new-password" placeholder="Re-enter new password">
                            </div>
                        </div>
                        <div class="settings-form-actions">
                            <button type="submit" class="btn btn-danger" id="ap-pwd-save-btn">🔒 Update Password</button>
                            <button type="reset" class="btn btn-outline">Cancel</button>
                        </div>
                    </form>
                </div>
            </div>
        `,
        bind: (root) => bindAdminProfileView(root)
    };
}

function bindAdminProfileView(root) {
    const state = {
        profile: null,
        currentPhotoUrl: null,
        pendingPreviewUrl: null
    };

    const bannerArea = root.querySelector("#ap-banner-area");
    const refreshBtn = root.querySelector("#ap-refresh-btn");

    const detailsForm = root.querySelector("#ap-details-form");
    const fullNameInput = root.querySelector("#ap-fullname");
    const emailInput = root.querySelector("#ap-email");
    const phoneInput = root.querySelector("#ap-phone");
    const detailsSaveBtn = root.querySelector("#ap-details-save-btn");
    const detailsCancelBtn = root.querySelector("#ap-details-cancel-btn");

    const photoBadge = root.querySelector("#ap-photo-badge");
    const photoCurrentBox = root.querySelector("#ap-photo-current-box");
    const photoForm = root.querySelector("#ap-photo-form");
    const photoFileInput = root.querySelector("#ap-photo-file");
    const photoPreview = root.querySelector("#ap-photo-preview");
    const photoSaveBtn = root.querySelector("#ap-photo-save-btn");
    const photoCancelBtn = root.querySelector("#ap-photo-cancel-btn");
    const photoRemoveBtn = root.querySelector("#ap-photo-remove-btn");

    const pwdForm = root.querySelector("#ap-password-form");
    const pwdSaveBtn = root.querySelector("#ap-pwd-save-btn");

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="settings-alert ${type}" role="alert">${escapeHtml(message)}</div>`;
    }

    function syncSessionUser(updatedProfile) {
        if (!updatedProfile || !authStore.state?.user) return;
        authStore.state.user = {
            ...authStore.state.user,
            firstName: updatedProfile.firstName,
            lastName: updatedProfile.lastName,
            email: updatedProfile.email,
            phoneNumber: updatedProfile.phoneNumber,
            profileImageKey: updatedProfile.profileImageKey
        };
        try {
            const serialized = JSON.stringify(authStore.state);
            if (sessionStorage.getItem("star_platform_session_v1")) {
                sessionStorage.setItem("star_platform_session_v1", serialized);
            }
            if (localStorage.getItem("star_platform_session_v1")) {
                localStorage.setItem("star_platform_session_v1", serialized);
            }
        } catch {
            // Non-fatal
        }
    }

    function clearPendingPreview() {
        if (state.pendingPreviewUrl) {
            URL.revokeObjectURL(state.pendingPreviewUrl);
            state.pendingPreviewUrl = null;
        }
        photoPreview.style.display = "none";
        photoPreview.innerHTML = "";
        photoForm.reset();
    }

    function renderProfileForm() {
        const p = state.profile;
        if (!p) return;
        fullNameInput.value = p.fullName || [p.firstName, p.lastName].filter(Boolean).join(" ");
        emailInput.value = p.email || "";
        phoneInput.value = p.phoneNumber || "";
    }

    async function renderPhotoCard() {
        const p = state.profile;
        if (!p) return;
        if (state.currentPhotoUrl) {
            URL.revokeObjectURL(state.currentPhotoUrl);
            state.currentPhotoUrl = null;
        }
        const initials = getInitials(p.firstName, p.lastName, "AD");
        const hasPhoto = Boolean(p.profileImageKey);
        const isSuperAdmin = Boolean(authStore.getUser()?.superAdmin);
        photoBadge.textContent = hasPhoto ? "Uploaded" : (isSuperAdmin ? "Official Portrait" : "Default Avatar");
        photoRemoveBtn.style.display = hasPhoto ? "inline-flex" : "none";

        if (hasPhoto) {
            state.currentPhotoUrl = await fetchAuthorizedBlobUrl("/auth/me/photo");
        }
        const avatarSrc = state.currentPhotoUrl || (isSuperAdmin ? APP_CONFIG.SUPER_ADMIN_AVATAR_PATH : null);
        photoCurrentBox.innerHTML = `
            ${avatarSrc
                ? `<img src="${avatarSrc}" alt="${escapeHtml(p.fullName)}" class="${isSuperAdmin ? "sa-profile-avatar-lg" : "stu-avatar stu-avatar-lg"}" style="object-position:top center;">`
                : `<span class="stu-avatar stu-avatar-fallback stu-avatar-lg">${escapeHtml(initials)}</span>`}
            <div style="font-size:0.78rem;color:var(--text-muted);margin-top:6px;text-align:center;">
                ${hasPhoto ? "Active uploaded picture" : (isSuperAdmin ? "Official Super Admin portrait" : "No custom picture set")}
            </div>
        `;
    }

    async function loadProfile() {
        showBanner("", "");
        refreshBtn.disabled = true;
        refreshBtn.textContent = "⏳ Loading...";
        try {
            const res = await apiRequest("/auth/me/profile");
            state.profile = res.data;
            syncSessionUser(res.data);
            renderProfileForm();
            await renderPhotoCard();
        } catch (err) {
            showBanner("error", `Unable to load profile: ${err.message}`);
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = "🔄 Refresh";
        }
    }

    detailsCancelBtn.addEventListener("click", () => {
        renderProfileForm();
        showBanner("info", "Unsaved profile changes discarded.");
    });

    detailsForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const fullName = (fullNameInput.value || "").trim();
        const email = (emailInput.value || "").trim();
        const phoneNumber = (phoneInput.value || "").trim();

        if (!fullName) {
            showBanner("error", "Full Name is required.");
            return;
        }
        if (!email || !isValidEmail(email)) {
            showBanner("error", "Please enter a valid email address.");
            return;
        }

        detailsSaveBtn.disabled = true;
        detailsSaveBtn.textContent = "⏳ Saving...";
        try {
            const res = await apiRequest("/auth/me/profile", {
                method: "PATCH",
                body: JSON.stringify({ fullName, email, phoneNumber })
            });
            state.profile = res.data;
            syncSessionUser(res.data);
            renderProfileForm();
            showBanner("success", "Account profile updated successfully.");
            showToast("Profile updated!", "success");
        } catch (err) {
            showBanner("error", `Profile update failed: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            detailsSaveBtn.disabled = false;
            detailsSaveBtn.textContent = "💾 Save Profile";
        }
    });

    photoFileInput.addEventListener("change", () => {
        if (state.pendingPreviewUrl) {
            URL.revokeObjectURL(state.pendingPreviewUrl);
            state.pendingPreviewUrl = null;
        }
        const file = photoFileInput.files?.[0];
        if (!file) {
            photoPreview.style.display = "none";
            return;
        }
        const err = validatePhotoFile(file, MAX_AVATAR_BYTES);
        if (err) {
            showBanner("error", err);
            photoPreview.style.display = "none";
            return;
        }
        showBanner("", "");
        state.pendingPreviewUrl = URL.createObjectURL(file);
        photoPreview.style.display = "flex";
        photoPreview.innerHTML = `
            <img src="${state.pendingPreviewUrl}" alt="New profile picture preview" class="stu-avatar stu-avatar-lg">
            <div>
                <div style="font-weight:700;font-size:0.84rem;color:var(--royal-blue-900);">Ready to upload</div>
                <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(file.name)} (${escapeHtml(formatFileSize(file.size))})</div>
            </div>
        `;
    });

    photoCancelBtn.addEventListener("click", () => {
        clearPendingPreview();
        showBanner("", "");
    });

    photoForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const file = photoFileInput.files?.[0];
        const validationErr = validatePhotoFile(file, MAX_AVATAR_BYTES);
        if (validationErr) {
            showBanner("error", validationErr);
            return;
        }
        const fd = new FormData();
        fd.append("file", file);

        photoSaveBtn.disabled = true;
        photoSaveBtn.textContent = "⏳ Uploading...";
        try {
            const res = await apiRequest("/auth/me/photo", {
                method: "POST",
                body: fd
            });
            state.profile = res.data;
            syncSessionUser(res.data);
            clearPendingPreview();
            await renderPhotoCard();
            showBanner("success", "Profile picture updated successfully.");
            showToast("Profile picture saved!", "success");
        } catch (err) {
            showBanner("error", `Picture upload failed: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            photoSaveBtn.disabled = false;
            photoSaveBtn.textContent = "📤 Save Picture";
        }
    });

    photoRemoveBtn.addEventListener("click", async () => {
        if (!confirm("Remove your current profile picture?")) return;
        photoRemoveBtn.disabled = true;
        photoRemoveBtn.textContent = "⏳ Removing...";
        try {
            const res = await apiRequest("/auth/me/photo", { method: "DELETE" });
            state.profile = res.data;
            syncSessionUser(res.data);
            await renderPhotoCard();
            showBanner("success", "Profile picture removed.");
            showToast("Profile picture removed!", "success");
        } catch (err) {
            showBanner("error", `Failed to remove profile picture: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            photoRemoveBtn.disabled = false;
            photoRemoveBtn.textContent = "🗑️ Remove";
        }
    });

    pwdForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(pwdForm).entries());
        const currentPassword = raw.currentPassword || "";
        const newPassword = raw.newPassword || "";
        const confirmPassword = raw.confirmPassword || "";

        if (!currentPassword) {
            showBanner("error", "Please enter your current password.");
            return;
        }
        if (newPassword.length < 8) {
            showBanner("error", "New password must be at least 8 characters long.");
            return;
        }
        if (newPassword !== confirmPassword) {
            showBanner("error", "New password and confirmation do not match.");
            return;
        }
        if (newPassword === currentPassword) {
            showBanner("error", "New password must be different from your current password.");
            return;
        }

        pwdSaveBtn.disabled = true;
        pwdSaveBtn.textContent = "⏳ Updating Password...";
        try {
            await apiRequest("/auth/change-password", {
                method: "POST",
                body: JSON.stringify({ currentPassword, newPassword })
            });
            pwdForm.reset();
            showBanner("success", "Password updated successfully. All other active sessions have been signed out.");
            showToast("Password changed!", "success");
        } catch (err) {
            showBanner("error", `Password change failed: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            pwdSaveBtn.disabled = false;
            pwdSaveBtn.textContent = "🔒 Update Password";
        }
    });

    refreshBtn.addEventListener("click", () => loadProfile());
    loadProfile();
}
