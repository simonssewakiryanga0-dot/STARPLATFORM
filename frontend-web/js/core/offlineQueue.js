import { apiRequest } from "./apiClient.js";

const DB_NAME = "star_platform_offline_v1";
const STORE_NAME = "pending_sync_ops";

/**
 * IndexedDB offline operation queue for low-connectivity school environments (Phase 8).
 * Guarantees unique clientOperationId per queued operation and flushes safely to
 * POST /api/v1/sync/batches once network connectivity is restored.
 */
function openDb() {
    return new Promise((resolve, reject) => {
        const req = indexedDB.open(DB_NAME, 1);
        req.onupgradeneeded = () => {
            const db = req.result;
            if (!db.objectStoreNames.contains(STORE_NAME)) {
                db.createObjectStore(STORE_NAME, { keyPath: "clientOperationId" });
            }
        };
        req.onsuccess = () => resolve(req.result);
        req.onerror = () => reject(req.error);
    });
}

export async function enqueueOfflineOperation({ entityType, operationType, payload, lastKnownServerTimestamp = null }) {
    const db = await openDb();
    const record = {
        clientOperationId: crypto.randomUUID ? crypto.randomUUID() : `op-${Date.now()}-${Math.random().toString(36).slice(2)}`,
        entityType,
        operationType,
        payload,
        clientTimestamp: new Date().toISOString(),
        lastKnownServerTimestamp
    };

    return new Promise((resolve, reject) => {
        const tx = db.transaction(STORE_NAME, "readwrite");
        tx.objectStore(STORE_NAME).put(record);
        tx.oncomplete = () => resolve(record);
        tx.onerror = () => reject(tx.error);
    });
}

export async function listPendingOperations() {
    const db = await openDb();
    return new Promise((resolve, reject) => {
        const tx = db.transaction(STORE_NAME, "readonly");
        const req = tx.objectStore(STORE_NAME).getAll();
        req.onsuccess = () => resolve(req.result || []);
        req.onerror = () => reject(req.error);
    });
}

export async function flushOfflineQueue() {
    if (!navigator.onLine) {
        return { synced: 0, conflicts: 0, offline: true };
    }
    const pending = await listPendingOperations();
    if (pending.length === 0) {
        return { synced: 0, conflicts: 0, offline: false };
    }

    const res = await apiRequest("/sync/batches", {
        method: "POST",
        body: JSON.stringify({ operations: pending })
    });

    const db = await openDb();
    const appliedOrDup = (res.data?.results || [])
        .filter((r) => r.status === "APPLIED" || r.status === "DUPLICATE_IGNORED")
        .map((r) => r.clientOperationId);

    if (appliedOrDup.length > 0) {
        await new Promise((resolve, reject) => {
            const tx = db.transaction(STORE_NAME, "readwrite");
            const store = tx.objectStore(STORE_NAME);
            appliedOrDup.forEach((id) => store.delete(id));
            tx.oncomplete = () => resolve();
            tx.onerror = () => reject(tx.error);
        });
    }

    return {
        synced: res.data?.appliedCount || 0,
        duplicates: res.data?.duplicateCount || 0,
        conflicts: res.data?.conflictCount || 0,
        offline: false
    };
}
