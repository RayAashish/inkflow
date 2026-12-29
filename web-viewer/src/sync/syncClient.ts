/**
 * STRICTLY READ-ONLY Cloudflare Worker + R2 Live Sync Client.
 *
 * Security & $0.00 Free-Tier Guardrail:
 * - Only issues `GET /v1/quota`, `GET /v1/changes`, `GET /v1/objects/...`,
 *   and `POST /v1/ws-ticket` (solely to upgrade a read-only live WebSocket delta stream).
 * - Never sends `PUT` or `DELETE`.
 * - Caches every object in IndexedDB keyed by `objKey` + `sha256` so repeated opens
 *   and reloads spend 0 R2 Class B operations.
 */

import { SYNC_WORKER_URL } from "../platform/config";
import type { PlatformStorage } from "../platform/storage";
import type {
  GoogleUserSession,
  SyncChangesResponse,
  SyncLibrarySnapshot,
  SyncQuotaStatus,
  SyncWsTicketResponse,
  WsDeltaMessage,
} from "../types/models";

const KV_SESSION = "auth.session";
const LS_SESSION_BACKUP_KEY = "inkflow-reader-session-v1";
const KV_SNAPSHOT = "sync.librarySnapshot";
const KV_CURRENT_REV = "sync.currentRev";
const KV_OBJ_HASH_MAP = "sync.objHashes";

export function isPersistentReaderToken(token: string): boolean {
  return token.startsWith("ifsr_") && token.length >= 32;
}

