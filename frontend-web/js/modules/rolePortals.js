import { authStore } from "../core/authStore.js";
import { renderTeacherPortal } from "./teacherPortalView.js";
import { renderStudentPortal } from "./studentPortalView.js";
import { renderParentPortal } from "./parentPortalView.js";

export { renderTeacherPortal, renderStudentPortal, renderParentPortal };

/**
 * Routes Teacher (tc-*), Student (st-*), and Parent (pr-*) portal navigation to their live,
 * JWT-scoped portal modules, enforcing primary-role isolation at the client router too.
 */
export async function renderRolePortalRoute(route) {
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
            case "pr-invoices":
                return renderParentPortal("invoices");
            case "pr-payments":
                return renderParentPortal("payments");
            case "pr-dashboard":
            default:
                return renderParentPortal("overview");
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
