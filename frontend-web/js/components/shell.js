import { APP_CONFIG } from "../core/config.js";
import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { fetchAuthorizedBlobUrl } from "../core/mediaHelper.js";
import { escapeHtml } from "./modal.js";

/**
 * Navigation definitions strictly tailored to each approved user role.
 */
export const ROLE_MENUS = {
    SUPER_ADMIN: [
        { id: "sa-dashboard", label: "Dashboard", icon: "🏠" },
        { id: "sa-schools", label: "School Management", icon: "🏫" },
        { id: "sa-add-school", label: "Add New School", icon: "➕" },
        { id: "sa-subscriptions", label: "Subscriptions & Plans", icon: "👑" },
        { id: "sa-payments", label: "Platform Payments", icon: "💳" },
        { id: "sa-audit", label: "Audit Logs", icon: "🛡️" },
        { id: "sa-support", label: "Help & Support", icon: "🎧" },
        { id: "sa-feedback", label: "User Feedback", icon: "💬", badgeId: "sidebar-fb-new-badge" },
        { id: "sa-profile", label: "My Profile", icon: "👤" },
        { id: "sa-settings", label: "Settings", icon: "⚙️" }
    ],
    SCHOOL_ADMIN: [
        { id: "sc-dashboard", label: "Dashboard", icon: "🏠" },
        { id: "sc-students", label: "Student Management", icon: "🎓" },
        { id: "sc-teachers", label: "Teacher Management", icon: "👨‍🏫" },
        { id: "sc-classes", label: "Class Management", icon: "🏛️" },
        { id: "sc-subjects", label: "Subject Management", icon: "📚" },
        { id: "sc-attendance", label: "Attendance", icon: "✅" },
        { id: "sc-exams", label: "Examinations", icon: "📝" },
        { id: "sc-marks", label: "Marks & Grading", icon: "📊" },
        { id: "sc-reports", label: "Report Cards", icon: "📄" },
        { id: "sc-finance", label: "School Finance", icon: "💰" },
        { id: "sc-billing", label: "Subscription & Billing", icon: "👑" },
        { id: "sc-library", label: "Library Management", icon: "📖" },
        { id: "sc-notifications", label: "Notifications", icon: "📢" },
        { id: "sc-settings", label: "School Settings", icon: "⚙️" },
        { id: "sc-profile", label: "My Profile", icon: "👤" },
        { id: "sc-support", label: "Help & Support", icon: "❓" },
        { id: "sc-feedback", label: "Send Feedback", icon: "💬" }
    ],
    TEACHER: [
        { id: "tc-dashboard", label: "Dashboard & Classes", icon: "🏠" },
        { id: "tc-attendance", label: "Attendance Register", icon: "✅" },
        { id: "tc-marks", label: "Marks & Performance", icon: "📊" },
        { id: "tc-feedback", label: "Send Feedback", icon: "💬" },
        { id: "tc-profile", label: "My Profile", icon: "👤" }
    ],
    STUDENT: [
        { id: "st-dashboard", label: "Dashboard", icon: "🏠" },
        { id: "st-results", label: "Results & Report Card", icon: "📊" },
        { id: "st-attendance", label: "My Attendance", icon: "📅" },
        { id: "st-finance", label: "Fees & Receipts", icon: "💰" },
        { id: "st-library", label: "Library & Loans", icon: "📖" },
        { id: "st-feedback", label: "Send Feedback", icon: "💬" },
        { id: "st-profile", label: "My Profile", icon: "👤" }
    ],
    PARENT: [
        { id: "parent-dashboard", label: "Dashboard", icon: "🏠" },
        { id: "parent-children", label: "My Children", icon: "👨‍👩‍👧‍👦" },
        { id: "parent-results", label: "Results & Report Cards", icon: "📋" },
        { id: "parent-attendance", label: "Attendance", icon: "📅" },
        { id: "parent-finance", label: "Fees & Payments", icon: "💰" },
        { id: "parent-library", label: "Library Loans", icon: "📖" },
        { id: "parent-notices", label: "School Notices", icon: "📢" },
        { id: "parent-support", label: "Help & Support", icon: "❓" },
        { id: "parent-feedback", label: "Send Feedback", icon: "💬" }
    ],
    ACCOUNTANT: [
        { id: "sc-finance", label: "Finance Dashboard", icon: "💰" },
        { id: "sc-students", label: "Student Invoices", icon: "🧾" },
        { id: "sc-feedback", label: "Send Feedback", icon: "💬" }
    ]
};

/**
 * Renders the permanent STAR PLATFORM glossy sidebar + strictly role-isolated Top Bar.
 * RULE ENFORCED: School Admins, Teachers, Students, and Accountants NEVER see
 * Super Admin personal details, photo, or platform-wide totals.
 */