function readLocalSessionBackup(): GoogleUserSession | null {
  try {
    if (typeof localStorage === "undefined") return null;
    const raw = localStorage.getItem(LS_SESSION_BACKUP_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as GoogleUserSession;
    return parsed?.idToken && parsed?.email ? parsed : null;
  } catch {
    return null;
  }
}

function writeLocalSessionBackup(session: GoogleUserSession | null): void {
  try {
    if (typeof localStorage === "undefined") return;
    if (session) {
      localStorage.setItem(LS_SESSION_BACKUP_KEY, JSON.stringify(session));
    } else {
      localStorage.removeItem(LS_SESSION_BACKUP_KEY);
    }
  } catch {
    // Non-fatal in strict private browsing modes
  }
}

export class SyncApiError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

export function decodeGoogleIdToken(idToken: string): GoogleUserSession | null {
  try {
    const parts = idToken.split(".");
    if (parts.length < 2) return null;
    const base64 = parts[1].replace(/-/g, "+").replace(/_/g, "/");
    const padded = base64 + "=".repeat((4 - (base64.length % 4)) % 4);
    const payload = JSON.parse(atob(padded)) as {
      email?: string;
      name?: string;
      picture?: string;
      exp?: number;
    };
    if (!payload.email) return null;
    return {
      idToken,
      email: payload.email,
      name: payload.name || payload.email.split("@")[0],
      picture: payload.picture || null,
      expMs: (payload.exp ?? 0) * 1000,
    };
  } catch {
    return null;
  }
}

export class ReadOnlySyncClient {
  private baseUrl: string;
  private storage: PlatformStorage;
  private idToken: string | null = null;
  private objHashes: Record<string, string> = {};
  private knownCurrentRev = 0;

  constructor(storage: PlatformStorage, baseUrl = SYNC_WORKER_URL) {
    this.storage = storage;
    this.baseUrl = baseUrl.replace(/\/+$/, "");
  }

  setIdToken(token: string | null): void {
    this.idToken = token;
  }

  async loadPersistedSession(): Promise<GoogleUserSession | null> {
    const idbSession = await this.storage.kvGet<GoogleUserSession>(KV_SESSION);
    const lsSession = readLocalSessionBackup();
    const chosen =
      idbSession && lsSession
        ? isPersistentReaderToken(idbSession.idToken) && !isPersistentReaderToken(lsSession.idToken)
          ? idbSession
          : isPersistentReaderToken(lsSession.idToken) && !isPersistentReaderToken(idbSession.idToken)
            ? lsSession
            : idbSession.expMs >= lsSession.expMs
              ? idbSession
              : lsSession
        : idbSession ?? lsSession;
    if (!chosen) return null;
    this.idToken = chosen.idToken;
    // Keep both stores mirrored so reload stays instant even if one store is slow/cleared
    if (!idbSession) void this.storage.kvSet(KV_SESSION, chosen);
    if (!lsSession) writeLocalSessionBackup(chosen);
    return chosen;
  }

  loadPersistedSessionSync(): GoogleUserSession | null {
    const s = readLocalSessionBackup();
    if (!s) return null;
    this.idToken = s.idToken;
    return s;
  }

  async saveSession(session: GoogleUserSession | null): Promise<void> {
    if (session) {
      this.idToken = session.idToken;
      writeLocalSessionBackup(session);
      await this.storage.kvSet(KV_SESSION, session);
    } else {
      this.idToken = null;
      writeLocalSessionBackup(null);
      await this.storage.kvDelete(KV_SESSION);
    }
  }

  /**
   * Exchanges a short-lived (1-hour) Google ID token for a strictly read-only
   * 90-day InkFlow Reader session issued by our own Cloudflare Worker (works even in Brave
   * with Shields blocking 3rd-party Google cookies).
   */
  async exchangeForPersistentSession(
    googleIdToken: string,
    fallbackSession: GoogleUserSession
  ): Promise<GoogleUserSession> {
    const res = await fetch(`${this.baseUrl}/v1/auth/session`, {
      method: "POST",
      headers: { Authorization: `Bearer ${googleIdToken}` },
    });
    if (!res.ok) {
      throw new SyncApiError(res.status, await this.readErrorText(res));
    }
    const data = (await res.json()) as {
      sessionToken?: string;
      expiresAt?: number;
      email?: string;
      name?: string;
      picture?: string | null;
    };
    if (!data.sessionToken) {
      throw new SyncApiError(500, "Server did not return a persistent session token.");
    }
    const persistent: GoogleUserSession = {
      idToken: data.sessionToken,
      email: data.email || fallbackSession.email,
      name: data.name || fallbackSession.name,
      picture: data.picture ?? fallbackSession.picture,
      expMs: Number(data.expiresAt || Date.now() + 90 * 24 * 60 * 60 * 1000),
      sessionKind: "reader_session",
    };
    await this.saveSession(persistent);
    return persistent;
  }

  async revokePersistentSession(): Promise<void> {
    const token = this.idToken;
    if (!token || !isPersistentReaderToken(token)) return;
    try {
      await fetch(`${this.baseUrl}/v1/auth/logout`, {
        method: "POST",
        headers: { Authorization: `Bearer ${token}` },
      });
    } catch {
      // Best-effort server revocation; local storage is always cleared by caller
    }
  }

  async loadCachedState(): Promise<{
    snapshot: SyncLibrarySnapshot | null;
    currentRev: number;
    objHashes: Record<string, string>;
  }> {
    const [snapshot, rev, hashes] = await Promise.all([
      this.storage.kvGet<SyncLibrarySnapshot>(KV_SNAPSHOT),
      this.storage.kvGet<number>(KV_CURRENT_REV),
      this.storage.kvGet<Record<string, string>>(KV_OBJ_HASH_MAP),
    ]);
    this.knownCurrentRev = rev ?? 0;
    this.objHashes = hashes ?? {};
    return { snapshot, currentRev: this.knownCurrentRev, objHashes: this.objHashes };
  }

  async saveCachedSnapshot(snapshot: SyncLibrarySnapshot): Promise<void> {
    await this.storage.kvSet(KV_SNAPSHOT, snapshot);
  }

  getKnownHash(objKey: string): string | null {
    return this.objHashes[objKey] ?? null;
  }

  private authHeaders(): HeadersInit {
    if (!this.idToken) {
      throw new SyncApiError(401, "Sign in with Google to access your notes.");
    }
    return { Authorization: `Bearer ${this.idToken}` };
  }

  private encodeObjectPath(objKey: string): string {
    return objKey
      .split("/")
      .filter(Boolean)
      .map((seg) => encodeURIComponent(seg))
      .join("/");
  }

  async fetchQuota(): Promise<SyncQuotaStatus> {
    const res = await fetch(`${this.baseUrl}/v1/quota`, {
      method: "GET",
      headers: this.authHeaders(),
    });
    if (!res.ok) {
      throw new SyncApiError(res.status, await this.readErrorText(res));
    }
    return (await res.json()) as SyncQuotaStatus;
  }

  async fetchChanges(sinceRev = this.knownCurrentRev): Promise<SyncChangesResponse> {
    let cursor = sinceRev;
    let latestRev = sinceRev;
    const allChanges: SyncChangesResponse["changes"] = [];
    let hasMore = true;

    while (hasMore) {
      const res = await fetch(
        `${this.baseUrl}/v1/changes?sinceRev=${encodeURIComponent(cursor)}&limit=250`,
        {
          method: "GET",
          headers: this.authHeaders(),
        }
      );
      if (!res.ok) {
        throw new SyncApiError(res.status, await this.readErrorText(res));
      }
      const page = (await res.json()) as SyncChangesResponse;
      latestRev = Math.max(latestRev, page.currentRev);
      for (const ch of page.changes) {
        allChanges.push(ch);
        cursor = Math.max(cursor, ch.rev);
        if (ch.op === "DELETE") {
          delete this.objHashes[ch.obj_key];
          await this.storage.blobDelete(ch.obj_key);
        } else if (ch.sha256) {
          this.objHashes[ch.obj_key] = ch.sha256;
        }
      }
      hasMore = Boolean(page.hasMore && page.changes.length > 0);
    }

    this.knownCurrentRev = latestRev;
    await Promise.all([
      this.storage.kvSet(KV_CURRENT_REV, latestRev),
      this.storage.kvSet(KV_OBJ_HASH_MAP, this.objHashes),
    ]);

    return {
      currentRev: latestRev,
      changes: allChanges,
      hasMore: false,
    };
  }

  /**
   * Downloads an object only if missing locally or its sha256 differs from the latest D1 rev.
   * Uses `forceRefresh` only when explicitly requested (e.g., library.json after a delta).
   */
  async fetchObjectBytes(
    objKey: string,
    expectedSha256?: string | null,
    forceRefresh = false
  ): Promise<Uint8Array> {
    const cached = await this.storage.blobGet(objKey);
    const targetHash = expectedSha256 ?? this.objHashes[objKey] ?? null;

    if (!forceRefresh && cached) {
      if (!targetHash || cached.sha256 === targetHash) {
        return cached.bytes;
      }
    }

    const url = `${this.baseUrl}/v1/objects/${this.encodeObjectPath(objKey)}`;
    const res = await fetch(url, {
      method: "GET",
      headers: this.authHeaders(),
    });

    if (!res.ok) {
      // Fall back to stale cached bytes if offline / rate-limited / guard triggered
      if (cached && (res.status === 429 || res.status >= 500)) {
        return cached.bytes;
      }
      throw new SyncApiError(res.status, await this.readErrorText(res));
    }

    const bytes = new Uint8Array(await res.arrayBuffer());
    const sha256 = res.headers.get("X-InkFlow-Sha256") || targetHash;
    const revHeader = Number(res.headers.get("X-InkFlow-Rev") || "0");

    if (sha256) {
      this.objHashes[objKey] = sha256;
      await this.storage.kvSet(KV_OBJ_HASH_MAP, this.objHashes);
    }

    await this.storage.blobSet(objKey, {
      bytes,
      sha256: sha256 ?? null,
      rev: Number.isFinite(revHeader) ? revHeader : this.knownCurrentRev,
      cachedAt: Date.now(),
    });

    return bytes;
  }

  async fetchLibrarySnapshot(forceRefresh = false): Promise<SyncLibrarySnapshot | null> {
    try {
      const bytes = await this.fetchObjectBytes("meta/library.json", null, forceRefresh);
      const parsed = JSON.parse(new TextDecoder("utf-8").decode(bytes)) as SyncLibrarySnapshot;
      if (parsed && Array.isArray(parsed.notebooks)) {
        await this.storage.kvSet(KV_SNAPSHOT, parsed);
        return parsed;
      }
      return null;
    } catch (err) {
      if (err instanceof SyncApiError && err.status === 404) {
        return null;
      }
      throw err;
    }
  }

  async requestWsTicket(): Promise<SyncWsTicketResponse> {
    const res = await fetch(`${this.baseUrl}/v1/ws-ticket`, {
      method: "POST",
      headers: this.authHeaders(),
    });
    if (!res.ok) {
      throw new SyncApiError(res.status, await this.readErrorText(res));
    }
    return (await res.json()) as SyncWsTicketResponse;
  }

  /**
   * Opens a live WebSocket Hibernation connection to receive real-time delta notifications.
   * Returns a disposer function that closes the socket cleanly.
   */
  openLiveSocket(callbacks: {
    onConnected: () => void;
    onDelta: (msg: WsDeltaMessage) => void;
    onDisconnected: () => void;
    onAuthExpired: () => void;
  }): () => void {
    let closed = false;
    let ws: WebSocket | null = null;
    let retryTimer: number | null = null;
    let pingTimer: number | null = null;
    let attempt = 0;

    const cleanupTimers = () => {
      if (retryTimer !== null) {
        window.clearTimeout(retryTimer);
        retryTimer = null;
      }
      if (pingTimer !== null) {
        window.clearInterval(pingTimer);
        pingTimer = null;
      }
    };

    const connect = async () => {
      if (closed || !this.idToken) return;
      try {
        const { ticket } = await this.requestWsTicket();
        if (closed) return;
        const wsBase = this.baseUrl.replace(/^http/i, "ws");
        ws = new WebSocket(`${wsBase}/v1/ws?ticket=${encodeURIComponent(ticket)}`);

        ws.onopen = () => {
          attempt = 0;
          callbacks.onConnected();
          pingTimer = window.setInterval(() => {
            if (ws && ws.readyState === WebSocket.OPEN) {
              ws.send("ping");
            }
          }, 28_000);
        };

        ws.onmessage = (evt) => {
          try {
            const msg = JSON.parse(String(evt.data)) as WsDeltaMessage;
            if (msg.type === "delta") {
              if (msg.objKey) {
                if (msg.op === "DELETE") {
                  delete this.objHashes[msg.objKey];
                  void this.storage.blobDelete(msg.objKey);
                } else if (msg.sha256) {
                  this.objHashes[msg.objKey] = msg.sha256;
                }
              }
              callbacks.onDelta(msg);
            }
          } catch {
            // ignore non-JSON frame
          }
        };

        ws.onclose = () => {
          cleanupTimers();
          if (closed) return;
          callbacks.onDisconnected();
          const backoffMs = Math.min(30_000, 1500 * Math.pow(1.8, attempt++));
          retryTimer = window.setTimeout(() => void connect(), backoffMs);
        };

        ws.onerror = () => {
          ws?.close();
        };
      } catch (err) {
        if (closed) return;
        if (err instanceof SyncApiError && err.status === 401) {
          callbacks.onAuthExpired();
          return;
        }
        callbacks.onDisconnected();
        const backoffMs = Math.min(30_000, 2000 * Math.pow(1.8, attempt++));
        retryTimer = window.setTimeout(() => void connect(), backoffMs);
      }
    };

    void connect();

    return () => {
      closed = true;
      cleanupTimers();
      if (ws && ws.readyState <= WebSocket.OPEN) {
        ws.close();
      }
    };
  }

  private async readErrorText(res: Response): Promise<string> {
    try {
      const data = (await res.json()) as { error?: string; message?: string };
      return data.error || data.message || `HTTP ${res.status}`;
    } catch {
      return `HTTP ${res.status}`;
    }
  }
}
