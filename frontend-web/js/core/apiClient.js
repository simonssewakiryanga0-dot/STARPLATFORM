import { APP_CONFIG } from "./config.js";
import { authStore } from "./authStore.js";

/**
 * Centralized REST API Client for STAR PLATFORM Web Frontend.
 * Automatically attaches Bearer JWT, X-Request-ID, and refreshes expired access tokens.
 */
export async function apiRequest(path, options = {}) {
    const url = `${APP_CONFIG.API_BASE_URL}${path}`;
    const headers = new Headers(options.headers || {});
    headers.set("Accept", "application/json");
    headers.set("X-Request-ID", crypto.randomUUID ? crypto.randomUUID() : `web-${Date.now()}`);

    let requestBody = options.body;
    if (requestBody && !(requestBody instanceof FormData) && !(requestBody instanceof Blob) && typeof requestBody !== "string") {
        requestBody = JSON.stringify(requestBody);
    }

    if (!(requestBody instanceof FormData) && requestBody && !headers.has("Content-Type")) {
        headers.set("Content-Type", "application/json");
    }

    const token = authStore.getAccessToken();
    if (token) {
        headers.set("Authorization", `Bearer ${token}`);
    }

    let response = await fetch(url, { ...options, body: requestBody, headers });

    // Transparently attempt single refresh on 401
    if (response.status === 401 && authStore.getRefreshToken() && !options._retried) {
        const refreshed = await tryRefreshToken();
        if (refreshed) {
            headers.set("Authorization", `Bearer ${authStore.getAccessToken()}`);
            response = await fetch(url, { ...options, body: requestBody, headers, _retried: true });
        }
    }

    const contentType = response.headers.get("content-type") || "";
    if (contentType.includes("application/pdf")) {
        if (!response.ok) throw new Error("Failed to download PDF document");
        return await response.blob();
    }

    const json = contentType.includes("application/json") ? await response.json() : null;
    if (!response.ok) {
        const msg = json?.message || `Request failed (${response.status})`;
        const err = new Error(msg);
        err.status = response.status;
        err.errorCode = json?.errorCode;
        err.fieldErrors = json?.errors || [];
        throw err;
    }

    return json;
}

async function tryRefreshToken() {
    try {
        const res = await fetch(`${APP_CONFIG.API_BASE_URL}/auth/refresh`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ refreshToken: authStore.getRefreshToken() })
        });
        if (!res.ok) {
            authStore.clear();
            return false;
        }
        const payload = await res.json();
        authStore.setSession(payload.data, false);
        return true;
    } catch {
        return false;
    }
}
