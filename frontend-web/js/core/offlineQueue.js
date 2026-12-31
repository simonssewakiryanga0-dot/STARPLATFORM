import { APP_CONFIG } from "./config.js";
import { authStore } from "./authStore.js";

const DB_NAME = "star_platform_offline_v2";
const SYNC_STORE = "pending_sync_ops";
const MUTATION_STORE = "pending_http_mutations";
const CONFLICT_STORE = "sync_conflict_logs";
const MAX_RETRIES = 5;

let flushing = false;

/**
 * Paths that MUST NEVER be queued offline because they require live auth,
 * live Gemini AI responses, idempotent sync batching itself, or live money movement.
 */
const EXCLUDED_PREFIXES = [
    "/auth/",
    "/ai/chat",
    "/sync/batches",
    "/payments/",
    "/webhooks/"
];

export function isOfflineQueueEligible(path, method = "GET") {
    const upper = String(method || "GET").toUpperCase();
    if (!["POST", "PUT", "PATCH"].includes(upper)) {
        return false;
    }
    const normalized = String(path || "").startsWith("/") ? String(path) : `/${path}`;
    return !EXCLUDED_PREFIXES.some((prefix) => normalized.startsWith(prefix));
}

function notifyQueueChanged(extra = {}) {
    try {
        window.dispatchEvent(new CustomEvent("star:offline-queue-changed", { detail: extra }));
    } catch {
        // Ignore in non-browser environments
    }
}

function openDb() {
    return new Promise((resolve, reject) => {
        const req = indexedDB.open(DB_NAME, 2);
        req.onupgradeneeded = () => {
            const db = req.result;
            if (!db.objectStoreNames.contains(SYNC_STORE)) {
                db.createObjectStore(SYNC_STORE, { keyPath: "clientOperationId" });
            }
            if (!db.objectStoreNames.contains(MUTATION_STORE)) {
                db.createObjectStore(MUTATION_STORE, { keyPath: "id" });
            }
            if (!db.objectStoreNames.contains(CONFLICT_STORE)) {
                db.createObjectStore(CONFLICT_STORE, { keyPath: "id" });
            }
        };
        req.onsuccess = () => resolve(req.result);
        req.onerror = () => reject(req.error);
    });
}

