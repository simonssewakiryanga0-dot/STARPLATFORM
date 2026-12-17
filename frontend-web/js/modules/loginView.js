import { APP_CONFIG } from "../core/config.js";
import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { showToast } from "../components/toast.js";
import { showModal } from "../components/modal.js";

/**
 * Approved Login Screen matching the uploaded Login Screen mockup:
 * - Deep Royal Blue background + exact original STAR PLATFORM logo
 * - Role pills: Student, Parent (reserved v2), Teacher, School Admin
 * - Registration Number / Username input ("VU-SF-1024 — Your code tells us your school")
 * - Password with visibility toggle, Remember Me, Forgot Password
 */
export function renderLoginView({ onLoginSuccess }) {
    let selectedRole = "STUDENT";
    let superAdminMode = false;

    const app = document.getElementById("app");
    app.innerHTML = `
        <div class="login-page">
            <div class="login-brand">
                <img src="${APP_CONFIG.BRAND_LOGO_PATH}" alt="STAR PLATFORM Official Logo">
            </div>

            <div class="login-card">
                <h1 id="login-heading">Welcome Back</h1>
                <p class="login-subtitle" id="login-sub">Log in to your school</p>

                <div class="role-pills" id="role-pills">
                    <button type="button" class="role-pill active" data-role="STUDENT">Student</button>
                    <button type="button" class="role-pill" data-role="PARENT">Parent</button>
                    <button type="button" class="role-pill" data-role="TEACHER">Teacher</button>
                    <button type="button" class="role-pill" data-role="SCHOOL_ADMIN">School Admin</button>
                </div>

                <form id="login-form" novalidate>
                    <div class="form-group">
                        <label class="form-label" for="login-identifier">Registration Number / Username</label>
                        <input id="login-identifier" class="form-control" type="text" required
                               placeholder="VU-SF-1024 — Your code tells us your school" autocomplete="username">
                    </div>

                    <div class="form-group">
                        <label class="form-label" for="login-password">Password</label>
                        <div class="input-with-action">
                            <input id="login-password" class="form-control" type="password" required
                                   placeholder="Enter your password" autocomplete="current-password">
                            <button type="button" id="toggle-pwd" class="input-action-btn" aria-label="Show password">👁️</button>
                        </div>
                    </div>

                    <div style="display:flex;justify-content:space-between;align-items:center;margin:8px 0 18px;font-size:0.86rem;">
                        <label style="display:flex;align-items:center;gap:6px;cursor:pointer;">
                            <input type="checkbox" id="remember-me"> Remember Me
                        </label>
                        <a href="#" id="forgot-pwd-link" style="color:#0d47a1;font-weight:600;text-decoration:none;">Forgot Password?</a>
                    </div>

                    <button type="submit" id="btn-login-submit" class="btn btn-primary btn-block">Login</button>
                </form>

                <p class="login-footer-note">
                    After login, you will be taken directly to your school dashboard.
                </p>

                <div style="margin-top:16px;padding-top:14px;border-top:1px solid #e5ecf4;text-align:center;">
                    <p style="margin:0 0 8px;font-size:0.78rem;color:#6c7f99;">
                        Exploring UI before starting PostgreSQL? Launch clearly labeled Preview Mode:
                    </p>
                    <div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:center;">
                        <button type="button" class="btn btn-ghost btn-sm demo-btn" data-demo="SUPER_ADMIN">Preview Super Admin</button>
                        <button type="button" class="btn btn-ghost btn-sm demo-btn" data-demo="SCHOOL_ADMIN">Preview School Admin</button>
                        <button type="button" class="btn btn-ghost btn-sm demo-btn" data-demo="TEACHER">Preview Teacher</button>
                        <button type="button" class="btn btn-ghost btn-sm demo-btn" data-demo="STUDENT">Preview Student</button>
                        <button type="button" class="btn btn-ghost btn-sm demo-btn" data-demo="PARENT">Preview Parent</button>
                    </div>
                </div>
            </div>

            <div class="super-admin-switch">
                <button type="button" id="btn-toggle-sa">Platform Owner Sign-In</button>
            </div>

            <div class="login-bottom-slogan">
                Star Platform &bull; Learn &bull; Manage &bull; Excel
            </div>
        </div>
    `;

    // Role pills (Student, Parent, Teacher, School Admin all live)
    app.querySelectorAll(".role-pill").forEach(btn => {
        btn.addEventListener("click", () => {
            selectedRole = btn.dataset.role;
            app.querySelectorAll(".role-pill").forEach(b => b.classList.remove("active"));
            btn.classList.add("active");
            const idInput = document.getElementById("login-identifier");
            if (idInput && !superAdminMode) {
                idInput.placeholder = selectedRole === "PARENT"
                    ? "parent@school.ug — Sign in with your linked Parent account"
                    : "VU-SF-1024 — Your code tells us your school";
            }
        });
    });

    // Toggle Super Admin login mode (keeps Super Admin hidden from normal school login pills)
    document.getElementById("btn-toggle-sa").addEventListener("click", (e) => {
        superAdminMode = !superAdminMode;
        document.getElementById("role-pills").style.display = superAdminMode ? "none" : "grid";
        document.getElementById("login-heading").textContent = superAdminMode ? "Platform Administration" : "Welcome Back";
        document.getElementById("login-sub").textContent = superAdminMode ? "STAR PLATFORM Owner Sign-In" : "Log in to your school";
        document.getElementById("login-identifier").placeholder = superAdminMode
            ? "owner@starplatform.ug"
            : "VU-SF-1024 — Your code tells us your school";
        e.target.textContent = superAdminMode ? "Back to School Login" : "Platform Owner Sign-In";
    });

    // Toggle password visibility
    document.getElementById("toggle-pwd").addEventListener("click", () => {
        const input = document.getElementById("login-password");
        input.type = input.type === "password" ? "text" : "password";
    });

    document.getElementById("forgot-pwd-link").addEventListener("click", (e) => {
        e.preventDefault();
        showModal({
            type: "info",
            title: "Password Recovery",
            message: "Contact your School Administrator or use POST /api/v1/auth/forgot-password once email delivery is configured."
        });
    });

    // Real backend login
    document.getElementById("login-form").addEventListener("submit", async (e) => {
        e.preventDefault();
        const identifier = document.getElementById("login-identifier").value.trim();
        const password = document.getElementById("login-password").value;
        const rememberMe = document.getElementById("remember-me").checked;

        if (!identifier || !password) {
            showToast("Please enter both your Registration Number/Email and Password.", "error");
            return;
        }

        const btn = document.getElementById("btn-login-submit");
        btn.disabled = true;
        btn.textContent = "Signing in...";

        try {
            const res = await apiRequest("/auth/login", {
                method: "POST",
                body: JSON.stringify({
                    identifier,
                    password,
                    clientType: "WEB",
                    deviceName: navigator.userAgent.slice(0, 120)
                })
            });
            authStore.setSession(res.data, false, rememberMe);
            showToast("Login successful! Redirecting to your dashboard...", "success");
            onLoginSuccess();
        } catch (err) {
            showModal({
                type: "danger",
                title: "Sign-In Failed",
                message: err.message || "Could not connect to STAR PLATFORM backend at " + APP_CONFIG.API_BASE_URL
            });
        } finally {
            btn.disabled = false;
            btn.textContent = "Login";
        }
    });

    // Clearly-labeled UI Preview Mode buttons
    app.querySelectorAll(".demo-btn").forEach(btn => {
        btn.addEventListener("click", () => {
            const role = btn.dataset.demo;
            authStore.setSession(buildPreviewSession(role), true, false);
            showToast(`Opened ${role.replace("_", " ")} UI Preview Mode`, "info");
            onLoginSuccess();
        });
    });
}

