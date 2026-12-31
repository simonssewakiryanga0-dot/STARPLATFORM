const CACHE_NAME = "star-platform-shell-v4";
const APP_SHELL_ASSETS = [
    "./",
    "./index.html",
    "./manifest.json",
    "./css/tokens.css",
    "./css/layout.css",
    "./css/components.css",
    "./css/responsive.css",
    "./js/app.js",
    "./js/core/apiClient.js",
    "./js/core/authStore.js",
    "./js/core/offlineQueue.js",
    "./js/components/floatingFeedbackWidget.js",
    "./js/components/starAiDrawer.js",
    "./assets/brand/star-platform-logo.jpg"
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

// Network-first for static app shell so new portal updates appear immediately without stale cache;
// ALWAYS network-only for /api/ requests to prevent stale or cross-user auth data.
self.addEventListener("fetch", (event) => {
    const url = new URL(event.request.url);
    if (url.pathname.startsWith("/api/") || event.request.method !== "GET") {
        return;
    }
    event.respondWith(
        fetch(event.request)
            .then((networkRes) => {
                if (networkRes && networkRes.ok && url.origin === self.location.origin) {
                    const copy = networkRes.clone();
                    caches.open(CACHE_NAME).then((cache) => cache.put(event.request, copy)).catch(() => {});
                }
                return networkRes;
            })
            .catch(() => caches.match(event.request))
    );
});
