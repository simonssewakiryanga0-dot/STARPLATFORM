import { authStore } from "../core/authStore.js";
import { renderTeacherPortal } from "./teacherPortalView.js";
import { renderStudentPortal } from "./studentPortalView.js";
import { renderParentPortal } from "./parentPortalView.js";

export { renderTeacherPortal, renderStudentPortal, renderParentPortal };

/**
 * Routes Teacher (tc-*), Student (st-*), and Parent (pr-*) portal navigation to their live,
 * JWT-scoped portal modules, enforcing primary-role isolation at the client router too.
 */
export async function renderRolePortalRoute(route, onNavigate = null) {
    const role = authStore.getPrimaryRole();

    if (role === "TEACHER") {
        switch (route) {
            case "tc-attendance":
                return renderTeacherPortal("attendance");
            case "tc-marks":
                return renderTeacherPortal("marks");
            case "tc-profile":
                return renderTeacherPortal("profile");
            case "tc-dashboard":
            case "tc-classes":
            default:
                return renderTeacherPortal("classes");
        }
    }

    if (role === "PARENT") {
        switch (route) {
            case "parent-children":
            case "parent-profile":
                return renderParentPortal("children", onNavigate, route === "parent-profile");
            case "parent-results":
                return renderParentPortal("results", onNavigate);
            case "parent-attendance":
                return renderParentPortal("attendance", onNavigate);
            case "parent-finance":
            case "pr-invoices":
            case "pr-payments":
                return renderParentPortal("finance", onNavigate);
            case "parent-library":
                return renderParentPortal("library", onNavigate);
            case "parent-notices":
                return renderParentPortal("notices", onNavigate);
            case "parent-support":
                return renderParentPortal("support", onNavigate);
            case "parent-dashboard":
            case "pr-dashboard":
            default:
                return renderParentPortal("dashboard", onNavigate);
        }
    }

    switch (route) {
        case "st-results":
            return renderStudentPortal("results");
        case "st-attendance":
            return renderStudentPortal("attendance");
        case "st-finance":
            return renderStudentPortal("finance");
        case "st-library":
            return renderStudentPortal("library");
        case "st-profile":
            return renderStudentPortal("profile");
        case "st-dashboard":
        default:
            return renderStudentPortal("overview");
    }
}
