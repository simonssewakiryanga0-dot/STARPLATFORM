import { authStore } from "./core/authStore.js";
import { apiRequest } from "./core/apiClient.js";
import { renderAppShell, ROLE_MENUS } from "./components/shell.js";
import { renderLoginView } from "./modules/loginView.js";
import { renderSuperAdminRoute } from "./modules/superAdminViews.js";
import { renderSchoolAdminRoute } from "./modules/schoolAdminViews.js";
import { renderRolePortalRoute } from "./modules/rolePortals.js";
import { renderAdminProfileView } from "./modules/adminProfileView.js";
import { renderSuperAdminFeedbackView, renderUserFeedbackView } from "./modules/feedbackView.js";
import { mountFloatingFeedbackWidget, unmountFloatingFeedbackWidget } from "./components/floatingFeedbackWidget.js";
import { mountStarAiWidget, unmountStarAiWidget } from "./components/starAiDrawer.js";
import { showToast } from "./components/toast.js";
import { escapeHtml } from "./components/modal.js";
import {
    clearConflictLog,
    flushOfflineQueue,
    getOfflineQueueCounts,
    listConflictLogs
} from "./core/offlineQueue.js";

/**
 * Main entry point & client router for STAR PLATFORM Responsive Web Application.
 * Includes PWA Service Worker, persistent offline/sync status banner, automatic
 * IndexedDB background sync with backoff, floating Feedback button, and Ask STAR AI.
 */
if ("serviceWorker" in navigator) {
    window.addEventListener("load", () => {
        navigator.serviceWorker.register("./sw.js").catch(() => {});
    });
}

let currentRoute = null;
let syncedBannerTimer = null;

function ensureSyncBanner() {
    let el = document.getElementById("star-sync-status-banner");
    if (!el) {
        el = document.createElement("div");
        el.id = "star-sync-status-banner";
        el.setAttribute("role", "status");
        el.setAttribute("aria-live", "polite");
        el.style.cssText = [
            "display:none",
            "position:fixed",
            "left:50%",
            "bottom:16px",
            "transform:translateX(-50%)",
            "z-index:930",
            "padding:9px 16px",
            "border-radius:999px",
            "font-size:0.82rem",
            "font-weight:700",
            "box-shadow:0 8px 20px rgba(4,29,77,0.28)",
            "align-items:center",
            "gap:10px",
            "max-width:92vw"
        ].join(";");
        document.body.appendChild(el);
    }
    return el;
}

async function updateSyncBanner({ state = "auto", message = null } = {}) {
    const el = ensureSyncBanner();
    const { pending, conflicts } = await getOfflineQueueCounts();

    if (syncedBannerTimer) {
        clearTimeout(syncedBannerTimer);
        syncedBannerTimer = null;
    }

    if (state === "syncing") {
        el.style.display = "inline-flex";
        el.style.background = "#0d47a1";
        el.style.color = "#ffffff";
        el.innerHTML = `🔄 <span>${escapeHtml(message || `Back online — syncing ${pending} item(s)...`)}</span>`;
        return;
    }

    if (state === "synced") {
        el.style.display = "inline-flex";
        el.style.background = "#166534";
        el.style.color = "#ffffff";
        el.innerHTML = `✅ <span>${escapeHtml(message || "All changes synced.")}</span>`;
        syncedBannerTimer = setTimeout(() => {
            if (navigator.onLine) updateSyncBanner();
        }, 4000);
        return;
    }

    if (!navigator.onLine) {
        el.style.display = "inline-flex";
        el.style.background = "#92400e";
        el.style.color = "#fef3c7";
        const suffix = pending > 0 ? ` (${pending} pending)` : "";
        el.innerHTML = `📴 <span>You are offline — changes are saved locally and will sync automatically when online.${suffix}</span>`;
        return;
    }

    if (conflicts > 0) {
        el.style.display = "inline-flex";
        el.style.background = "#991b1b";
        el.style.color = "#ffffff";
        el.innerHTML = `⚠️ <span>${conflicts} sync conflict(s) need review.</span> <button type="button" id="star-view-conflicts-btn" style="background:rgba(255,255,255,0.2);border:none;color:#fff;border-radius:999px;padding:3px 9px;font-weight:800;cursor:pointer;">Review</button>`;
        el.querySelector("#star-view-conflicts-btn")?.addEventListener("click", openConflictReviewModal);
        return;
    }

    if (pending > 0) {
        el.style.display = "inline-flex";
        el.style.background = "#0d47a1";
        el.style.color = "#ffffff";
        el.innerHTML = `⏳ <span>${pending} change(s) waiting to sync...</span> <button type="button" id="star-retry-sync-btn" style="background:rgba(255,255,255,0.2);border:none;color:#fff;border-radius:999px;padding:3px 9px;font-weight:800;cursor:pointer;">Sync Now</button>`;
        el.querySelector("#star-retry-sync-btn")?.addEventListener("click", runAutoSync);
        return;
    }

    el.style.display = "none";
}

