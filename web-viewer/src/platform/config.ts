/**
 * Runtime configuration for InkFlow Reader (Web & Tauri v2 Desktop).
 * Uses Vite env overrides when provided, falling back to the live production Worker
 * and public Google Web OAuth Client ID (no secrets live in frontend code).
 */

export const SYNC_WORKER_URL: string = (
  import.meta.env?.VITE_SYNC_WORKER_URL ||
  "https://inkflow-sync.inkflow-sync-worker.workers.dev"
).replace(/\/+$/, "");

export const GOOGLE_WEB_CLIENT_ID: string =
  import.meta.env?.VITE_GOOGLE_WEB_CLIENT_ID ||
  "662174002466-1v983cms7h167bnp03smaio7o4mcjj80.apps.googleusercontent.com";

export const APP_VERSION = "2026.12.22";

export function isTauriRuntime(): boolean {
  if (typeof window === "undefined") return false;
  const w = window as unknown as Record<string, unknown>;
  return Boolean(w.__TAURI_INTERNALS__ || w.__TAURI__);
}

export function getRuntimeLabel(): "Tauri Desktop" | "Web Reader" {
  return isTauriRuntime() ? "Tauri Desktop" : "Web Reader";
}
