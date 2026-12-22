/**
 * Cross-platform storage abstraction.
 * Web & default Tauri webview use IndexedDB; desktop builds can swap in `tauriAdapter.ts`
 * backed by `@tauri-apps/plugin-store` and `@tauri-apps/plugin-fs` without touching UI code.
 */

export interface CachedBlobEntry {
  bytes: Uint8Array;
  sha256: string | null;
  rev: number;
  cachedAt: number;
}

export interface PlatformStorage {
  kvGet<T>(key: string): Promise<T | null>;
  kvSet<T>(key: string, value: T): Promise<void>;
  kvDelete(key: string): Promise<void>;
  blobGet(objKey: string): Promise<CachedBlobEntry | null>;
  blobSet(objKey: string, entry: CachedBlobEntry): Promise<void>;
  blobDelete(objKey: string): Promise<void>;
  clearAll(): Promise<void>;
}

const DB_NAME = "InkFlowReaderDB";
const DB_VERSION = 2;
const KV_STORE = "kv";
const BLOB_STORE = "blobs";

let dbPromise: Promise<IDBDatabase> | null = null;

function openDb(): Promise<IDBDatabase> {
  if (dbPromise) return dbPromise;
  dbPromise = new Promise<IDBDatabase>((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(KV_STORE)) {
        db.createObjectStore(KV_STORE);
      }
      if (!db.objectStoreNames.contains(BLOB_STORE)) {
        db.createObjectStore(BLOB_STORE);
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => {
      dbPromise = null;
      reject(req.error);
    };
  });
  return dbPromise;
}

class IndexedDbStorage implements PlatformStorage {
  async kvGet<T>(key: string): Promise<T | null> {
    try {
      const db = await openDb();
      return await new Promise<T | null>((resolve, reject) => {
        const tx = db.transaction(KV_STORE, "readonly");
        const req = tx.objectStore(KV_STORE).get(key);
        req.onsuccess = () => resolve((req.result as T | undefined) ?? null);
        req.onerror = () => reject(req.error);
      });
    } catch {
      return null;
    }
  }

  async kvSet<T>(key: string, value: T): Promise<void> {
    try {
      const db = await openDb();
      await new Promise<void>((resolve, reject) => {
        const tx = db.transaction(KV_STORE, "readwrite");
        const req = tx.objectStore(KV_STORE).put(value, key);
        req.onsuccess = () => resolve();
        req.onerror = () => reject(req.error);
      });
    } catch {
      // Non-fatal in private browsing modes with restricted storage
    }
  }

  async kvDelete(key: string): Promise<void> {
    try {
      const db = await openDb();
      await new Promise<void>((resolve, reject) => {
        const tx = db.transaction(KV_STORE, "readwrite");
        const req = tx.objectStore(KV_STORE).delete(key);
        req.onsuccess = () => resolve();
        req.onerror = () => reject(req.error);
      });
    } catch {
      // ignore
    }
  }

  async blobGet(objKey: string): Promise<CachedBlobEntry | null> {
    try {
      const db = await openDb();
      return await new Promise<CachedBlobEntry | null>((resolve, reject) => {
        const tx = db.transaction(BLOB_STORE, "readonly");
        const req = tx.objectStore(BLOB_STORE).get(objKey);
        req.onsuccess = () => {
          const val = req.result as
            | { bytes: ArrayBuffer | Uint8Array; sha256: string | null; rev: number; cachedAt: number }
            | undefined;
          if (!val) {
            resolve(null);
            return;
          }
          const bytes = val.bytes instanceof Uint8Array ? val.bytes : new Uint8Array(val.bytes);
          resolve({ bytes, sha256: val.sha256, rev: val.rev, cachedAt: val.cachedAt });
        };
        req.onerror = () => reject(req.error);
      });
    } catch {
      return null;
    }
  }

  async blobSet(objKey: string, entry: CachedBlobEntry): Promise<void> {
    try {
      const db = await openDb();
      const copy = new Uint8Array(entry.bytes);
      await new Promise<void>((resolve, reject) => {
        const tx = db.transaction(BLOB_STORE, "readwrite");
        const req = tx.objectStore(BLOB_STORE).put(
          {
            bytes: copy,
            sha256: entry.sha256,
            rev: entry.rev,
            cachedAt: entry.cachedAt,
          },
          objKey
        );
        req.onsuccess = () => resolve();
        req.onerror = () => reject(req.error);
      });
    } catch {
      // ignore
    }
  }

  async blobDelete(objKey: string): Promise<void> {
    try {
      const db = await openDb();
      await new Promise<void>((resolve, reject) => {
        const tx = db.transaction(BLOB_STORE, "readwrite");
        const req = tx.objectStore(BLOB_STORE).delete(objKey);
        req.onsuccess = () => resolve();
        req.onerror = () => reject(req.error);
      });
    } catch {
      // ignore
    }
  }

  async clearAll(): Promise<void> {
    try {
      const db = await openDb();
      await new Promise<void>((resolve, reject) => {
        const tx = db.transaction([KV_STORE, BLOB_STORE], "readwrite");
        tx.objectStore(KV_STORE).clear();
        tx.objectStore(BLOB_STORE).clear();
        tx.oncomplete = () => resolve();
        tx.onerror = () => reject(tx.error);
      });
    } catch {
      // ignore
    }
  }
}

export const defaultStorage: PlatformStorage = new IndexedDbStorage();
