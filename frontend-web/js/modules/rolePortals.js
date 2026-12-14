import { renderTeacherPortal } from "./teacherPortalView.js";
import { renderStudentPortal } from "./studentPortalView.js";

export { renderTeacherPortal, renderStudentPortal };

/**
 * Routes Teacher (tc-*) and Student (st-*) portal navigation to their live,
 * JWT-scoped portal modules.
 */
export async function renderRolePortalRoute(route) {
    switch (route) {
        case "tc-dashboard":
        case "tc-classes":
            return renderTeacherPortal("classes");
        case "tc-attendance":
            return renderTeacherPortal("attendance");
        case "tc-marks":
            return renderTeacherPortal("marks");
        case "tc-profile":
            return renderTeacherPortal("profile");

        case "st-dashboard":
            return renderStudentPortal("overview");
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

        default:
            return renderStudentPortal("overview");
    }
}
