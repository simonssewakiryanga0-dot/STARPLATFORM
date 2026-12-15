import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "./modal.js";
import { showToast } from "./toast.js";
import {
    MAX_AVATAR_BYTES,
    fetchAuthorizedBlobUrl,
    formatFileSize,
    getInitials,
    validatePhotoFile
} from "../core/mediaHelper.js";

/**
 * Reusable Self-Service Profile Picture Upload / Replace / Remove Card.
 * Backed by /api/v1/auth/me/photo (available to every authenticated role,
 * automatically synced with linked Teacher & Student records on the server).
 */
export async function mountSelfAvatarCard(host, { displayName = "", initials = "US", onPhotoChanged = null } = {}) {
    if (!host) return;
    const uid = `sav-${Math.random().toString(36).slice(2, 8)}`;

    host.innerHTML = `
        <div class="glass-card" style="grid-column:1 / -1;">
            <div class="card-header">
                <h3>📷 My Profile Picture</h3>
                <span class="badge badge-info" id="${uid}-badge">Checking...</span>
            </div>
            <div class="card-body">
                <div id="${uid}-alert"></div>
                <div class="stu-photo-layout">
                    <div class="stu-photo-current" id="${uid}-current">
                        <span class="stu-avatar stu-avatar-fallback stu-avatar-lg">${escapeHtml(initials)}</span>
                    </div>
                    <form id="${uid}-form" class="stu-photo-form" novalidate>
                        <div class="form-group">
                            <label class="form-label" for="${uid}-file">Upload or Replace Profile Picture (JPG, PNG, WebP — max 2 MB)</label>
                            <input class="form-control" type="file" id="${uid}-file" name="file" accept="image/png,image/jpeg,image/webp,.png,.jpg,.jpeg,.webp">
                        </div>
                        <div id="${uid}-preview" class="stu-photo-preview-wrap" style="display:none;"></div>
                        <div class="settings-form-actions" style="margin-top:10px;">
                            <button type="submit" class="btn btn-success btn-sm" id="${uid}-save">📤 Save Picture</button>
                            <button type="button" class="btn btn-outline btn-sm" id="${uid}-cancel">Cancel</button>
                            <button type="button" class="btn btn-danger btn-sm" id="${uid}-remove" style="display:none;">🗑️ Remove</button>
                        </div>
                    </form>
                </div>
            </div>
        </div>
    `;

    const badgeEl = host.querySelector(`#${uid}-badge`);
    const alertEl = host.querySelector(`#${uid}-alert`);
    const currentEl = host.querySelector(`#${uid}-current`);
    const formEl = host.querySelector(`#${uid}-form`);
    const fileInput = host.querySelector(`#${uid}-file`);
    const previewEl = host.querySelector(`#${uid}-preview`);
    const saveBtn = host.querySelector(`#${uid}-save`);
    const cancelBtn = host.querySelector(`#${uid}-cancel`);
    const removeBtn = host.querySelector(`#${uid}-remove`);

    let currentBlobUrl = null;
    let pendingPreviewUrl = null;

    function setAlert(type, message) {
        alertEl.innerHTML = message
            ? `<div class="portal-alert ${escapeHtml(type)}" role="alert" style="margin-bottom:10px;">${escapeHtml(message)}</div>`
            : "";
    }

    function syncUserPhotoKey(newKey) {
        if (!authStore.state?.user) return;
        authStore.state.user = { ...authStore.state.user, profileImageKey: newKey || null };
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

    function refreshTopbarAvatar(blobUrl) {
        const topbarImg = document.getElementById("topbar-user-avatar");
        const topbarIcon = document.getElementById("topbar-user-icon");
        if (topbarImg) {
            if (blobUrl) {
                topbarImg.src = blobUrl;
                topbarImg.style.display = "inline-block";
                if (topbarIcon) topbarIcon.style.display = "none";
            } else {
                topbarImg.style.display = "none";
                if (topbarIcon) topbarIcon.style.display = "inline";
            }
        }
    }

    function clearPending() {
        if (pendingPreviewUrl) {
            URL.revokeObjectURL(pendingPreviewUrl);
            pendingPreviewUrl = null;
        }
        previewEl.style.display = "none";
        previewEl.innerHTML = "";
        formEl.reset();
    }

    async function loadCurrentPhoto() {
        if (currentBlobUrl) {
            URL.revokeObjectURL(currentBlobUrl);
            currentBlobUrl = null;
        }
        currentBlobUrl = await fetchAuthorizedBlobUrl("/auth/me/photo");
        const hasPhoto = Boolean(currentBlobUrl);
        badgeEl.textContent = hasPhoto ? "Active Photo" : "Default Avatar";
        removeBtn.style.display = hasPhoto ? "inline-flex" : "none";
        currentEl.innerHTML = `
            ${hasPhoto
                ? `<img src="${currentBlobUrl}" alt="${escapeHtml(displayName || "Profile")}" class="stu-avatar stu-avatar-lg">`
                : `<span class="stu-avatar stu-avatar-fallback stu-avatar-lg">${escapeHtml(initials)}</span>`}
            <div style="font-size:0.78rem;color:var(--text-muted);margin-top:6px;text-align:center;">
                ${hasPhoto ? "Active profile picture" : "No custom picture uploaded"}
            </div>
        `;
        refreshTopbarAvatar(currentBlobUrl);
    }

    fileInput.addEventListener("change", () => {
        if (pendingPreviewUrl) {
            URL.revokeObjectURL(pendingPreviewUrl);
            pendingPreviewUrl = null;
        }
        const file = fileInput.files?.[0];
        if (!file) {
            previewEl.style.display = "none";
            return;
        }
        const err = validatePhotoFile(file, MAX_AVATAR_BYTES);
        if (err) {
            setAlert("error", err);
            previewEl.style.display = "none";
            return;
        }
        setAlert("", "");
        pendingPreviewUrl = URL.createObjectURL(file);
        previewEl.style.display = "flex";
        previewEl.innerHTML = `
            <img src="${pendingPreviewUrl}" alt="New picture preview" class="stu-avatar stu-avatar-lg">
            <div>
                <div style="font-weight:700;font-size:0.84rem;color:var(--royal-blue-900);">Ready to upload</div>
                <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(file.name)} (${escapeHtml(formatFileSize(file.size))})</div>
            </div>
        `;
    });

    cancelBtn.addEventListener("click", () => {
        clearPending();
        setAlert("", "");
    });

    formEl.addEventListener("submit", async (e) => {
        e.preventDefault();
        const file = fileInput.files?.[0];
        const validationErr = validatePhotoFile(file, MAX_AVATAR_BYTES);
        if (validationErr) {
            setAlert("error", validationErr);
            return;
        }
        const fd = new FormData();
        fd.append("file", file);
        saveBtn.disabled = true;
        saveBtn.textContent = "⏳ Uploading...";
        setAlert("", "");
        try {
            const res = await apiRequest("/auth/me/photo", {
                method: "POST",
                body: fd
            });
            syncUserPhotoKey(res.data?.profileImageKey);
            clearPending();
            await loadCurrentPhoto();
            setAlert("success", "Profile picture updated successfully.");
            showToast("Profile picture saved!", "success");
            if (typeof onPhotoChanged === "function") {
                await onPhotoChanged(res.data?.profileImageKey || null);
            }
        } catch (err) {
            setAlert("error", `Upload failed: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            saveBtn.disabled = false;
            saveBtn.textContent = "📤 Save Picture";
        }
    });

    removeBtn.addEventListener("click", async () => {
        if (!confirm("Remove your current profile picture?")) return;
        removeBtn.disabled = true;
        removeBtn.textContent = "⏳ Removing...";
        setAlert("", "");
        try {
            await apiRequest("/auth/me/photo", { method: "DELETE" });
            syncUserPhotoKey(null);
            await loadCurrentPhoto();
            setAlert("success", "Profile picture removed.");
            showToast("Profile picture removed!", "success");
            if (typeof onPhotoChanged === "function") {
                await onPhotoChanged(null);
            }
        } catch (err) {
            setAlert("error", `Failed to remove photo: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            removeBtn.disabled = false;
            removeBtn.textContent = "🗑️ Remove";
        }
    });

    await loadCurrentPhoto();
}
