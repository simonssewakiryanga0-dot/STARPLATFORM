import AsyncStorage from "@react-native-async-storage/async-storage";
import { API_BASE_URL, getStoredAccessToken } from "../api/starApi";

const QUEUE_KEY = "star_platform_mobile_offline_queue_v1";
const MAX_RETRIES = 5;

const EXCLUDED_PREFIXES = [
  "/auth/",
  "/ai/chat",
  "/sync/batches",
  "/payments/",
  "/webhooks/",
];

export interface QueuedMobileMutation {
  id: string;
  path: string;
  method: "POST" | "PUT" | "PATCH";
  body?: unknown;
  attempts: number;
  nextRetryAt: number;
  lastError?: string | null;
  createdAt: string;
}

export function isMobileQueueEligible(path: string, method: string): boolean {
  const upper = method.toUpperCase();
  if (!["POST", "PUT", "PATCH"].includes(upper)) {
    return false;
  }
  const normalized = path.startsWith("/") ? path : `/${path}`;
  return !EXCLUDED_PREFIXES.some((p) => normalized.startsWith(p));
}

export async function listQueuedMobileMutations(): Promise<QueuedMobileMutation[]> {
  try {
    const raw = await AsyncStorage.getItem(QUEUE_KEY);
    const parsed = raw ? (JSON.parse(raw) as QueuedMobileMutation[]) : [];
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

async function saveQueue(items: QueuedMobileMutation[]): Promise<void> {
  try {
    await AsyncStorage.setItem(QUEUE_KEY, JSON.stringify(items));
  } catch {
    // Ignore storage quota errors
  }
}

export async function enqueueMobileMutation(
  path: string,
  method: "POST" | "PUT" | "PATCH",
  body?: unknown
): Promise<QueuedMobileMutation | null> {
  if (!isMobileQueueEligible(path, method)) {
    return null;
  }
  const items = await listQueuedMobileMutations();
  const entry: QueuedMobileMutation = {
    id: `mob-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
    path,
    method,
    body,
    attempts: 0,
    nextRetryAt: 0,
    createdAt: new Date().toISOString(),
  };
  items.push(entry);
  await saveQueue(items);
  return entry;
}

export async function flushMobileOfflineQueue(): Promise<{
  synced: number;
  failed: number;
  remaining: number;
}> {
  const token = await getStoredAccessToken();
  const items = await listQueuedMobileMutations();
  if (!token || items.length === 0) {
    return { synced: 0, failed: 0, remaining: items.length };
  }

  let synced = 0;
  let failed = 0;
  const remaining: QueuedMobileMutation[] = [];
  const now = Date.now();

  for (const item of items) {
    if (item.nextRetryAt > now) {
      remaining.push(item);
      continue;
    }
    try {
      const headers: Record<string, string> = {
        Accept: "application/json",
        Authorization: `Bearer ${token}`,
        "Idempotency-Key": item.id,
      };
      if (item.body !== undefined) {
        headers["Content-Type"] = "application/json";
      }
      const res = await fetch(`${API_BASE_URL}${item.path}`, {
        method: item.method,
        headers,
        body: item.body !== undefined ? JSON.stringify(item.body) : undefined,
      });

      if (res.ok) {
        synced++;
        continue;
      }

      if (res.status >= 400 && res.status < 500 && res.status !== 408 && res.status !== 429) {
        failed++;
        continue;
      }

      throw new Error(`HTTP ${res.status}`);
    } catch (err: unknown) {
      const attempts = item.attempts + 1;
      if (attempts >= MAX_RETRIES) {
        failed++;
      } else {
        const backoffMs = Math.min(60_000, 1000 * Math.pow(2, attempts));
        remaining.push({
          ...item,
          attempts,
          nextRetryAt: Date.now() + backoffMs,
          lastError: err instanceof Error ? err.message : "Network error",
        });
      }
    }
  }

  await saveQueue(remaining);
  return { synced, failed, remaining: remaining.length };
}
