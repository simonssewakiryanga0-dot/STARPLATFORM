import { authStore } from "./core/authStore.js";
import { apiRequest } from "./core/apiClient.js";
import { renderAppShell, ROLE_MENUS } from "./components/shell.js";
import { renderLoginView } from "./modules/loginView.js";
import { renderSuperAdminRoute } from "./modules/superAdminViews.js";
import { renderSchoolAdminRoute } from "./modules/schoolAdminViews.js";
import { renderRolePortalRoute } from "./modules/rolePortals.js";
import { renderAdminProfileView } from "./modules/adminProfileView.js";
import { renderSuperAdminFeedbackView, renderUserFeedbackView } from "./modules/feedbackView.js";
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

function showLoginAndLockHistory() {
    currentRoute = null;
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
    showToast("You have been logged out securely.", "info");
    showLoginAndLockHistory();
}

// Boot application
navigate(null);
