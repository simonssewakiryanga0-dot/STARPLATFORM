import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { APP_CONFIG } from "../core/config.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";

const MAX_IMAGE_BYTES = 5 * 1024 * 1024; // 5 MB (matches StorageProperties.maxImageBytes)
const MAX_GALLERY_PHOTOS = 5;            // matches SchoolAdminService.MAX_SCHOOL_PHOTOS
const ALLOWED_MIME_TYPES = new Set(["image/png", "image/jpeg", "image/webp"]);
const ALLOWED_EXTENSIONS = new Set(["png", "jpg", "jpeg", "webp"]);
const HEX_COLOR_RE = /^#[0-9A-Fa-f]{6}$/;

const DEFAULT_PRIMARY_COLOR = "#0d47a1";
const DEFAULT_SECONDARY_COLOR = "#d50000";
const DEFAULT_LOGIN_ACCENT_COLOR = "#041d4d";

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
        return `Image "${file.name}" is too large (${formatBytes(file.size)}). Maximum allowed size is 5 MB.`;
    }
    const ext = file.name && file.name.includes(".")
        ? file.name.split(".").pop().toLowerCase()
        : "";
    if (ext && !ALLOWED_EXTENSIONS.has(ext)) {
        return `Only PNG, JPG, JPEG, and WebP images are supported (${file.name}).`;
    }
    if (file.type && !ALLOWED_MIME_TYPES.has(file.type.toLowerCase())) {
        return `Only PNG, JPEG, and WebP image files are allowed (${file.name}).`;
    }
    return null;
}

function isValidEmailOrEmpty(val) {
    if (!val) return true;
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(val);
}