async function openConflictReviewModal() {
    document.getElementById("star-conflict-modal")?.remove();
    const logs = await listConflictLogs();

    const backdrop = document.createElement("div");
    backdrop.id = "star-conflict-modal";
    backdrop.style.cssText = "position:fixed;inset:0;z-index:990;background:rgba(4,29,77,0.58);display:flex;align-items:center;justify-content:center;padding:16px;";
    backdrop.innerHTML = `
        <div role="dialog" aria-modal="true" style="width:100%;max-width:520px;max-height:80vh;background:#fff;border-radius:16px;overflow:hidden;display:flex;flex-direction:column;">
            <div style="padding:14px 18px;background:#991b1b;color:#fff;display:flex;justify-content:space-between;align-items:center;">
                <strong>⚠️ Offline Sync Conflicts (${logs.length})</strong>
                <button type="button" id="cf-close" style="background:none;border:none;color:#fff;font-size:1.2rem;cursor:pointer;">✕</button>
            </div>
            <div style="padding:16px;overflow-y:auto;display:flex;flex-direction:column;gap:10px;">
                ${logs.length === 0
                    ? `<div style="color:#64748b;text-align:center;">No conflicts remaining.</div>`
                    : logs.map((c) => `
                        <div style="border:1px solid #fecaca;background:#fef2f2;border-radius:10px;padding:10px 12px;font-size:0.84rem;">
                            <div style="font-weight:800;color:#991b1b;">${escapeHtml(c.method)} ${escapeHtml(c.path)}</div>
                            <div style="color:#7f1d1d;margin:4px 0;">${escapeHtml(c.reason)}</div>
                            <div style="display:flex;justify-content:space-between;align-items:center;font-size:0.75rem;color:#64748b;">
                                <span>${escapeHtml(c.loggedAt || "")}</span>
                                <button type="button" class="btn btn-ghost btn-sm cf-dismiss" data-id="${escapeHtml(c.id)}">Dismiss</button>
                            </div>
                        </div>
                    `).join("")}
            </div>
        </div>
    `;
    document.body.appendChild(backdrop);
    backdrop.querySelector("#cf-close").addEventListener("click", () => backdrop.remove());
    backdrop.addEventListener("click", (e) => {
        if (e.target === backdrop) backdrop.remove();
    });
    backdrop.querySelectorAll(".cf-dismiss").forEach((btn) => {
        btn.addEventListener("click", async () => {
            await clearConflictLog(btn.dataset.id);
            openConflictReviewModal();
            updateSyncBanner();
        });
    });
}

async function runAutoSync() {
    if (!navigator.onLine || !authStore.isAuthenticated() || authStore.isDemoMode()) {
        updateSyncBanner();
        return;
    }
    const { pending } = await getOfflineQueueCounts();
    if (pending === 0) {
        updateSyncBanner();
        return;
    }
    updateSyncBanner({ state: "syncing", message: `Back online — syncing ${pending} item(s)...` });
    try {
        const summary = await flushOfflineQueue({ force: true });
        if (summary.conflicts > 0) {
            showToast(`${summary.conflicts} conflict(s) detected and logged for review.`, "error");
            updateSyncBanner();
        } else if (summary.synced > 0) {
            showToast(`Synchronized ${summary.synced} offline record(s) safely.`, "success");
            updateSyncBanner({ state: "synced", message: `All changes synced (${summary.synced} item(s)).` });
        } else {
            updateSyncBanner();
        }
    } catch {
        updateSyncBanner();
    }
}

