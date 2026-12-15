const STORAGE_KEY = "star_platform_session_v1";

/**
 * Holds authenticated user session, active role, permissions, and own-school branding.
 */
class AuthStore {
    constructor() {
        this.state = this._load();
    }

    _load() {
        try {
            const raw = sessionStorage.getItem(STORAGE_KEY) || localStorage.getItem(STORAGE_KEY);
            return raw ? JSON.parse(raw) : null;
        } catch {
            return null;
        }
    }

    setSession(authResponse, isDemoMode = false, rememberMe = false) {
        this.state = {
            accessToken: authResponse.accessToken,
            refreshToken: authResponse.refreshToken,
            user: authResponse.user,
            isDemoMode
        };
        const serialized = JSON.stringify(this.state);
        if (rememberMe) {
            localStorage.setItem(STORAGE_KEY, serialized);
        } else {
            sessionStorage.setItem(STORAGE_KEY, serialized);
        }
    }

    clear() {
        this.state = null;
        sessionStorage.removeItem(STORAGE_KEY);
        localStorage.removeItem(STORAGE_KEY);
    }

    isAuthenticated() {
        return Boolean(this.state && this.state.user);
    }

    isDemoMode() {
        return Boolean(this.state?.isDemoMode);
    }

    getUser() {
        return this.state?.user || null;
    }

    getAccessToken() {
        return this.state?.accessToken || null;
    }

    getRefreshToken() {
        return this.state?.refreshToken || null;
    }

    getPrimaryRole() {
        const roles = this.state?.user?.roles || [];
        if (this.state?.user?.superAdmin || roles.includes("SUPER_ADMIN")) return "SUPER_ADMIN";
        if (roles.includes("SCHOOL_ADMIN")) return "SCHOOL_ADMIN";
        if (roles.includes("TEACHER") || roles.includes("LECTURER") || roles.includes("INSTRUCTOR")) return "TEACHER";
        if (roles.includes("PARENT")) return "PARENT";
        if (roles.includes("ACCOUNTANT")) return "ACCOUNTANT";
        return "STUDENT";
    }
}

export const authStore = new AuthStore();
