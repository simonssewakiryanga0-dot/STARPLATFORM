const CACHE_NAME = "star-platform-shell-v1";
const APP_SHELL_ASSETS = [
    "./",
    "./index.html",
    "./manifest.json",
    "./css/tokens.css",
    "./css/layout.css",
    "./css/components.css",
    "./css/responsive.css",
    "./assets/brand/star-platform-logo.jpg",
    "./js/app.js",
    "./js/core/config.js",
    "./js/core/apiClient.js",
    "./js/core/authStore.js",
    "./js/core/offlineQueue.js",
    "./js/components/shell.js",
    "./js/components/modal.js",
    "./js/components/toast.js",
    "./js/modules/loginView.js",
    "./js/modules/superAdminViews.js",
    "./js/modules/schoolAdminViews.js",
    "./js/modules/rolePortals.js"
];

self.addEventListener("install", (event) => {
    event.waitUntil(
        caches.open(CACHE_NAME).then((cache) => cache.addAll(APP_SHELL_ASSETS))
    );
    self.skipWaiting();
});

self.addEventListener("activate", (event) => {
    event.waitUntil(
        caches.keys().then((keys) =>
            Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
        )
    );
    self.clients.claim();
});

// Cache-first for static app shell; ALWAYS network-only for /api/ requests to prevent stale or cross-user auth data
self.addEventListener("fetch", (event) => {
    const url = new URL(event.request.url);
    if (url.pathname.startsWith("/api/") || event.request.method !== "GET") {
        return;
    }
    event.respondWith(
        caches.match(event.request).then((cached) => cached || fetch(event.request))
    );
});
