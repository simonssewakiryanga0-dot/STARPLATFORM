import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { APP_CONFIG } from "../core/config.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";

const MAX_IMAGE_BYTES = 5 * 1024 * 1024; // 5 MB (matches StorageProperties.maxImageBytes)
const MAX_GALLERY_PHOTOS = 5;            // matches SchoolAdminService.MAX_SCHOOL_PHOTOS
const ALLOWED_MIME_TYPES = new Set(["image/png", "image/jpeg", "image/webp"]);
const ALLOWED_EXTENSIONS = new Set(["png", "jpg", "jpeg", "webp"]);

function formatBytes(bytes) {
    if (!bytes && bytes !== 0) return "";
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

function validateImageFile(file) {
    if (!file) return "Please choose an image file first.";
    if (file.size <= 0) return "Selected image file is empty.";
    if (file.size > MAX_IMAGE_BYTES) {
        return `Image is too large (${formatBytes(file.size)}). Maximum allowed size is 5 MB.`;
    }
    const ext = file.name && file.name.includes(".")
        ? file.name.split(".").pop().toLowerCase()
        : "";
    if (ext && !ALLOWED_EXTENSIONS.has(ext)) {
        return "Only PNG, JPG, JPEG, and WebP images are supported.";
    }
    if (file.type && !ALLOWED_MIME_TYPES.has(file.type.toLowerCase())) {
        return "Only PNG, JPEG, and WebP image files are allowed.";
    }
    return null;
}

function isValidEmailOrEmpty(val) {
    if (!val) return true;
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(val);
}

/**
 * Fetches an authenticated image from InstitutionMediaController with Bearer JWT
 * and returns a local blob object URL (caller tracks & revokes on cleanup).
 */
async function fetchAuthorizedImageUrl(path) {
    const token = authStore.getAccessToken();
    const res = await fetch(`${APP_CONFIG.API_BASE_URL}${path}`, {
        headers: {
            Authorization: `Bearer ${token}`,
            "X-Request-ID": crypto.randomUUID ? crypto.randomUUID() : `img-${Date.now()}`
        }
    });
    if (!res.ok) return null;
    const blob = await res.blob();
    return URL.createObjectURL(blob);
}

/**
 * Interactive School Admin Settings, Branding & Media Upload Module.
 * Uses ONLY verified Spring Boot REST endpoints under /api/v1:
 *  - GET    /api/v1/school/dashboard (school profile + galleryPhotos list)
 *  - PATCH  /api/v1/institutions/current/branding
 *  - POST   /api/v1/institutions/current/logo (multipart: file)
 *  - POST   /api/v1/institutions/current/photos (multipart: file, caption?)
 *  - DELETE /api/v1/institutions/current/photos/{photoId}
 *  - GET    /api/v1/institutions/{institutionId}/media/logo
 *  - GET    /api/v1/institutions/{institutionId}/media/photos/{photoId}
 */
export async function renderSchoolSettingsView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>School Settings &amp; Media — ${escapeHtml(schoolName)}</h2>
                        <p>Manage your school's profile, official logo, and campus photo gallery.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="settings-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to update your school profile, logo, and gallery photos.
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
                    <h2>School Settings, Branding &amp; Media</h2>
                    <p>Customize ${escapeHtml(schoolName)}'s motto, contact details, official school logo, and gallery photos (strictly isolated to your school).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="set-refresh-btn">🔄 Refresh</button>
            </section>

            <div id="set-banner-area"></div>

            <div class="settings-tabs" role="tablist" aria-label="School Settings Sections">
                <button type="button" class="settings-tab active" data-set-tab="profile" role="tab" aria-selected="true">⚙️ Profile &amp; Branding</button>
                <button type="button" class="settings-tab" data-set-tab="logo" role="tab" aria-selected="false">🏫 Official School Logo</button>
                <button type="button" class="settings-tab" data-set-tab="gallery" role="tab" aria-selected="false">🖼️ Photo Gallery <span class="badge badge-info" id="set-gallery-tab-pill" style="margin-left:4px;">0/5</span></button>
            </div>

            <!-- TAB 1: Profile & Branding -->
            <div class="settings-panel" data-set-panel="profile">
                <div class="glass-card">
                    <div class="card-header">
                        <h3>⚙️ School Profile &amp; Contact Details</h3>
                        <span class="badge badge-info" id="set-school-code-badge">Loading...</span>
                    </div>
                    <div class="card-body">
                        <div class="settings-meta-strip" id="set-identity-strip">Loading school profile...</div>

                        <form id="set-branding-form" novalidate>
                            <div class="form-grid">
                                <div class="form-group full-width">
                                    <label class="form-label" for="set-motto">School Motto</label>
                                    <input class="form-control" id="set-motto" name="motto" maxlength="255" placeholder="e.g. Learn • Grow • Excel">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="set-email">Official School Email</label>
                                    <input class="form-control" type="email" id="set-email" name="email" placeholder="info@school.ug">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="set-phone">Phone Number</label>
                                    <input class="form-control" id="set-phone" name="phoneNumber" maxlength="30" placeholder="+256 700 ...">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="set-district">District</label>
                                    <input class="form-control" id="set-district" name="district" maxlength="100" placeholder="e.g. Kampala">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="set-website">Website</label>
                                    <input class="form-control" id="set-website" name="website" maxlength="255" placeholder="https://...">
                                </div>
                                <div class="form-group full-width">
                                    <label class="form-label" for="set-address">Physical Address</label>
                                    <input class="form-control" id="set-address" name="physicalAddress" placeholder="Plot / Road / Town">
                                </div>
                                <div class="form-group full-width">
                                    <label class="form-label" for="set-description">School Description</label>
                                    <textarea class="form-control" id="set-description" name="description" rows="3" placeholder="Brief overview of your school mission and programs"></textarea>
                                </div>
                            </div>
                            <button type="submit" class="btn btn-primary" id="set-branding-submit-btn">💾 Save Profile Changes</button>
                        </form>
                    </div>
                </div>
            </div>

            <!-- TAB 2: Official School Logo -->
            <div class="settings-panel" data-set-panel="logo" style="display:none;">
                <div class="grid-2">
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>🏫 Current Official Logo</h3>
                            <span class="badge badge-info" id="set-logo-status-badge">Checking...</span>
                        </div>
                        <div class="card-body">
                            <div class="settings-logo-box" id="set-current-logo-box">
                                <div class="empty-state">Loading current school logo...</div>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>📤 Upload / Replace School Logo</h3></div>
                        <div class="card-body">
                            <form id="set-logo-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="set-logo-file">Choose Image File (PNG, JPG, JPEG, WebP — max 5 MB) <span class="req">*</span></label>
                                    <input class="form-control" type="file" id="set-logo-file" name="file" accept="image/png,image/jpeg,image/webp,.png,.jpg,.jpeg,.webp" required>
                                </div>
                                <div id="set-logo-local-preview" class="settings-preview-wrap" style="display:none;"></div>
                                <button type="submit" class="btn btn-success btn-block" id="set-logo-submit-btn">📤 Upload School Logo</button>
                            </form>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 3: School Photo Gallery -->
            <div class="settings-panel" data-set-panel="gallery" style="display:none;">
                <div class="grid-2-1">
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>🖼️ Campus Photo Gallery</h3>
                            <span class="badge badge-info" id="set-gallery-count-badge">0 / 5 photos</span>
                        </div>
                        <div class="card-body">
                            <div id="set-gallery-grid-container">
                                <div class="empty-state">Loading gallery photographs...</div>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>➕ Upload Gallery Photo</h3></div>
                        <div class="card-body">
                            <div id="set-gallery-limit-note" class="settings-alert warning" style="display:none;">
                                Maximum of 5 gallery photos reached. Remove an existing photo before uploading a new one.
                            </div>
                            <form id="set-photo-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="set-photo-file">Choose Photo (PNG, JPG, JPEG, WebP — max 5 MB) <span class="req">*</span></label>
                                    <input class="form-control" type="file" id="set-photo-file" name="file" accept="image/png,image/jpeg,image/webp,.png,.jpg,.jpeg,.webp" required>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="set-photo-caption">Caption (Optional)</label>
                                    <input class="form-control" id="set-photo-caption" name="caption" maxlength="255" placeholder="e.g. Science Laboratory Block">
                                </div>
                                <div id="set-photo-local-preview" class="settings-preview-wrap" style="display:none;"></div>
                                <button type="submit" class="btn btn-primary btn-block" id="set-photo-submit-btn">📤 Upload Gallery Photo</button>
                            </form>
                        </div>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => bindSettingsView(root)
    };
}