function genId(prefix = "op") {
    return crypto.randomUUID ? crypto.randomUUID() : `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

// ============================================================================
// 1. Direct HTTP Mutation Queue (FIFO + Exponential Backoff + Conflict Logging)
// ============================================================================

export async function enqueueHttpMutation({ path, method, body, createdAt = null }) {
    const db = await openDb();
    const record = {
        id: genId("mut"),
        path,
        method: String(method || "POST").toUpperCase(),
        body: body ?? null,
        attempts: 0,
        nextRetryAt: 0,
        lastError: null,
        createdAt: createdAt || new Date().toISOString()
    };

    await new Promise((resolve, reject) => {
        const tx = db.transaction(MUTATION_STORE, "readwrite");
        tx.objectStore(MUTATION_STORE).put(record);
        tx.oncomplete = () => resolve();
        tx.onerror = () => reject(tx.error);
    });
    notifyQueueChanged({ action: "enqueued", path });
    return record;
}

export async function listPendingHttpMutations() {
    const db = await openDb();
    return new Promise((resolve, reject) => {
        const tx = db.transaction(MUTATION_STORE, "readonly");
        const req = tx.objectStore(MUTATION_STORE).getAll();
        req.onsuccess = () => {
            const list = (req.result || []).sort((a, b) =>
                String(a.createdAt || "").localeCompare(String(b.createdAt || ""))
            );
            resolve(list);
        };
        req.onerror = () => reject(req.error);
    });
}

export async function listConflictLogs() {
    const db = await openDb();
    return new Promise((resolve, reject) => {
        const tx = db.transaction(CONFLICT_STORE, "readonly");
        const req = tx.objectStore(CONFLICT_STORE).getAll();
        req.onsuccess = () => {
            const list = (req.result || []).sort((a, b) =>
                String(b.loggedAt || "").localeCompare(String(a.loggedAt || ""))
            );
            resolve(list);
        };
        req.onerror = () => reject(req.error);
    });
}

export async function clearConflictLog(id) {
    const db = await openDb();
    await new Promise((resolve, reject) => {
        const tx = db.transaction(CONFLICT_STORE, "readwrite");
        tx.objectStore(CONFLICT_STORE).delete(id);
        tx.oncomplete = () => resolve();
        tx.onerror = () => reject(tx.error);
    });
    notifyQueueChanged({ action: "conflict-cleared" });
}

async function saveConflictLog(entry) {
    const db = await openDb();
    await new Promise((resolve, reject) => {
        const tx = db.transaction(CONFLICT_STORE, "readwrite");
        tx.objectStore(CONFLICT_STORE).put({
            id: entry.id || genId("conflict"),
            path: entry.path,
            method: entry.method,
            reason: entry.reason || "Sync failed after retries",
            status: entry.status || null,
            loggedAt: new Date().toISOString()
        });
        tx.oncomplete = () => resolve();
        tx.onerror = () => reject(tx.error);
    });
}

async function deleteHttpMutation(id) {
    const db = await openDb();
    await new Promise((resolve, reject) => {
        const tx = db.transaction(MUTATION_STORE, "readwrite");
        tx.objectStore(MUTATION_STORE).delete(id);
        tx.oncomplete = () => resolve();
        tx.onerror = () => reject(tx.error);
    });
}

async function updateHttpMutation(record) {
    const db = await openDb();
    await new Promise((resolve, reject) => {
        const tx = db.transaction(MUTATION_STORE, "readwrite");
        tx.objectStore(MUTATION_STORE).put(record);
        tx.oncomplete = () => resolve();
        tx.onerror = () => reject(tx.error);
    });
}

// ============================================================================
// 2. Structured /api/v1/sync/batches Queue (backward-compatible)
// ============================================================================

export async function enqueueOfflineOperation({ entityType, operationType, payload, lastKnownServerTimestamp = null }) {
    const db = await openDb();
    const record = {
        clientOperationId: genId("op"),
        entityType,
        operationType,
        payload,
        clientTimestamp: new Date().toISOString(),
        lastKnownServerTimestamp
    };

    await new Promise((resolve, reject) => {
        const tx = db.transaction(SYNC_STORE, "readwrite");
        tx.objectStore(SYNC_STORE).put(record);
        tx.oncomplete = () => resolve();
        tx.onerror = () => reject(tx.error);
    });
    notifyQueueChanged({ action: "sync-op-enqueued" });
    return record;
}

export async function listPendingOperations() {
    const db = await openDb();
    return new Promise((resolve, reject) => {
        const tx = db.transaction(SYNC_STORE, "readonly");
        const req = tx.objectStore(SYNC_STORE).getAll();
        req.onsuccess = () => resolve(req.result || []);
        req.onerror = () => reject(req.error);
    });
}

export async function getOfflineQueueCounts() {
    try {
        const [mutations, ops, conflicts] = await Promise.all([
            listPendingHttpMutations(),
            listPendingOperations(),
            listConflictLogs()
        ]);
        return {
            pending: mutations.length + ops.length,
            conflicts: conflicts.length
        };
    } catch {
        return { pending: 0, conflicts: 0 };
    }
}

/**
 * FIFO flush processor using raw fetch (never re-enters apiClient interception)
 * with exponential backoff retry (2s, 4s, 8s, 16s, 32s) and conflict logging.
 */
export async function flushOfflineQueue({ force = false } = {}) {
    if (!navigator.onLine) {
        return { synced: 0, duplicates: 0, conflicts: 0, offline: true };
    }
    if (flushing) {
        return { synced: 0, duplicates: 0, conflicts: 0, busy: true };
    }
    const token = authStore.getAccessToken();
    if (!token || authStore.isDemoMode()) {
        return { synced: 0, duplicates: 0, conflicts: 0, offline: false };
    }

    flushing = true;
    let synced = 0;
    let duplicates = 0;
    let conflicts = 0;

    try {
        const now = Date.now();
        const mutations = await listPendingHttpMutations();

        for (const mut of mutations) {
            if (!force && mut.nextRetryAt && mut.nextRetryAt > now) {
                continue;
            }
            try {
                const headers = {
                    "Accept": "application/json",
                    "Authorization": `Bearer ${token}`,
                    "X-Request-ID": genId("sync"),
                    "Idempotency-Key": mut.id
                };
                if (mut.body !== null && mut.body !== undefined) {
                    headers["Content-Type"] = "application/json";
                }
                const res = await fetch(`${APP_CONFIG.API_BASE_URL}${mut.path}`, {
                    method: mut.method,
                    headers,
                    body: mut.body !== null && mut.body !== undefined ? mut.body : undefined
                });

                if (res.ok) {
                    await deleteHttpMutation(mut.id);
                    synced++;
                    continue;
                }

                // 4xx conflicts (except 408/429) cannot succeed by blindly retrying
                if (res.status >= 400 && res.status < 500 && res.status !== 408 && res.status !== 429) {
                    let msg = `Server rejected (${res.status})`;
                    try {
                        const errJson = await res.json();
                        if (errJson?.message) msg = errJson.message;
                    } catch {
                        // keep default message
                    }
                    await deleteHttpMutation(mut.id);
                    await saveConflictLog({ id: mut.id, path: mut.path, method: mut.method, status: res.status, reason: msg });
                    conflicts++;
                    continue;
                }

                throw new Error(`HTTP ${res.status}`);
            } catch (err) {
                const attempts = (mut.attempts || 0) + 1;
                if (attempts >= MAX_RETRIES) {
                    await deleteHttpMutation(mut.id);
                    await saveConflictLog({
                        id: mut.id,
                        path: mut.path,
                        method: mut.method,
                        reason: err?.message || "Network error after max retries"
                    });
                    conflicts++;
                } else {
                    const backoffMs = Math.min(60_000, 1000 * Math.pow(2, attempts));
                    await updateHttpMutation({
                        ...mut,
                        attempts,
                        nextRetryAt: Date.now() + backoffMs,
                        lastError: err?.message || "Temporary network failure"
                    });
                }
            }
        }

        // Flush legacy /sync/batches queue
        const pendingOps = await listPendingOperations();
        if (pendingOps.length > 0) {
            const res = await fetch(`${APP_CONFIG.API_BASE_URL}/sync/batches`, {
                method: "POST",
                headers: {
                    "Accept": "application/json",
                    "Content-Type": "application/json",
                    "Authorization": `Bearer ${token}`,
                    "X-Request-ID": genId("batch")
                },
                body: JSON.stringify({ operations: pendingOps })
            });

            if (res.ok) {
                const json = await res.json();
                const db = await openDb();
                const results = json?.data?.results || [];
                const appliedOrDup = results
                    .filter((r) => r.status === "APPLIED" || r.status === "DUPLICATE_IGNORED")
                    .map((r) => r.clientOperationId);
                if (appliedOrDup.length > 0) {
                    await new Promise((resolve, reject) => {
                        const tx = db.transaction(SYNC_STORE, "readwrite");
                        const store = tx.objectStore(SYNC_STORE);
                        appliedOrDup.forEach((id) => store.delete(id));
                        tx.oncomplete = () => resolve();
                        tx.onerror = () => reject(tx.error);
                    });
                }
                synced += json?.data?.appliedCount || 0;
                duplicates += json?.data?.duplicateCount || 0;
                conflicts += json?.data?.conflictCount || 0;
            }
        }
    } finally {
        flushing = false;
        notifyQueueChanged({ action: "flushed", synced, duplicates, conflicts });
    }

    return { synced, duplicates, conflicts, offline: false };
}