window.addEventListener("online", runAutoSync);
window.addEventListener("offline", () => {
    showToast("You are currently offline. Supported changes will save locally for sync.", "info");
    updateSyncBanner();
});
window.addEventListener("star:offline-queue-changed", () => {
    updateSyncBanner();
});

function showLoginAndLockHistory() {
    currentRoute = null;
    unmountFloatingFeedbackWidget();
    unmountStarAiWidget();
    try {
        window.history.replaceState({ auth: false }, "", "#login");
    } catch {
        // Ignore history restrictions
    }
    renderLoginView({
        onLoginSuccess: () => {
            const defaultRoute = getDefaultRoute();
            try {
                window.history.replaceState({ auth: true, route: defaultRoute }, "", `#${defaultRoute}`);
            } catch {
                // Ignore
            }
            navigate(defaultRoute);
        }
    });
    updateSyncBanner();
}

// Prevent browser Back/Forward from exposing any authenticated screen after logout
window.addEventListener("popstate", () => {
    if (!authStore.isAuthenticated()) {
        showLoginAndLockHistory();
    }
});

window.addEventListener("hashchange", () => {
    if (!authStore.isAuthenticated()) {
        showLoginAndLockHistory();
    }
});

async function navigate(route) {
    if (!authStore.isAuthenticated()) {
        showLoginAndLockHistory();
        return;
    }

    const role = authStore.getPrimaryRole();
    const targetRoute = route || getDefaultRoute();
    currentRoute = targetRoute;

    try {
        window.history.replaceState({ auth: true, route: targetRoute }, "", `#${targetRoute}`);
    } catch {
        // Ignore
    }

    let view;
    if (targetRoute === "sa-feedback" && role === "SUPER_ADMIN") {
        view = await renderSuperAdminFeedbackView();
    } else if (["sc-feedback", "tc-feedback", "st-feedback", "parent-feedback"].includes(targetRoute)) {
        view = await renderUserFeedbackView();
    } else if ((targetRoute === "sa-profile" && role === "SUPER_ADMIN") || (targetRoute === "sc-profile" && role === "SCHOOL_ADMIN")) {
        view = await renderAdminProfileView();
    } else if (role === "SUPER_ADMIN") {
        view = await renderSuperAdminRoute(targetRoute, navigate);
    } else if (role === "TEACHER" || role === "STUDENT" || role === "PARENT"
            || targetRoute.startsWith("tc-") || targetRoute.startsWith("st-")
            || targetRoute.startsWith("pr-") || targetRoute.startsWith("parent-")) {
        view = await renderRolePortalRoute(targetRoute, navigate);
    } else {
        view = await renderSchoolAdminRoute(targetRoute, navigate);
    }

    renderAppShell({
        activeRoute: targetRoute,
        onNavigate: navigate,
        onLogout: handleLogout,
        contentHtml: view.html
    });

    if (typeof view.bind === "function") {
        view.bind(document.getElementById("page-content"));
    }

    mountFloatingFeedbackWidget(targetRoute);
    mountStarAiWidget();
    updateSyncBanner();
}

function getDefaultRoute() {
    const role = authStore.getPrimaryRole();
    const menu = ROLE_MENUS[role] || ROLE_MENUS.STUDENT;
    return menu[0].id;
}

async function handleLogout() {
    if (!confirm("Are you sure you want to log out of STAR PLATFORM?")) {
        return;
    }
    if (!authStore.isDemoMode()) {
        try {
            await apiRequest("/auth/logout", { method: "POST" });
        } catch {
            // Clear local session regardless of network state
        }
    }
    authStore.clear();
    unmountFloatingFeedbackWidget();
    unmountStarAiWidget();
    showToast("You have been logged out securely.", "info");
    showLoginAndLockHistory();
}

// Boot application
navigate(null);
