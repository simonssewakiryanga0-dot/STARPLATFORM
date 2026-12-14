import { authStore } from "./core/authStore.js";
import { apiRequest } from "./core/apiClient.js";
import { renderAppShell, ROLE_MENUS } from "./components/shell.js";
import { renderLoginView } from "./modules/loginView.js";
import { renderSuperAdminRoute } from "./modules/superAdminViews.js";
import { renderSchoolAdminRoute } from "./modules/schoolAdminViews.js";
import { renderRolePortalRoute } from "./modules/rolePortals.js";
import { showToast } from "./components/toast.js";
import { flushOfflineQueue } from "./core/offlineQueue.js";

/**
 * Main entry point & client router for STAR PLATFORM Responsive Web Application.
 * Includes Phase 8 PWA Service Worker registration and online/offline auto-sync.
 */
if ("serviceWorker" in navigator) {
    window.addEventListener("load", () => {
        navigator.serviceWorker.register("./sw.js").catch(() => {});
    });
}

window.addEventListener("online", async () => {
    showToast("Back online! Synchronizing pending offline operations...", "info");
    if (authStore.isAuthenticated() && !authStore.isDemoMode()) {
        try {
            const summary = await flushOfflineQueue();
            if (summary.synced > 0) {
                showToast(`Synchronized ${summary.synced} offline record(s) safely.`, "success");
            }
            if (summary.conflicts > 0) {
                showToast(`${summary.conflicts} conflict(s) detected and preserved for review.`, "error");
            }
        } catch {
            // Keep pending items safely in IndexedDB for next retry
        }
    }
});

window.addEventListener("offline", () => {
    showToast("You are currently offline. Approved drafts will queue locally for sync.", "info");
});
let currentRoute = null;

async function navigate(route) {
    if (!authStore.isAuthenticated()) {
        renderLoginView({ onLoginSuccess: () => navigate(getDefaultRoute()) });
        return;
    }

    const role = authStore.getPrimaryRole();
    const targetRoute = route || getDefaultRoute();
    currentRoute = targetRoute;

    let view;
    if (role === "SUPER_ADMIN") {
        view = await renderSuperAdminRoute(targetRoute, navigate);
    } else if (role === "TEACHER" || role === "STUDENT" || targetRoute.startsWith("tc-") || targetRoute.startsWith("st-")) {
        view = await renderRolePortalRoute(targetRoute);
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
}

function getDefaultRoute() {
    const role = authStore.getPrimaryRole();
    const menu = ROLE_MENUS[role] || ROLE_MENUS.STUDENT;
    return menu[0].id;
}

async function handleLogout() {
    if (!authStore.isDemoMode()) {
        try {
            await apiRequest("/auth/logout", { method: "POST" });
        } catch {
            // Clear local session regardless of network state
        }
    }
    authStore.clear();
    showToast("You have been logged out securely.", "info");
    renderLoginView({ onLoginSuccess: () => navigate(getDefaultRoute()) });
}

// Boot application
navigate(null);