function buildPreviewSession(role) {
    const sampleSchool = {
        id: "demo-ttjs-id",
        code: "TTJS",
        name: "T & T Junior School",
        type: "PRIMARY",
        motto: "Together for Academic Excellence",
        district: "Kampala",
        countryCode: "UG",
        email: "info@ttjuniorschool.ac.ug",
        phoneNumber: "+256 700 123 456",
        website: "www.ttjuniorschool.ac.ug"
    };

    if (role === "SUPER_ADMIN") {
        return {
            accessToken: "DEMO_PREVIEW_TOKEN",
            refreshToken: null,
            user: {
                id: "demo-sa",
                firstName: "Simon",
                lastName: "Ssewakiryanga",
                email: "owner@starplatform.ug",
                superAdmin: true,
                roles: ["SUPER_ADMIN"],
                permissions: ["platform.dashboard.view", "institution.create", "institution.manage", "audit.read"],
                institutionId: null,
                institution: null
            }
        };
    }

    const profiles = {
        SCHOOL_ADMIN: { firstName: "Admin", lastName: "T&T", email: "admin@ttjuniorschool.ac.ug", roles: ["SCHOOL_ADMIN"] },
        TEACHER: { firstName: "Mr. Peter", lastName: "Ssekitto", email: "peter.ssekitto@ttschool.ac.ug", roles: ["TEACHER"] },
        STUDENT: { firstName: "Nankinga", lastName: "Grace", email: "nankinga.grace@ttschool.ac.ug", roles: ["STUDENT"] },
        PARENT: { firstName: "Simon", lastName: "Parent", email: "parent@ttjuniorschool.ac.ug", roles: ["PARENT"] }
    };
    const p = profiles[role] || profiles.SCHOOL_ADMIN;
    return {
        accessToken: "DEMO_PREVIEW_TOKEN",
        refreshToken: null,
        user: {
            id: "demo-" + role.toLowerCase(),
            firstName: p.firstName,
            lastName: p.lastName,
            email: p.email,
            superAdmin: false,
            roles: p.roles,
            permissions: [],
            institutionId: sampleSchool.id,
            institution: sampleSchool
        }
    };
}