export function renderAppShell({ activeRoute, onNavigate, onLogout, contentHtml }) {
    const user = authStore.getUser();
    const role = authStore.getPrimaryRole();
    const menu = ROLE_MENUS[role] || ROLE_MENUS.STUDENT;
    const isSuperAdmin = role === "SUPER_ADMIN";
    const school = user?.institution;

    const todayFormatted = new Date().toLocaleDateString("en-GB", {
        weekday: "short",
        day: "numeric",
        month: "short",
        year: "numeric"
    });
    const schoolLocation = [school?.district, school?.countryCode === "UG" ? "Uganda" : school?.countryCode]
        .filter(Boolean)
        .join(", ");
    const schoolMotto = school?.motto ? `"${school.motto}"` : `"${APP_CONFIG.SLOGAN}"`;

    const topbarBrandHtml = isSuperAdmin
        ? `
            <span class="topbar-brand-accent" aria-hidden="true"></span>
            <div class="topbar-title-group">
                <h1 class="topbar-brand-title">STAR <span class="red-word">PLATFORM</span></h1>
                <p class="topbar-brand-sub">Multi-School Management System</p>
            </div>
        `
        : `
            <div id="topbar-school-logo-slot" class="school-crest-badge" title="${escapeHtml(school?.name || "School")}">
                ${escapeHtml((school?.code || "SC").slice(0, 3))}
            </div>
            <div class="topbar-title-group">
                <h1 class="topbar-brand-title">${escapeHtml(school?.name || "Registered School")}</h1>
                <p class="topbar-brand-sub">${escapeHtml(schoolLocation || "Education Portal")}</p>
                <p class="topbar-motto">${escapeHtml(schoolMotto)}</p>
            </div>
        `;

    const profileRoute = role === "SUPER_ADMIN"
        ? "sa-profile"
        : role === "SCHOOL_ADMIN"
            ? "sc-profile"
            : role === "TEACHER"
                ? "tc-profile"
                : role === "STUDENT"
                    ? "st-profile"
                    : role === "PARENT"
                        ? "parent-profile"
                        : null;

    const bellRoute = isSuperAdmin
        ? "sa-audit"
        : role === "SCHOOL_ADMIN"
            ? "sc-notifications"
            : role === "PARENT"
                ? "parent-notices"
                : null;

    const topbarRightHtml = isSuperAdmin
        ? `
            <span class="pill-badge hide-on-mobile">👑 Super Admin</span>
            <button type="button" class="topbar-bell-btn hide-on-mobile" ${bellRoute ? `data-route="${bellRoute}"` : ""} title="Recent Platform Activity" aria-label="Platform Activity">
                🔔<span class="topbar-bell-badge" id="topbar-bell-count">•</span>
            </button>
            <button type="button" class="pill-badge topbar-account-btn topbar-account-with-avatar" ${profileRoute ? `data-route="${profileRoute}"` : ""} title="My Profile">
                <img id="topbar-sa-avatar" src="${APP_CONFIG.SUPER_ADMIN_AVATAR_PATH}" alt="${escapeHtml(user.firstName)} ${escapeHtml(user.lastName)}" class="topbar-avatar-img">
                <span>${escapeHtml(user.firstName)} ${escapeHtml(user.lastName)}</span>
            </button>
            <span class="pill-badge pill-badge-date hide-on-mobile">📅 ${escapeHtml(todayFormatted)}</span>
            <button type="button" id="btn-topbar-logout" class="btn btn-danger btn-sm">🚪 Logout</button>
        `
        : `
            <span class="pill-badge hide-on-mobile">📅 2026 – 2027 Academic Year | Term 1</span>
            <button type="button" class="topbar-bell-btn hide-on-mobile" ${bellRoute ? `data-route="${bellRoute}"` : ""} title="School Notifications" aria-label="School Notifications">
                🔔<span class="topbar-bell-badge" id="topbar-bell-count">•</span>
            </button>
            <button type="button" class="pill-badge topbar-account-btn topbar-account-with-avatar" ${profileRoute ? `data-route="${profileRoute}"` : ""} title="My Profile">
                <img id="topbar-user-avatar" src="" alt="${escapeHtml(user.firstName)}" class="topbar-avatar-img" style="display:none;">
                <span id="topbar-user-icon">👤</span>
                <span>Welcome, ${escapeHtml(user.firstName)}</span>
            </button>
            <button type="button" id="btn-topbar-logout" class="btn btn-danger btn-sm">🚪 Logout</button>
        `;

    const demoBanner = authStore.isDemoMode()
        ? `<div class="mode-banner">
               <span><strong>Interactive Demonstration Mode:</strong> Displaying clearly labeled sample data because the Spring Boot backend is not connected in this session.</span>
               <span>Run <code>backend/mvnw.cmd spring-boot:run</code> for live PostgreSQL data.</span>
           </div>`
        : "";

    const app = document.getElementById("app");
    app.innerHTML = `
        <div class="app-shell">
            <div id="sidebar-backdrop" class="sidebar-backdrop"></div>
            <aside id="sidebar" class="sidebar" aria-label="Primary Navigation">
                <div class="sidebar-brand">
                    <img src="${APP_CONFIG.BRAND_LOGO_PATH}" alt="STAR PLATFORM Official Logo">
                </div>
                <nav class="sidebar-nav">
                    ${menu.map(item => `
                        <button type="button" class="nav-item ${activeRoute === item.id ? "active" : ""}" data-route="${item.id}">
                            <span class="nav-icon" aria-hidden="true">${item.icon}</span>
                            <span>${escapeHtml(item.label)}</span>
                            ${item.badgeId ? `<span id="${item.badgeId}" style="margin-left:auto;background:#d32f2f;color:#fff;font-size:0.72rem;font-weight:800;border-radius:999px;padding:1px 7px;display:none;align-items:center;justify-content:center;"></span>` : ""}
                        </button>
                    `).join("")}
                </nav>
                <div class="sidebar-footer">
                    <button type="button" id="btn-logout" class="btn-logout">🚪 Logout</button>
                </div>
            </aside>

            <div class="main-area">
                <header class="topbar ${isSuperAdmin ? "" : "topbar-school-mode"}">
                    ${isSuperAdmin ? "" : `<div id="topbar-campus-bg" class="topbar-campus-bg" aria-hidden="true"></div>`}
                    <div class="topbar-left">
                        <button type="button" id="mobile-menu-btn" class="mobile-menu-btn" aria-label="Open menu">☰</button>
                        ${topbarBrandHtml}
                    </div>
                    <div class="topbar-right">
                        ${topbarRightHtml}
                    </div>
                </header>
                ${demoBanner}
                <main class="page-content" id="page-content">
                    ${contentHtml}
                </main>
            </div>
        </div>
    `;

    const sidebar = document.getElementById("sidebar");
    const backdrop = document.getElementById("sidebar-backdrop");
    const toggleMenu = (open) => {
        sidebar.classList.toggle("open", open);
        backdrop.classList.toggle("open", open);
    };

    document.getElementById("mobile-menu-btn").addEventListener("click", () => toggleMenu(true));
    backdrop.addEventListener("click", () => toggleMenu(false));
    document.getElementById("btn-logout").addEventListener("click", onLogout);
    document.getElementById("btn-topbar-logout")?.addEventListener("click", onLogout);

    if (!authStore.isDemoMode() && authStore.getAccessToken()) {
        if (isSuperAdmin) {
            apiRequest("/feedback/summary").then((res) => {
                const badge = document.getElementById("sidebar-fb-new-badge");
                const count = Number(res?.data?.newCount || 0);
                if (badge && badge.isConnected) {
                    badge.textContent = count > 0 ? String(count) : "";
                    badge.style.display = count > 0 ? "inline-flex" : "none";
                }
            }).catch(() => {});
        }
        if (isSuperAdmin && user?.profileImageKey) {
            const avatarImg = document.getElementById("topbar-sa-avatar");
            if (avatarImg) {
                fetchAuthorizedBlobUrl("/auth/me/photo").then((blobUrl) => {
                    if (blobUrl && avatarImg.isConnected) {
                        avatarImg.src = blobUrl;
                    }
                }).catch(() => { });
            }
        } else if (!isSuperAdmin) {
            const avatarImg = document.getElementById("topbar-user-avatar");
            const avatarIcon = document.getElementById("topbar-user-icon");
            if (avatarImg) {
                fetchAuthorizedBlobUrl("/auth/me/photo").then((blobUrl) => {
                    if (blobUrl && avatarImg.isConnected) {
                        avatarImg.src = blobUrl;
                        avatarImg.style.display = "inline-block";
                        if (avatarIcon) avatarIcon.style.display = "none";
                    }
                }).catch(() => { });
            }

            // Load school's own official logo crest & campus gallery backdrop (strictly isolated to own school)
            if (school?.id) {
                const crestSlot = document.getElementById("topbar-school-logo-slot");
                if (crestSlot && school.logoKey) {
                    fetchAuthorizedBlobUrl(`/institutions/${encodeURIComponent(school.id)}/media/logo`).then((logoUrl) => {
                        if (logoUrl && crestSlot.isConnected) {
                            crestSlot.innerHTML = `<img src="${logoUrl}" alt="${escapeHtml(school.name)} Logo">`;
                        }
                    }).catch(() => {});
                }
                const campusBg = document.getElementById("topbar-campus-bg");
                if (campusBg && role === "SCHOOL_ADMIN") {
                    apiRequest("/institutions/current/settings").then((res) => {
                        const firstPhoto = res?.data?.photos?.[0];
                        if (firstPhoto?.id && campusBg.isConnected) {
                            fetchAuthorizedBlobUrl(`/institutions/${encodeURIComponent(school.id)}/media/photos/${encodeURIComponent(firstPhoto.id)}`)
                                .then((photoUrl) => {
                                    if (photoUrl && campusBg.isConnected) {
                                        campusBg.style.backgroundImage = `url("${photoUrl}")`;
                                    }
                                }).catch(() => {});
                        }
                    }).catch(() => {});
                }
            }
        }
    }

    app.querySelectorAll("[data-route]").forEach(btn => {
        btn.addEventListener("click", () => {
            toggleMenu(false);
            onNavigate(btn.dataset.route);
        });
    });
}
