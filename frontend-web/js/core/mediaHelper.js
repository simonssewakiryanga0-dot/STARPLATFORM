import { authStore } from "./authStore.js";
import { APP_CONFIG } from "./config.js";

export const MAX_AVATAR_BYTES = 2 * 1024 * 1024; // 2 MB strict student/profile photo limit
const ALLOWED_MIME_TYPES = new Set(["image/png", "image/jpeg", "image/webp"]);
const ALLOWED_EXTENSIONS = new Set(["png", "jpg", "jpeg", "webp"]);

export function getInitials(firstName, lastName, fallback = "ST") {
    const a = (firstName || "").trim().charAt(0);
    const b = (lastName || "").trim().charAt(0);
    const combined = `${a}${b}`.toUpperCase();
    return combined || fallback;
}

export function formatFileSize(bytes) {
    if (!bytes && bytes !== 0) return "";
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function validatePhotoFile(file, maxBytes = MAX_AVATAR_BYTES) {
    if (!file) return "Please select a photo file first.";
    if (file.size <= 0) return "Selected photo file is empty.";
    if (file.size > maxBytes) {
        const mb = Math.max(1, Math.round(maxBytes / (1024 * 1024)));
        return `Photo is too large (${formatFileSize(file.size)}). Maximum allowed size is ${mb} MB.`;
    }
    const ext = file.name && file.name.includes(".")
        ? file.name.split(".").pop().toLowerCase()
        : "";
    if (ext && !ALLOWED_EXTENSIONS.has(ext)) {
        return "Only JPG, JPEG, PNG, and WebP photos are supported.";
    }
    if (file.type && !ALLOWED_MIME_TYPES.has(file.type.toLowerCase())) {
        return "Only JPG, PNG, and WebP image files are allowed.";
    }
    return null;
}

/**
 * Fetches an authenticated image endpoint using the stored Bearer JWT token
 * and returns a local blob URL (or null if 404/unavailable).
 */
export async function fetchAuthorizedBlobUrl(apiPath) {
    const token = authStore.getAccessToken();
    if (!token) return null;
    try {
        const res = await fetch(`${APP_CONFIG.API_BASE_URL}${apiPath}`, {
            headers: {
                Authorization: `Bearer ${token}`,
                "X-Request-ID": crypto.randomUUID ? crypto.randomUUID() : `img-${Date.now()}`
            }
        });
        if (!res.ok) return null;
        const blob = await res.blob();
        if (!blob || blob.size === 0) return null;
        return URL.createObjectURL(blob);
    } catch {
        return null;
    }
}