function normalizeColor(value, fallback) {
    const trimmed = (value || "").trim();
    return HEX_COLOR_RE.test(trimmed) ? trimmed.toLowerCase() : fallback;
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
 * Interactive School Admin Settings, Identity, Branding & Media Module (Phase 1).
 * Strictly scoped to the authenticated SCHOOL_ADMIN's institutionId.
 * Uses verified Spring Boot REST endpoints under /api/v1:
 *  - GET    /api/v1/school/dashboard
 *  - PATCH  /api/v1/institutions/current/branding
 *  - POST   /api/v1/institutions/current/logo
 *  - DELETE /api/v1/institutions/current/logo
 *  - POST   /api/v1/institutions/current/photos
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
                        <h2>School Settings &amp; Identity — ${escapeHtml(schoolName)}</h2>
                        <p>Manage your school's profile, branding colors, official logo, and campus photo gallery.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="settings-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to update your school identity, branding colors, logo, and gallery photos.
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
                    <h2>School Identity, Branding &amp; Media</h2>
                    <p>Configure ${escapeHtml(schoolName)}'s profile, brand colors, official school logo, and gallery photos (strictly isolated to your school).</p>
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
                        <h3>⚙️ School Profile &amp; Brand Identity</h3>
                        <span class="badge badge-info" id="set-school-code-badge">Loading...</span>
                    </div>
                    <div class="card-body">
                        <div class="settings-meta-strip" id="set-identity-strip">Loading school profile...</div>

                        <form id="set-branding-form" novalidate>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label" for="set-name">School Name <span class="req">*</span></label>
                                    <input class="form-control" id="set-name" name="institutionName" maxlength="255" required placeholder="Official school name">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="set-short-name">Short Name / Acronym</label>
                                    <input class="form-control" id="set-short-name" name="shortName" maxlength="80" placeholder="e.g. Kampala Star">
                                </div>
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

                            <div class="settings-branding-section">
                                <h4 class="settings-subheading">🎨 School Brand Colors</h4>
                                <div class="settings-color-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="set-primary-color">Primary Color</label>
                                        <div class="settings-color-input-row">
                                            <input type="color" id="set-primary-picker" class="settings-color-picker" value="${DEFAULT_PRIMARY_COLOR}" aria-label="Pick primary color">
                                            <input class="form-control" id="set-primary-color" name="primaryColor" maxlength="7" value="${DEFAULT_PRIMARY_COLOR}" placeholder="#0d47a1">
                                        </div>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="set-secondary-color">Secondary Color</label>
                                        <div class="settings-color-input-row">
                                            <input type="color" id="set-secondary-picker" class="settings-color-picker" value="${DEFAULT_SECONDARY_COLOR}" aria-label="Pick secondary color">
                                            <input class="form-control" id="set-secondary-color" name="secondaryColor" maxlength="7" value="${DEFAULT_SECONDARY_COLOR}" placeholder="#d50000">
                                        </div>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="set-login-accent-color">Login Accent Color</label>
                                        <div class="settings-color-input-row">
                                            <input type="color" id="set-login-accent-picker" class="settings-color-picker" value="${DEFAULT_LOGIN_ACCENT_COLOR}" aria-label="Pick login accent color">
                                            <input class="form-control" id="set-login-accent-color" name="loginAccentColor" maxlength="7" value="${DEFAULT_LOGIN_ACCENT_COLOR}" placeholder="#041d4d">
                                        </div>
                                    </div>
                                </div>

                                <div class="settings-brand-preview" id="set-brand-preview">
                                    <div class="settings-brand-preview-banner" id="set-preview-banner">
                                        <div>
                                            <div class="settings-brand-preview-name" id="set-preview-name">${escapeHtml(schoolName)}</div>
                                            <div class="settings-brand-preview-motto" id="set-preview-motto">Live school identity preview</div>
                                        </div>
                                        <span class="settings-brand-preview-pill" id="set-preview-pill">Parent &amp; Student Header</span>
                                    </div>
                                </div>
                            </div>

                            <div class="settings-form-actions">
                                <button type="submit" class="btn btn-primary" id="set-branding-submit-btn">💾 Save Profile &amp; Branding</button>
                                <button type="button" class="btn btn-outline" id="set-branding-cancel-btn">↩️ Cancel</button>
                            </div>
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
                            <div style="margin-top:12px;display:flex;justify-content:center;">
                                <button type="button" class="btn btn-danger btn-sm" id="set-logo-remove-btn" style="display:none;">🗑️ Remove Current Logo</button>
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
                                <div class="settings-form-actions">
                                    <button type="submit" class="btn btn-success" id="set-logo-submit-btn">📤 Upload School Logo</button>
                                    <button type="button" class="btn btn-outline" id="set-logo-cancel-btn">Cancel</button>
                                </div>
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
                        <div class="card-header"><h3>➕ Upload Gallery Photos</h3></div>
                        <div class="card-body">
                            <div id="set-gallery-limit-note" class="settings-alert warning" style="display:none;">
                                Maximum of 5 gallery photos reached. Remove an existing photo before uploading a new one.
                            </div>
                            <form id="set-photo-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="set-photo-file">Choose One or More Photos (PNG, JPG, JPEG, WebP — max 5 MB each) <span class="req">*</span></label>
                                    <input class="form-control" type="file" id="set-photo-file" name="file" accept="image/png,image/jpeg,image/webp,.png,.jpg,.jpeg,.webp" multiple required>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="set-photo-caption">Caption (Optional)</label>
                                    <input class="form-control" id="set-photo-caption" name="caption" maxlength="255" placeholder="e.g. Science Laboratory Block">
                                </div>
                                <div id="set-photo-local-preview" class="settings-preview-wrap" style="display:none;"></div>
                                <div class="settings-form-actions">
                                    <button type="submit" class="btn btn-primary" id="set-photo-submit-btn">📤 Upload Gallery Photo(s)</button>
                                    <button type="button" class="btn btn-outline" id="set-photo-cancel-btn">Cancel</button>
                                </div>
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
        photoPreviewUrls: []
    };

    const bannerArea = root.querySelector("#set-banner-area");
    const refreshBtn = root.querySelector("#set-refresh-btn");

    const schoolCodeBadge = root.querySelector("#set-school-code-badge");
    const identityStrip = root.querySelector("#set-identity-strip");
    const brandingForm = root.querySelector("#set-branding-form");
    const brandingSubmitBtn = root.querySelector("#set-branding-submit-btn");
    const brandingCancelBtn = root.querySelector("#set-branding-cancel-btn");

    const primaryPicker = root.querySelector("#set-primary-picker");
    const primaryInput = root.querySelector("#set-primary-color");
    const secondaryPicker = root.querySelector("#set-secondary-picker");
    const secondaryInput = root.querySelector("#set-secondary-color");
    const accentPicker = root.querySelector("#set-login-accent-picker");
    const accentInput = root.querySelector("#set-login-accent-color");
    const previewBanner = root.querySelector("#set-preview-banner");
    const previewName = root.querySelector("#set-preview-name");
    const previewMotto = root.querySelector("#set-preview-motto");
    const previewPill = root.querySelector("#set-preview-pill");

    const logoStatusBadge = root.querySelector("#set-logo-status-badge");
    const currentLogoBox = root.querySelector("#set-current-logo-box");
    const logoRemoveBtn = root.querySelector("#set-logo-remove-btn");
    const logoForm = root.querySelector("#set-logo-form");
    const logoFileInput = root.querySelector("#set-logo-file");
    const logoLocalPreview = root.querySelector("#set-logo-local-preview");
    const logoSubmitBtn = root.querySelector("#set-logo-submit-btn");
    const logoCancelBtn = root.querySelector("#set-logo-cancel-btn");

    const galleryTabPill = root.querySelector("#set-gallery-tab-pill");
    const galleryCountBadge = root.querySelector("#set-gallery-count-badge");
    const galleryGridContainer = root.querySelector("#set-gallery-grid-container");
    const galleryLimitNote = root.querySelector("#set-gallery-limit-note");
    const photoForm = root.querySelector("#set-photo-form");
    const photoFileInput = root.querySelector("#set-photo-file");
    const photoCaptionInput = root.querySelector("#set-photo-caption");
    const photoLocalPreview = root.querySelector("#set-photo-local-preview");
    const photoSubmitBtn = root.querySelector("#set-photo-submit-btn");
    const photoCancelBtn = root.querySelector("#set-photo-cancel-btn");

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

    function revokePhotoPreviews() {
        state.photoPreviewUrls.forEach((u) => URL.revokeObjectURL(u));
        state.photoPreviewUrls = [];
    }

    function syncSessionInstitution(updatedSchool) {
        if (!updatedSchool || !authStore.state?.user) return;
        authStore.state.user = {
            ...authStore.state.user,
            institution: {
                ...(authStore.state.user.institution || {}),
                ...updatedSchool
            }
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
            // Non-fatal storage sync error
        }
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

    function syncLiveBrandPreview() {
        const nameVal = (root.querySelector("#set-name").value || "").trim() || state.school?.name || "Your School";
        const shortVal = (root.querySelector("#set-short-name").value || "").trim();
        const mottoVal = (root.querySelector("#set-motto").value || "").trim() || "Learn • Manage • Excel";
        const pColor = normalizeColor(primaryInput.value, DEFAULT_PRIMARY_COLOR);
        const sColor = normalizeColor(secondaryInput.value, DEFAULT_SECONDARY_COLOR);
        const aColor = normalizeColor(accentInput.value, DEFAULT_LOGIN_ACCENT_COLOR);

        previewBanner.style.background = `linear-gradient(135deg, ${aColor}, ${pColor})`;
        previewPill.style.background = sColor;
        previewName.textContent = shortVal ? `${nameVal} (${shortVal})` : nameVal;
        previewMotto.textContent = mottoVal;
    }

    function bindColorPair(pickerEl, textEl, fallback) {
        pickerEl.addEventListener("input", () => {
            textEl.value = pickerEl.value.toLowerCase();
            syncLiveBrandPreview();
        });
        textEl.addEventListener("input", () => {
            const v = textEl.value.trim();
            if (HEX_COLOR_RE.test(v)) {
                pickerEl.value = v.toLowerCase();
            }
            syncLiveBrandPreview();
        });
        textEl.addEventListener("blur", () => {
            if (!textEl.value.trim()) {
                textEl.value = fallback;
                pickerEl.value = fallback;
                syncLiveBrandPreview();
            }
        });
    }

    function renderProfileSection() {
        const s = state.school;
        if (!s) return;
        schoolCodeBadge.textContent = s.code || "SCHOOL";
        identityStrip.innerHTML = `
            <span><strong>Institution:</strong> ${escapeHtml(s.name || "-")}</span>
            <span><strong>Short Name:</strong> ${escapeHtml(s.shortName || "-")}</span>
            <span><strong>Code:</strong> ${escapeHtml(s.code || "-")}</span>
            <span><strong>Type:</strong> ${escapeHtml(s.type || "-")}</span>
            <span><strong>Country:</strong> ${escapeHtml(s.countryCode || "UG")}</span>
        `;
        root.querySelector("#set-name").value = s.name || "";
        root.querySelector("#set-short-name").value = s.shortName || "";
        root.querySelector("#set-motto").value = s.motto || "";
        root.querySelector("#set-email").value = s.email || "";
        root.querySelector("#set-phone").value = s.phoneNumber || "";
        root.querySelector("#set-district").value = s.district || "";
        root.querySelector("#set-website").value = s.website || "";
        root.querySelector("#set-address").value = s.physicalAddress || "";
        root.querySelector("#set-description").value = s.description || "";

        const pCol = normalizeColor(s.primaryColor, DEFAULT_PRIMARY_COLOR);
        const sCol = normalizeColor(s.secondaryColor, DEFAULT_SECONDARY_COLOR);
        const aCol = normalizeColor(s.loginAccentColor, DEFAULT_LOGIN_ACCENT_COLOR);
        primaryInput.value = pCol;
        primaryPicker.value = pCol;
        secondaryInput.value = sCol;
        secondaryPicker.value = sCol;
        accentInput.value = aCol;
        accentPicker.value = aCol;
        syncLiveBrandPreview();
    }

    async function renderLogoSection() {
        const s = state.school;
        if (!s || !s.logoKey) {
            logoStatusBadge.textContent = "Not uploaded";
            logoRemoveBtn.style.display = "none";
            currentLogoBox.innerHTML = `<div class="empty-state">No custom school logo uploaded yet. Upload a PNG, JPEG, or WebP logo on the right.</div>`;
            return;
        }
        logoStatusBadge.textContent = "Uploaded";
        logoRemoveBtn.style.display = "inline-flex";
        currentLogoBox.innerHTML = `<div class="empty-state">Loading authorized logo image...</div>`;
        try {
            const blobUrl = await fetchAuthorizedImageUrl(`/institutions/${encodeURIComponent(s.id)}/media/logo`);
            if (!blobUrl) {
                currentLogoBox.innerHTML = `<div class="empty-state">Logo file could not be loaded. Re-upload or remove the logo.</div>`;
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

    bindColorPair(primaryPicker, primaryInput, DEFAULT_PRIMARY_COLOR);
    bindColorPair(secondaryPicker, secondaryInput, DEFAULT_SECONDARY_COLOR);
    bindColorPair(accentPicker, accentInput, DEFAULT_LOGIN_ACCENT_COLOR);
    root.querySelector("#set-name").addEventListener("input", syncLiveBrandPreview);
    root.querySelector("#set-short-name").addEventListener("input", syncLiveBrandPreview);
    root.querySelector("#set-motto").addEventListener("input", syncLiveBrandPreview);

    // Cancel / Discard edits on Profile & Branding
    brandingCancelBtn.addEventListener("click", () => {
        renderProfileSection();
        showBanner("info", "Unsaved profile and branding changes discarded.");
    });

    // Save Profile & Branding
    brandingForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(brandingForm).entries());
        const institutionName = (raw.institutionName || "").trim();
        const email = (raw.email || "").trim();
        const primaryColor = (raw.primaryColor || "").trim();
        const secondaryColor = (raw.secondaryColor || "").trim();
        const loginAccentColor = (raw.loginAccentColor || "").trim();

        if (!institutionName) {
            showBanner("error", "School Name is required.");
            return;
        }
        if (!isValidEmailOrEmpty(email)) {
            showBanner("error", "Please enter a valid school email address.");
            return;
        }
        if (!HEX_COLOR_RE.test(primaryColor) || !HEX_COLOR_RE.test(secondaryColor) || !HEX_COLOR_RE.test(loginAccentColor)) {
            showBanner("error", "All branding colors must be valid 6-digit hex values (e.g. #0d47a1).");
            return;
        }

        const payload = {
            institutionName,
            shortName: (raw.shortName || "").trim(),
            motto: (raw.motto || "").trim(),
            email: email || null,
            phoneNumber: (raw.phoneNumber || "").trim(),
            district: (raw.district || "").trim(),
            website: (raw.website || "").trim(),
            physicalAddress: (raw.physicalAddress || "").trim(),
            description: (raw.description || "").trim(),
            primaryColor: primaryColor.toLowerCase(),
            secondaryColor: secondaryColor.toLowerCase(),
            loginAccentColor: loginAccentColor.toLowerCase()
        };

        brandingSubmitBtn.disabled = true;
        brandingSubmitBtn.textContent = "⏳ Saving...";
        try {
            const res = await apiRequest("/institutions/current/branding", {
                method: "PATCH",
                body: JSON.stringify(payload)
            });
            state.school = res.data;
            syncSessionInstitution(res.data);
            showBanner("success", "School identity, profile, and branding colors saved successfully.");
            showToast("School settings saved!", "success");
            renderProfileSection();
        } catch (err) {
            showBanner("error", `Failed to update school settings: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            brandingSubmitBtn.disabled = false;
            brandingSubmitBtn.textContent = "💾 Save Profile & Branding";
        }
    });

    // Remove Official Logo
    logoRemoveBtn.addEventListener("click", async () => {
        if (!confirm("Remove your school's current official logo? You can upload a replacement anytime.")) {
            return;
        }
        logoRemoveBtn.disabled = true;
        logoRemoveBtn.textContent = "⏳ Removing...";
        try {
            const res = await apiRequest("/institutions/current/logo", { method: "DELETE" });
            state.school = res.data;
            syncSessionInstitution(res.data);
            showBanner("success", "Official school logo removed.");
            showToast("School logo removed!", "success");
            await loadSchoolSettings();
        } catch (err) {
            showBanner("error", `Failed to remove logo: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            logoRemoveBtn.disabled = false;
            logoRemoveBtn.textContent = "🗑️ Remove Current Logo";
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

    logoCancelBtn.addEventListener("click", () => {
        logoForm.reset();
        if (state.logoPreviewUrl) {
            URL.revokeObjectURL(state.logoPreviewUrl);
            state.logoPreviewUrl = null;
        }
        logoLocalPreview.style.display = "none";
        showBanner("", "");
    });

    // Upload / Replace Logo submit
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
            const res = await apiRequest("/institutions/current/logo", {
                method: "POST",
                body: fd
            });
            syncSessionInstitution(res.data);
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

    // Local preview for single or multiple Gallery Photos
    photoFileInput.addEventListener("change", () => {
        revokePhotoPreviews();
        const files = Array.from(photoFileInput.files || []);
        if (files.length === 0) {
            photoLocalPreview.style.display = "none";
            return;
        }
        const remaining = MAX_GALLERY_PHOTOS - (state.galleryPhotos?.length || 0);
        if (files.length > remaining) {
            showBanner("error", `You can only upload ${remaining} more gallery photo${remaining === 1 ? "" : "s"} (limit is ${MAX_GALLERY_PHOTOS}).`);
            photoLocalPreview.style.display = "none";
            return;
        }
        for (const f of files) {
            const err = validateImageFile(f);
            if (err) {
                showBanner("error", err);
                photoLocalPreview.style.display = "none";
                return;
            }
        }
        showBanner("", "");
        const thumbs = files.map((f) => {
            const url = URL.createObjectURL(f);
            state.photoPreviewUrls.push(url);
            return `
                <div style="margin-bottom:8px;">
                    <div style="font-size:0.78rem;font-weight:700;color:var(--royal-blue-900);margin-bottom:4px;">${escapeHtml(f.name)} • ${escapeHtml(formatBytes(f.size))}</div>
                    <img src="${url}" alt="Selected photo preview" class="settings-preview-img">
                </div>
            `;
        }).join("");
        photoLocalPreview.style.display = "block";
        photoLocalPreview.innerHTML = thumbs;
    });

    photoCancelBtn.addEventListener("click", () => {
        photoForm.reset();
        revokePhotoPreviews();
        photoLocalPreview.style.display = "none";
        showBanner("", "");
    });

    // Upload One or Multiple Gallery Photos submit
    photoForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const files = Array.from(photoFileInput.files || []);
        const remaining = MAX_GALLERY_PHOTOS - (state.galleryPhotos?.length || 0);
        if (remaining <= 0) {
            showBanner("error", `Maximum of ${MAX_GALLERY_PHOTOS} gallery photos reached.`);
            return;
        }
        if (files.length === 0) {
            showBanner("error", "Please choose at least one image file to upload.");
            return;
        }
        if (files.length > remaining) {
            showBanner("error", `You selected ${files.length} images, but only ${remaining} gallery slot${remaining === 1 ? "" : "s"} remain.`);
            return;
        }
        for (const f of files) {
            const validationErr = validateImageFile(f);
            if (validationErr) {
                showBanner("error", validationErr);
                return;
            }
        }

        const caption = (photoCaptionInput.value || "").trim();
        photoSubmitBtn.disabled = true;
        photoSubmitBtn.textContent = `⏳ Uploading ${files.length} Photo${files.length === 1 ? "" : "s"}...`;
        try {
            let uploadedCount = 0;
            for (const f of files) {
                const fd = new FormData();
                fd.append("file", f);
                if (caption) fd.append("caption", caption);
                await apiRequest("/institutions/current/photos", {
                    method: "POST",
                    body: fd
                });
                uploadedCount++;
            }
            photoForm.reset();
            revokePhotoPreviews();
            photoLocalPreview.style.display = "none";
            showBanner("success", `Uploaded ${uploadedCount} gallery photograph${uploadedCount === 1 ? "" : "s"} successfully.`);
            showToast("Gallery updated!", "success");
            await loadSchoolSettings();
        } catch (err) {
            showBanner("error", `Photo upload failed: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            photoSubmitBtn.disabled = false;
            photoSubmitBtn.textContent = "📤 Upload Gallery Photo(s)";
        }
    });

    root.querySelectorAll("[data-set-tab]").forEach((btn) => {
        btn.addEventListener("click", () => activateTab(btn.dataset.setTab));
    });
    refreshBtn.addEventListener("click", () => loadSchoolSettings());

    loadSchoolSettings();
}
