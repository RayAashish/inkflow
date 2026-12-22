/**
 * Tauri v2 Desktop Adapter Blueprint.
 *
 * The React SPA already works inside Tauri v2's webview using IndexedDB with zero changes.
 * When you want native disk caching inside `AppData/inkflow-cache` or OS-native keyring storage,
 * install `@tauri-apps/plugin-fs` and `@tauri-apps/plugin-store` and swap `defaultStorage`
 * for `createTauriStorage()` below.
 */

import { isTauriRuntime } from "./config";
import type { CachedBlobEntry, PlatformStorage } from "./storage";
import { defaultStorage } from "./storage";

export function createTauriStorage(): PlatformStorage {
  if (!isTauriRuntime()) {
    return defaultStorage;
  }

  // Fallback to IndexedDB inside Tauri until native Rust plugins are added in src-tauri.
  // See `TAURI_READINESS.md` for the exact 20-line plugin-fs & plugin-store hookup.
  return {
    kvGet: <T>(key: string) => defaultStorage.kvGet<T>(key),
    kvSet: <T>(key: string, value: T) => defaultStorage.kvSet<T>(key, value),
    kvDelete: (key: string) => defaultStorage.kvDelete(key),
    blobGet: (objKey: string) => defaultStorage.blobGet(objKey),
    blobSet: (objKey: string, entry: CachedBlobEntry) => defaultStorage.blobSet(objKey, entry),
    blobDelete: (objKey: string) => defaultStorage.blobDelete(objKey),
    clearAll: () => defaultStorage.clearAll(),
  };
}
