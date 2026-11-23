/**
 * STAR PLATFORM Web Configuration
 * Connects to the centralized Spring Boot REST API (/api/v1).
 */
export const APP_CONFIG = {
    API_BASE_URL: window.STAR_API_URL || "http://localhost:8080/api/v1",
    BRAND_LOGO_PATH: "assets/brand/star-platform-logo.jpg",
    PLATFORM_NAME: "STAR PLATFORM",
    SLOGAN: "Learn • Manage • Excel"
};