function bindSettingsView(root) {
    const state = {
        school: null,
        galleryPhotos: [],
        objectUrls: [],
        logoPreviewUrl: null,
        photoPreviewUrl: null
    };

    const bannerArea = root.querySelector("#set-banner-area");
    const refreshBtn = root.querySelector("#set-refresh-btn");

    const schoolCodeBadge = root.querySelector("#set-school-code-badge");
    const identityStrip = root.querySelector("#set-identity-strip");
    const brandingForm = root.querySelector("#set-branding-form");
    const brandingSubmitBtn = root.querySelector("#set-branding-submit-btn");

    const logoStatusBadge = root.querySelector("#set-logo-status-badge");
    const currentLogoBox = root.querySelector("#set-current-logo-box");
    const logoForm = root.querySelector("#set-logo-form");
    const logoFileInput = root.querySelector("#set-logo-file");
    const logoLocalPreview = root.querySelector("#set-logo-local-preview");
    const logoSubmitBtn = root.querySelector("#set-logo-submit-btn");

    const galleryTabPill = root.querySelector("#set-gallery-tab-pill");
    const galleryCountBadge = root.querySelector("#set-gallery-count-badge");
    const galleryGridContainer = root.querySelector("#set-gallery-grid-container");
    const galleryLimitNote = root.querySelector("#set-gallery-limit-note");
    const photoForm = root.querySelector("#set-photo-form");
    const photoFileInput = root.querySelector("#set-photo-file");
    const photoCaptionInput = root.querySelector("#set-photo-caption");
    const photoLocalPreview = root.querySelector("#set-photo-local-preview");
    const photoSubmitBtn = root.querySelector("#set-photo-submit-btn");

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="settings-alert ${type}" role="alert">${escapeHtml(message)}</div>`;
    }

    function revokeTrackedUrls() {
        state.objectUrls.forEach((u) => URL.revokeObjectURL(u));
        state.objectUrls = [];
    }

    function activateTab(tabName) {
        root.querySelectorAll("[data-set-tab]").forEach((btn) => {
            const active = btn.dataset.setTab === tabName;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        root.querySelectorAll("[data-set-panel]").forEach((panel) => {
            panel.style.display = panel.dataset.setPanel === tabName ? "" : "none";
        });
    }

    function renderProfileSection() {
        const s = state.school;
        if (!s) return;
        schoolCodeBadge.textContent = s.code || "SCHOOL";
        identityStrip.innerHTML = `
            <span><strong>Institution:</strong> ${escapeHtml(s.name || "-")}</span>
            <span><strong>Code:</strong> ${escapeHtml(s.code || "-")}</span>
            <span><strong>Type:</strong> ${escapeHtml(s.type || "-")}</span>
            <span><strong>Country:</strong> ${escapeHtml(s.countryCode || "UG")}</span>
        `;
        root.querySelector("#set-motto").value = s.motto || "";
        root.querySelector("#set-email").value = s.email || "";
        root.querySelector("#set-phone").value = s.phoneNumber || "";
        root.querySelector("#set-district").value = s.district || "";
        root.querySelector("#set-website").value = s.website || "";
    }

    async function renderLogoSection() {
        const s = state.school;
        if (!s || !s.logoKey) {
            logoStatusBadge.textContent = "Not uploaded";
            currentLogoBox.innerHTML = `<div class="empty-state">No custom school logo uploaded yet. Upload a PNG, JPEG, or WebP logo on the right.</div>`;
            return;
        }
        logoStatusBadge.textContent = "Uploaded";
        currentLogoBox.innerHTML = `<div class="empty-state">Loading authorized logo image...</div>`;
        try {
            const blobUrl = await fetchAuthorizedImageUrl(`/institutions/${encodeURIComponent(s.id)}/media/logo`);
            if (!blobUrl) {
                currentLogoBox.innerHTML = `<div class="empty-state">Logo file could not be loaded. Re-upload a fresh image on the right.</div>`;
                return;
            }
            state.objectUrls.push(blobUrl);
            currentLogoBox.innerHTML = `
                <img src="${blobUrl}" alt="${escapeHtml(s.name)} Logo" class="settings-logo-img">
                <div style="font-size:0.8rem;color:var(--text-muted);margin-top:8px;">Active official logo for ${escapeHtml(s.name)}</div>
            `;
        } catch {
            currentLogoBox.innerHTML = `<div class="empty-state">Unable to display school logo.</div>`;
        }
    }

    async function renderGallerySection() {
        const s = state.school;
        const photos = state.galleryPhotos || [];
        const atLimit = photos.length >= MAX_GALLERY_PHOTOS;

        galleryTabPill.textContent = `${photos.length}/${MAX_GALLERY_PHOTOS}`;
        galleryCountBadge.textContent = `${photos.length} / ${MAX_GALLERY_PHOTOS} photos`;
        galleryLimitNote.style.display = atLimit ? "block" : "none";
        photoSubmitBtn.disabled = atLimit;
        photoFileInput.disabled = atLimit;

        if (photos.length === 0) {
            galleryGridContainer.innerHTML = `<div class="empty-state">No campus gallery photos uploaded yet. Upload up to ${MAX_GALLERY_PHOTOS} photographs on the right.</div>`;
            return;
        }

        galleryGridContainer.innerHTML = `<div class="empty-state">Loading ${photos.length} authorized gallery photo${photos.length === 1 ? "" : "s"}...</div>`;
        const resolved = await Promise.all(photos.map(async (p) => {
            const blobUrl = s ? await fetchAuthorizedImageUrl(`/institutions/${encodeURIComponent(s.id)}/media/photos/${encodeURIComponent(p.id)}`) : null;
            if (blobUrl) state.objectUrls.push(blobUrl);
            return { ...p, blobUrl };
        }));

        galleryGridContainer.innerHTML = `
            <div class="settings-gallery-grid">
                ${resolved.map((p) => `
                    <div class="settings-photo-card">
                        <div class="settings-photo-thumb">
                            ${p.blobUrl
                                ? `<img src="${p.blobUrl}" alt="${escapeHtml(p.caption || "School photo")}">`
                                : `<div class="empty-state" style="padding:24px;">Preview unavailable</div>`}
                        </div>
                        <div class="settings-photo-meta">
                            <div style="font-weight:700;font-size:0.86rem;color:var(--royal-blue-900);">${escapeHtml(p.caption || `Gallery Photo #${p.displayOrder}`)}</div>
                            <div style="display:flex;justify-content:space-between;align-items:center;margin-top:8px;">
                                <span class="badge badge-info">Order #${Number(p.displayOrder || 1)}</span>
                                <button type="button" class="btn btn-danger btn-sm set-del-photo-btn" data-photo-id="${escapeHtml(p.id)}">🗑️ Remove</button>
                            </div>
                        </div>
                    </div>
                `).join("")}
            </div>
        `;

        galleryGridContainer.querySelectorAll(".set-del-photo-btn").forEach((btn) => {
            btn.addEventListener("click", async () => {
                const photoId = btn.dataset.photoId;
                btn.disabled = true;
                btn.textContent = "⏳ Removing...";
                try {
                    await apiRequest(`/institutions/current/photos/${encodeURIComponent(photoId)}`, { method: "DELETE" });
                    showBanner("success", "Gallery photograph removed.");
                    showToast("Photo deleted!", "success");
                    await loadSchoolSettings();
                } catch (err) {
                    showBanner("error", `Failed to remove photo: ${err.message}`);
                    showToast(err.message, "error");
                    btn.disabled = false;
                    btn.textContent = "🗑️ Remove";
                }
            });
        });
    }

    async function loadSchoolSettings() {
        showBanner("", "");
        refreshBtn.disabled = true;
        refreshBtn.textContent = "⏳ Loading...";
        revokeTrackedUrls();
        try {
            const res = await apiRequest("/school/dashboard");
            state.school = res.data?.school || null;
            state.galleryPhotos = res.data?.galleryPhotos || [];
            renderProfileSection();
            await Promise.all([renderLogoSection(), renderGallerySection()]);
        } catch (err) {
            showBanner("error", `Failed to load school settings: ${err.message}`);
            identityStrip.textContent = "Unable to load school profile.";
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = "🔄 Refresh";
        }
    }

    // Branding profile submit
    brandingForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(brandingForm).entries());
        const email = (raw.email || "").trim();
        if (!isValidEmailOrEmpty(email)) {
            showBanner("error", "Please enter a valid school email address.");
            return;
        }

        const payload = {
            motto: (raw.motto || "").trim(),
            email: email || null,
            phoneNumber: (raw.phoneNumber || "").trim(),
            district: (raw.district || "").trim(),
            website: (raw.website || "").trim(),
            physicalAddress: (raw.physicalAddress || "").trim() || null,
            description: (raw.description || "").trim() || null
        };

        brandingSubmitBtn.disabled = true;
        brandingSubmitBtn.textContent = "⏳ Saving...";
        try {
            const res = await apiRequest("/institutions/current/branding", {
                method: "PATCH",
                body: JSON.stringify(payload)
            });
            state.school = res.data;
            showBanner("success", "School profile and branding updated successfully.");
            showToast("School branding updated!", "success");
            renderProfileSection();
        } catch (err) {
            showBanner("error", `Failed to update school profile: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            brandingSubmitBtn.disabled = false;
            brandingSubmitBtn.textContent = "💾 Save Profile Changes";
        }
    });

    // Local preview for Logo upload
    logoFileInput.addEventListener("change", () => {
        if (state.logoPreviewUrl) {
            URL.revokeObjectURL(state.logoPreviewUrl);
            state.logoPreviewUrl = null;
        }
        const file = logoFileInput.files?.[0];
        if (!file) {
            logoLocalPreview.style.display = "none";
            return;
        }
        const err = validateImageFile(file);
        if (err) {
            showBanner("error", err);
            logoLocalPreview.style.display = "none";
            return;
        }
        showBanner("", "");
        state.logoPreviewUrl = URL.createObjectURL(file);
        logoLocalPreview.style.display = "block";
        logoLocalPreview.innerHTML = `
            <div style="font-size:0.8rem;font-weight:700;color:var(--royal-blue-900);margin-bottom:6px;">Selected Preview (${escapeHtml(file.name)} • ${escapeHtml(formatBytes(file.size))})</div>
            <img src="${state.logoPreviewUrl}" alt="Selected logo preview" class="settings-preview-img">
        `;
    });

    // Upload Logo submit
    logoForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const file = logoFileInput.files?.[0];
        const validationErr = validateImageFile(file);
        if (validationErr) {
            showBanner("error", validationErr);
            return;
        }

        const fd = new FormData();
        fd.append("file", file);

        logoSubmitBtn.disabled = true;
        logoSubmitBtn.textContent = "⏳ Uploading Logo...";
        try {
            await apiRequest("/institutions/current/logo", {
                method: "POST",
                body: fd
            });
            logoForm.reset();
            logoLocalPreview.style.display = "none";
            showBanner("success", "Official school logo uploaded successfully.");
            showToast("School logo updated!", "success");
            await loadSchoolSettings();
        } catch (err) {
            showBanner("error", `Logo upload failed: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            logoSubmitBtn.disabled = false;
            logoSubmitBtn.textContent = "📤 Upload School Logo";
        }
    });

    // Local preview for Gallery Photo upload
    photoFileInput.addEventListener("change", () => {
        if (state.photoPreviewUrl) {
            URL.revokeObjectURL(state.photoPreviewUrl);
            state.photoPreviewUrl = null;
        }
        const file = photoFileInput.files?.[0];
        if (!file) {
            photoLocalPreview.style.display = "none";
            return;
        }
        const err = validateImageFile(file);
        if (err) {
            showBanner("error", err);
            photoLocalPreview.style.display = "none";
            return;
        }
        showBanner("", "");
        state.photoPreviewUrl = URL.createObjectURL(file);
        photoLocalPreview.style.display = "block";
        photoLocalPreview.innerHTML = `
            <div style="font-size:0.8rem;font-weight:700;color:var(--royal-blue-900);margin-bottom:6px;">Selected Preview (${escapeHtml(file.name)} • ${escapeHtml(formatBytes(file.size))})</div>
            <img src="${state.photoPreviewUrl}" alt="Selected photo preview" class="settings-preview-img">
        `;
    });

    // Upload Gallery Photo submit
    photoForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        if (state.galleryPhotos.length >= MAX_GALLERY_PHOTOS) {
            showBanner("error", `Maximum of ${MAX_GALLERY_PHOTOS} gallery photos reached.`);
            return;
        }
        const file = photoFileInput.files?.[0];
        const validationErr = validateImageFile(file);
        if (validationErr) {
            showBanner("error", validationErr);
            return;
        }

        const fd = new FormData();
        fd.append("file", file);
        const caption = (photoCaptionInput.value || "").trim();
        if (caption) fd.append("caption", caption);

        photoSubmitBtn.disabled = true;
        photoSubmitBtn.textContent = "⏳ Uploading Photo...";
        try {
            await apiRequest("/institutions/current/photos", {
                method: "POST",
                body: fd
            });
            photoForm.reset();
            photoLocalPreview.style.display = "none";
            showBanner("success", "Gallery photograph uploaded successfully.");
            showToast("Gallery photo uploaded!", "success");
            await loadSchoolSettings();
        } catch (err) {
            showBanner("error", `Photo upload failed: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            photoSubmitBtn.disabled = false;
            photoSubmitBtn.textContent = "📤 Upload Gallery Photo";
        }
    });

    root.querySelectorAll("[data-set-tab]").forEach((btn) => {
        btn.addEventListener("click", () => activateTab(btn.dataset.setTab));
    });
    refreshBtn.addEventListener("click", () => loadSchoolSettings());

    loadSchoolSettings();
}
