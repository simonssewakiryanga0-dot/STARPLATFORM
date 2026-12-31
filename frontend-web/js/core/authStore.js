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
            const localRaw = localStorage.getItem(STORAGE_KEY);
            if (localRaw) {
                this._rememberMe = true;
                return JSON.parse(localRaw);
            }
            const sessionRaw = sessionStorage.getItem(STORAGE_KEY);
            this._rememberMe = false;
            return sessionRaw ? JSON.parse(sessionRaw) : null;
        } catch {
            this._rememberMe = false;
            return null;
        }
    }

    isRemembered() {
        return Boolean(this._rememberMe);
    }

    setSession(authResponse, isDemoMode = false, rememberMe = undefined) {
        const persist = rememberMe === undefined ? Boolean(this._rememberMe) : Boolean(rememberMe);
        this._rememberMe = persist;
        this.state = {
            accessToken: authResponse.accessToken,
            refreshToken: authResponse.refreshToken,
            user: authResponse.user,
            isDemoMode
        };
        const serialized = JSON.stringify(this.state);
        if (persist) {
            localStorage.setItem(STORAGE_KEY, serialized);
            sessionStorage.removeItem(STORAGE_KEY);
        } else {
            sessionStorage.setItem(STORAGE_KEY, serialized);
            localStorage.removeItem(STORAGE_KEY);
        }
    }

    clear() {
        this.state = null;
        this._rememberMe = false;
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
