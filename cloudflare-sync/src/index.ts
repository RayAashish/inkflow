/**
 * InkFlow Multi-Device Live Sync Worker (Cloudflare Workers Free + D1 + R2 + Durable Objects)
 *
 * Security & $0.00 Free-Tier Guarantee:
 * - No R2 public access and zero R2 credentials in the Android APK.
 * - Verifies Google ID tokens against Google's RS256 JWKS (`oauth2/v3/certs`), checking iss/aud/exp/email_verified.
 * - Enforces an explicit Google email allowlist (`ALLOWED_EMAILS`).
 * - Tracks Class A ops, Class B ops, and total stored bytes in D1 and HARD-STOPS with HTTP 429
 *   well below Cloudflare's Free Tier (8.5 GB / 800K Class A / 8M Class B) BEFORE calling R2.
 * - Deduplicates unchanged uploads by SHA-256 in D1 to spend 0 R2 Class A ops on identical files.
 * - Uses SQLite-backed Durable Object WebSocket Hibernation to push real-time deltas to all devices
 *   signed into the same Google account while staying at $0 idle compute.
 */

export interface Env {
  DB: D1Database;
  R2_BUCKET: R2Bucket;
  SYNC_HUB: DurableObjectNamespace;
  ALLOWED_EMAILS: string;
  ALLOWED_AUDIENCES: string;
  READ_ONLY_AUDIENCES?: string;
  MAX_STORAGE_BYTES: string;
  MAX_CLASS_A_OPS_MONTH: string;
  MAX_CLASS_B_OPS_MONTH: string;
  MAX_OBJECT_BYTES: string;
  MAX_REQUESTS_PER_MIN: string;
  /** Optional override secret used for HMAC / custom tokens if needed in tests */
  JWT_TEST_KEY?: string;
}

export interface AuthPrincipal {
  sub: string;
  email: string;
  readOnly?: boolean;
}

export interface FreeTierLimits {
  maxStorageBytes: number;
  maxClassAOps: number;
  maxClassBOps: number;
  maxObjectBytes: number;
  maxRequestsPerMin: number;
}

interface GoogleJwk extends JsonWebKey {
  kid: string;
  alg?: string;
  use?: string;
}

interface JwtHeader {
  alg?: string;
  kid?: string;
}

interface JwtPayload {
  iss?: string;
  aud?: string | string[];
  exp?: number;
  sub?: string;
  email?: string;
  email_verified?: boolean | string;
  name?: string;
  picture?: string;
}

const GOOGLE_JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs";
const GOOGLE_TOKENINFO_URL = "https://oauth2.googleapis.com/tokeninfo";
export const READER_SESSION_PREFIX = "ifsr_";
export const READER_SESSION_TTL_MS = 90 * 24 * 60 * 60 * 1000; // 90 days
export const READER_SESSION_RENEW_WINDOW_MS = 60 * 24 * 60 * 60 * 1000; // renew when < 60 days left
export const READER_SESSION_TOUCH_INTERVAL_MS = 24 * 60 * 60 * 1000; // touch D1 at most daily

let cachedJwks: { keys: GoogleJwk[]; expiresAt: number } | null = null;
const cachedAccessTokens = new Map<string, { principal: AuthPrincipal; expiresAtMs: number }>();
const cachedReaderSessions = new Map<
  string,
  { principal: AuthPrincipal; expiresAtMs: number; cacheUntilMs: number }
>();

function uint8ArrayToBase64Url(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

export function isReaderSessionToken(token: string): boolean {
  return token.startsWith(READER_SESSION_PREFIX) && token.length >= 32;
}

export function shouldRenewReaderSession(
  expiresAtMs: number,
  lastUsedAtMs: number,
  nowMs: number
): boolean {
  return (
    expiresAtMs - nowMs < READER_SESSION_RENEW_WINDOW_MS ||
    nowMs - lastUsedAtMs > READER_SESSION_TOUCH_INTERVAL_MS
  );
}

export function isEmailAllowlisted(email: string, allowedEmailsCsv: string): boolean {
  const allowed = allowedEmailsCsv
    .split(",")
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);
  if (allowed.length === 0) return true;
  return allowed.includes(email.trim().toLowerCase());
}

async function createReaderSession(
  db: D1Database,
  principal: AuthPrincipal,
  profile: { name?: string | null; picture?: string | null },
  nowMs: number
): Promise<{ sessionToken: string; expiresAt: number; name: string | null; picture: string | null }> {
  const raw = crypto.getRandomValues(new Uint8Array(32));
  const sessionToken = `${READER_SESSION_PREFIX}${uint8ArrayToBase64Url(raw)}`;
  const tokenHash = await sha256Hex(new TextEncoder().encode(sessionToken).buffer as ArrayBuffer);
  const expiresAt = nowMs + READER_SESSION_TTL_MS;
  const name = profile.name?.trim() || principal.email.split("@")[0];
  const picture = profile.picture?.trim() || null;

  await db
    .prepare(
      `INSERT INTO reader_sessions (token_hash, account_sub, email, name, picture, created_at, last_used_at, expires_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
    )
    .bind(tokenHash, principal.sub, principal.email, name, picture, nowMs, nowMs, expiresAt)
    .run();

  if (Math.random() < 0.04) {
    await db.prepare(`DELETE FROM reader_sessions WHERE expires_at < ?`).bind(nowMs).run();
  }

  return { sessionToken, expiresAt, name, picture };
}

async function verifyReaderSession(
  db: D1Database,
  token: string,
  allowedEmailsCsv: string,
  nowMs: number
): Promise<{ ok: true; principal: AuthPrincipal; expiresAt: number; tokenHash: string } | { ok: false; status: number; error: string }> {
  const tokenHash = await sha256Hex(new TextEncoder().encode(token).buffer as ArrayBuffer);
  const cached = cachedReaderSessions.get(tokenHash);
  if (cached && cached.cacheUntilMs > nowMs && cached.expiresAtMs > nowMs) {
    if (!isEmailAllowlisted(cached.principal.email, allowedEmailsCsv)) {
      cachedReaderSessions.delete(tokenHash);
      return { ok: false, status: 403, error: "EMAIL_NOT_ALLOWLISTED" };
    }
    return { ok: true, principal: cached.principal, expiresAt: cached.expiresAtMs, tokenHash };
  }

  const row = await db
    .prepare(
      `SELECT account_sub, email, last_used_at, expires_at FROM reader_sessions WHERE token_hash = ?`
    )
    .bind(tokenHash)
    .first<{ account_sub: string; email: string; last_used_at: number; expires_at: number }>();

  if (!row || Number(row.expires_at || 0) <= nowMs) {
    cachedReaderSessions.delete(tokenHash);
    return { ok: false, status: 401, error: "SESSION_EXPIRED" };
  }

  if (!isEmailAllowlisted(row.email, allowedEmailsCsv)) {
    cachedReaderSessions.delete(tokenHash);
    return { ok: false, status: 403, error: "EMAIL_NOT_ALLOWLISTED" };
  }

  let effectiveExpiresAt = Number(row.expires_at);
  if (shouldRenewReaderSession(effectiveExpiresAt, Number(row.last_used_at || 0), nowMs)) {
    effectiveExpiresAt = nowMs + READER_SESSION_TTL_MS;
    await db
      .prepare(`UPDATE reader_sessions SET last_used_at = ?, expires_at = ? WHERE token_hash = ?`)
      .bind(nowMs, effectiveExpiresAt, tokenHash)
      .run();
  }

  // Strictly read-only: a long-lived browser session can NEVER PUT/DELETE notes in R2!
  const principal: AuthPrincipal = { sub: row.account_sub, email: row.email, readOnly: true };
  if (cachedReaderSessions.size >= 200) {
    const firstKey = cachedReaderSessions.keys().next().value;
    if (firstKey) cachedReaderSessions.delete(firstKey);
  }
  cachedReaderSessions.set(tokenHash, {
    principal,
    expiresAtMs: effectiveExpiresAt,
    cacheUntilMs: Math.min(effectiveExpiresAt, nowMs + 5 * 60_000),
  });

  return { ok: true, principal, expiresAt: effectiveExpiresAt, tokenHash };
}

function extractJwtDisplayProfile(token: string): { name?: string | null; picture?: string | null } {
  const parts = token.split(".");
  if (parts.length !== 3) return {};
  try {
    const payload = parseJwtPart<JwtPayload>(parts[1]);
    return { name: payload.name ?? null, picture: payload.picture ?? null };
  } catch {
    return {};
  }
}

function isAudienceMatch(candidate: string | undefined | string[], allowedCsv: string): string | null {
  const allowed = allowedCsv
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
  if (allowed.length === 0) return "";
  const list = Array.isArray(candidate) ? candidate : candidate ? [candidate] : [];
  return list.find((a) => allowed.includes(a)) ?? null;
}

export async function verifyGoogleAccessToken(
  token: string,
  allowedEmailsCsv: string,
  allowedAudiencesCsv: string,
  readOnlyAudiencesCsv: string = "",
  nowMs: number = Date.now(),
  fetcher: typeof fetch = fetch
): Promise<{ ok: true; principal: AuthPrincipal } | { ok: false; status: number; error: string }> {
  const cacheKey = await sha256Hex(new TextEncoder().encode(token).buffer as ArrayBuffer);
  const cached = cachedAccessTokens.get(cacheKey);
  if (cached && cached.expiresAtMs > nowMs) {
    return { ok: true, principal: cached.principal };
  }

  const resp = await fetcher(`${GOOGLE_TOKENINFO_URL}?access_token=${encodeURIComponent(token)}`);
  if (!resp.ok) {
    return { ok: false, status: 401, error: "INVALID_ACCESS_TOKEN" };
  }

  const info = (await resp.json()) as {
    sub?: string;
    user_id?: string;
    email?: string;
    email_verified?: boolean | string;
    aud?: string;
    azp?: string;
    exp?: string | number;
  };

  const expSec = Number(info.exp || 0);
  if (!expSec || expSec * 1000 <= nowMs) {
    return { ok: false, status: 401, error: "TOKEN_EXPIRED" };
  }

  const tokenAuds = [info.aud, info.azp].filter((v): v is string => Boolean(v));
  const matchedAud = isAudienceMatch(tokenAuds, allowedAudiencesCsv);
  if (matchedAud === null) {
    return { ok: false, status: 401, error: "INVALID_AUDIENCE" };
  }

  const verified = info.email_verified === true || info.email_verified === "true";
  const email = (info.email || "").trim().toLowerCase();
  const resolvedSub = (info.sub || info.user_id || "").trim();
  if (!verified || !email || !resolvedSub) {
    return { ok: false, status: 403, error: "EMAIL_NOT_VERIFIED" };
  }

  const allowedEmails = allowedEmailsCsv
    .split(",")
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);
  if (allowedEmails.length > 0 && !allowedEmails.includes(email)) {
    return { ok: false, status: 403, error: "EMAIL_NOT_ALLOWLISTED" };
  }

  const isReadOnly = readOnlyAudiencesCsv.trim().length > 0 && isAudienceMatch(tokenAuds, readOnlyAudiencesCsv) !== null;
  const principal: AuthPrincipal = { sub: resolvedSub, email, readOnly: isReadOnly };

  if (cachedAccessTokens.size >= 200) {
    const firstKey = cachedAccessTokens.keys().next().value;
    if (firstKey) cachedAccessTokens.delete(firstKey);
  }
  cachedAccessTokens.set(cacheKey, {
    principal,
    expiresAtMs: Math.min(expSec * 1000, nowMs + 5 * 60_000),
  });

  return { ok: true, principal };
}

export function parseLimits(env: Partial<Env>): FreeTierLimits {
  return {
    maxStorageBytes: Number(env.MAX_STORAGE_BYTES || "8500000000"),
    maxClassAOps: Number(env.MAX_CLASS_A_OPS_MONTH || "800000"),
    maxClassBOps: Number(env.MAX_CLASS_B_OPS_MONTH || "8000000"),
    maxObjectBytes: Number(env.MAX_OBJECT_BYTES || "20971520"),
    maxRequestsPerMin: Number(env.MAX_REQUESTS_PER_MIN || "180"),
  };
}

export function currentMonthKey(nowMs: number = Date.now()): string {
  const d = new Date(nowMs);
  const y = d.getUTCFullYear();
  const m = String(d.getUTCMonth() + 1).padStart(2, "0");
  return `${y}-${m}`;
}

export function isValidObjectKey(objKey: string): boolean {
  if (!objKey || objKey.length > 260) return false;
  if (objKey.startsWith("/") || objKey.includes("..") || objKey.includes("\\")) return false;
  return /^[a-zA-Z0-9._\-/]+$/.test(objKey);
}

export function evaluateGuard(
  usage: { classAOps: number; classBOps: number; storedBytes: number },
  op: "class_a_put" | "class_a_delete" | "class_b_get",
  deltaBytes: number,
  limits: FreeTierLimits
): { allowed: boolean; reason?: string } {
  if (deltaBytes > limits.maxObjectBytes) {
    return { allowed: false, reason: `OBJECT_TOO_LARGE: exceeds ${limits.maxObjectBytes} bytes` };
  }
  if (op === "class_a_put" || op === "class_a_delete") {
    if (usage.classAOps + 1 > limits.maxClassAOps) {
      return { allowed: false, reason: "FREE_TIER_GUARD_CLASS_A_LIMIT" };
    }
  }
  if (op === "class_a_put" && deltaBytes > 0) {
    if (usage.storedBytes + deltaBytes > limits.maxStorageBytes) {
      return { allowed: false, reason: "FREE_TIER_GUARD_STORAGE_LIMIT" };
    }
  }
  if (op === "class_b_get") {
    if (usage.classBOps + 1 > limits.maxClassBOps) {
      return { allowed: false, reason: "FREE_TIER_GUARD_CLASS_B_LIMIT" };
    }
  }
  return { allowed: true };
}

function base64UrlToUint8Array(str: string): Uint8Array {
  const padded = str.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (str.length % 4)) % 4);
  const raw = atob(padded);
  const out = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
  return out;
}

function parseJwtPart<T>(part: string): T {
  const bytes = base64UrlToUint8Array(part);
  return JSON.parse(new TextDecoder().decode(bytes)) as T;
}

async function getGoogleJwks(): Promise<GoogleJwk[]> {
  if (cachedJwks && cachedJwks.expiresAt > Date.now()) {
    return cachedJwks.keys;
  }
  const resp = await fetch(GOOGLE_JWKS_URL);
  if (!resp.ok) throw new Error("Failed to fetch Google JWKS");
  const cc = resp.headers.get("cache-control") || "";
  const m = cc.match(/max-age=(\d+)/);
  const ttlSec = m ? Math.min(Number(m[1]), 3600) : 1800;
  const body = (await resp.json()) as { keys: GoogleJwk[] };
  cachedJwks = { keys: body.keys || [], expiresAt: Date.now() + ttlSec * 1000 };
  return cachedJwks.keys;
}

export async function verifyGoogleIdToken(
  token: string,
  allowedEmailsCsv: string,
  allowedAudiencesCsv: string,
  jwksProvider: () => Promise<GoogleJwk[]> = getGoogleJwks,
  nowSec: number = Math.floor(Date.now() / 1000),
  readOnlyAudiencesCsv: string = ""
): Promise<{ ok: true; principal: AuthPrincipal } | { ok: false; status: number; error: string }> {
  const parts = token.split(".");
  if (parts.length !== 3) {
    return verifyGoogleAccessToken(token, allowedEmailsCsv, allowedAudiencesCsv, readOnlyAudiencesCsv, nowSec * 1000);
  }

  let header: JwtHeader;
  let payload: JwtPayload;
  try {
    header = parseJwtPart<JwtHeader>(parts[0]);
    payload = parseJwtPart<JwtPayload>(parts[1]);
  } catch {
    return { ok: false, status: 401, error: "INVALID_JWT_ENCODING" };
  }

  if (header.alg !== "RS256" || !header.kid) {
    return { ok: false, status: 401, error: "UNSUPPORTED_JWT_ALG" };
  }

  const issOk = payload.iss === "https://accounts.google.com" || payload.iss === "accounts.google.com";
  if (!issOk) return { ok: false, status: 401, error: "INVALID_ISSUER" };

  if (!payload.exp || payload.exp <= nowSec) {
    return { ok: false, status: 401, error: "TOKEN_EXPIRED" };
  }

  const allowedAuds = allowedAudiencesCsv
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
  const tokenAuds = Array.isArray(payload.aud) ? payload.aud : payload.aud ? [payload.aud] : [];
  if (allowedAuds.length > 0 && !tokenAuds.some((a) => allowedAuds.includes(a))) {
    return { ok: false, status: 401, error: "INVALID_AUDIENCE" };
  }

  const verified = payload.email_verified === true || payload.email_verified === "true";
  const email = (payload.email || "").trim().toLowerCase();
  if (!verified || !email || !payload.sub) {
    return { ok: false, status: 403, error: "EMAIL_NOT_VERIFIED" };
  }

  const allowedEmails = allowedEmailsCsv
    .split(",")
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);
  if (allowedEmails.length > 0 && !allowedEmails.includes(email)) {
    return { ok: false, status: 403, error: "EMAIL_NOT_ALLOWLISTED" };
  }

  const keys = await jwksProvider();
  const jwk = keys.find((k) => k.kid === header.kid);
  if (!jwk) return { ok: false, status: 401, error: "UNKNOWN_SIGNING_KEY" };

  const cryptoKey = await crypto.subtle.importKey(
    "jwk",
    jwk,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const signingInput = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
  const signature = base64UrlToUint8Array(parts[2]);
  const sigValid = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", cryptoKey, signature, signingInput);
  if (!sigValid) return { ok: false, status: 401, error: "INVALID_SIGNATURE" };

  const isReadOnly = readOnlyAudiencesCsv.trim().length > 0 && isAudienceMatch(tokenAuds, readOnlyAudiencesCsv) !== null;
  return { ok: true, principal: { sub: payload.sub, email, readOnly: isReadOnly } };
}

async function sha256Hex(buffer: ArrayBuffer): Promise<string> {
  const hash = await crypto.subtle.digest("SHA-256", buffer);
  return [...new Uint8Array(hash)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

const ALLOWED_ORIGIN_PATTERNS: RegExp[] = [
  /^https:\/\/inkflow-reader\.vercel\.app$/,
  /^https:\/\/inkflow-reader-[a-z0-9-]+\.vercel\.app$/,
  /^https:\/\/pageloft-bay\.vercel\.app$/,
  /^https:\/\/pageloft-[a-z0-9-]+\.vercel\.app$/,
  /^http:\/\/localhost(:\d+)?$/,
  /^http:\/\/127\.0\.0\.1(:\d+)?$/,
  /^tauri:\/\/localhost$/,
  /^https?:\/\/tauri\.localhost$/,
];

export function resolveCorsOrigin(origin: string | null): string | null {
  if (!origin) return null;
  return ALLOWED_ORIGIN_PATTERNS.some((re) => re.test(origin)) ? origin : null;
}

function buildCorsHeaders(origin: string | null): Record<string, string> {
  const allowed = resolveCorsOrigin(origin);
  if (!allowed) return {};
  return {
    "Access-Control-Allow-Origin": allowed,
    "Access-Control-Allow-Methods": "GET, PUT, POST, DELETE, OPTIONS",
    "Access-Control-Allow-Headers": "Authorization, Content-Type, X-InkFlow-Device-Id",
    "Access-Control-Expose-Headers": "X-InkFlow-Sha256, X-InkFlow-Rev",
    "Access-Control-Max-Age": "86400",
    Vary: "Origin",
  };
}

function withCors(response: Response, origin: string | null): Response {
  const cors = buildCorsHeaders(origin);
  if (Object.keys(cors).length === 0) return response;
  const headers = new Headers(response.headers);
  for (const [k, v] of Object.entries(cors)) headers.set(k, v);
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}

function jsonResponse(data: unknown, status: number = 200, extraHeaders?: Record<string, string>): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json",
      "Cache-Control": "no-store",
      ...(extraHeaders || {}),
    },
  });
}

async function getOrInitMonthlyUsage(db: D1Database, monthKey: string, now: number) {
  await db
    .prepare(
      `INSERT OR IGNORE INTO usage_monthly (month_key, class_a_ops, class_b_ops, stored_bytes, updated_at)
       VALUES (?, 0, 0, COALESCE((SELECT SUM(stored_bytes) FROM account_state), 0), ?)`
    )
    .bind(monthKey, now)
    .run();
  const row = await db
    .prepare(`SELECT class_a_ops, class_b_ops, stored_bytes FROM usage_monthly WHERE month_key = ?`)
    .bind(monthKey)
    .first<{ class_a_ops: number; class_b_ops: number; stored_bytes: number }>();
  return {
    classAOps: Number(row?.class_a_ops || 0),
    classBOps: Number(row?.class_b_ops || 0),
    storedBytes: Number(row?.stored_bytes || 0),
  };
}

async function checkAndIncrementRateLimit(
  db: D1Database,
  key: string,
  maxPerMin: number,
  nowMs: number
): Promise<boolean> {
  const minuteBucket = `${key}:${Math.floor(nowMs / 60000)}`;
  await db
    .prepare(
      `INSERT INTO rate_limits (bucket_key, req_count, window_start) VALUES (?, 1, ?)
       ON CONFLICT(bucket_key) DO UPDATE SET req_count = req_count + 1`
    )
    .bind(minuteBucket, nowMs)
    .run();
  const row = await db
    .prepare(`SELECT req_count FROM rate_limits WHERE bucket_key = ?`)
    .bind(minuteBucket)
    .first<{ req_count: number }>();
  // Opportunistic cleanup of old windows (~1 in 25 requests)
  if (Math.random() < 0.04) {
    await db.prepare(`DELETE FROM rate_limits WHERE window_start < ?`).bind(nowMs - 180000).run();
  }
  return Number(row?.req_count || 0) <= maxPerMin;
}

async function nextRevision(db: D1Database, accountSub: string, email: string, now: number): Promise<number> {
  await db
    .prepare(
      `INSERT OR IGNORE INTO account_state (account_sub, email, current_rev, stored_bytes, updated_at)
       VALUES (?, ?, 0, 0, ?)`
    )
    .bind(accountSub, email, now)
    .run();
  await db
    .prepare(`UPDATE account_state SET current_rev = current_rev + 1, updated_at = ? WHERE account_sub = ?`)
    .bind(now, accountSub)
    .run();
  const row = await db
    .prepare(`SELECT current_rev FROM account_state WHERE account_sub = ?`)
    .bind(accountSub)
    .first<{ current_rev: number }>();
  return Number(row?.current_rev || 1);
}

async function broadcastDelta(
  env: Env,
  accountSub: string,
  payload: { type: string; rev: number; objKey: string; op: string; sha256?: string; sizeBytes?: number; deviceId?: string }
) {
  try {
    const id = env.SYNC_HUB.idFromName(accountSub);
    const stub = env.SYNC_HUB.get(id);
    await stub.fetch("https://sync-hub/broadcast", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    });
  } catch {
    // Non-fatal: clients also catch up reliably via /v1/changes?sinceRev=...
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const origin = request.headers.get("Origin");
    if (request.method === "OPTIONS") {
      const cors = buildCorsHeaders(origin);
      return new Response(null, { status: Object.keys(cors).length > 0 ? 204 : 403, headers: cors });
    }
    const resp = await handleRequest(request, env);
    // Do not wrap 101 WebSocket upgrade responses (Immutable headers / webSocket property)
    if (resp.status === 101) return resp;
    return withCors(resp, origin);
  },
};

async function handleRequest(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const path = url.pathname;
    const now = Date.now();
    const limits = parseLimits(env);

    if (path === "/v1/health" && request.method === "GET") {
      return jsonResponse({
        status: "ok",
        service: "inkflow-sync",
        freeTierGuard: true,
        limits: {
          maxStorageBytes: limits.maxStorageBytes,
          maxClassAOpsMonth: limits.maxClassAOps,
          maxClassBOpsMonth: limits.maxClassBOps,
          maxObjectBytes: limits.maxObjectBytes,
        },
      });
    }

    // WebSocket Live Push Endpoint (authenticated via short-lived D1 ticket)
    if (path === "/v1/ws" && request.method === "GET") {
      const upgradeHeader = request.headers.get("Upgrade");
      if (!upgradeHeader || upgradeHeader.toLowerCase() !== "websocket") {
        return jsonResponse({ error: "Expected WebSocket upgrade" }, 426);
      }
      const ticket = url.searchParams.get("ticket") || "";
      if (!ticket) return jsonResponse({ error: "MISSING_WS_TICKET" }, 401);
      const row = await env.DB.prepare(
        `SELECT account_sub, device_id, expires_at FROM ws_tickets WHERE ticket = ?`
      )
        .bind(ticket)
        .first<{ account_sub: string; device_id: string | null; expires_at: number }>();
      if (!row || row.expires_at < now) {
        return jsonResponse({ error: "INVALID_OR_EXPIRED_TICKET" }, 401);
      }
      // Single-use ticket consumption
      await env.DB.prepare(`DELETE FROM ws_tickets WHERE ticket = ?`).bind(ticket).run();
      const id = env.SYNC_HUB.idFromName(row.account_sub);
      const stub = env.SYNC_HUB.get(id);
      return stub.fetch(request);
    }

    // Authenticate all REST endpoints via either a 90-day read-only InkFlow reader session (`ifsr_*`)
    // or a Google ID / Access Token.
    const authHeader = request.headers.get("Authorization") || "";
    const bearer = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
    if (!bearer) return jsonResponse({ error: "MISSING_BEARER_TOKEN" }, 401);

    const isSessionBearer = isReaderSessionToken(bearer);
    let sub: string;
    let email: string;
    let readOnly: boolean;
    let activeSessionHash: string | null = null;
    let activeSessionExpiresAt: number | null = null;

    if (isSessionBearer) {
      const sessionAuth = await verifyReaderSession(env.DB, bearer, env.ALLOWED_EMAILS || "", now);
      if (!sessionAuth.ok) return jsonResponse({ error: sessionAuth.error }, sessionAuth.status);
      sub = sessionAuth.principal.sub;
      email = sessionAuth.principal.email;
      readOnly = true;
      activeSessionHash = sessionAuth.tokenHash;
      activeSessionExpiresAt = sessionAuth.expiresAt;
    } else {
      const auth = await verifyGoogleIdToken(
        bearer,
        env.ALLOWED_EMAILS || "",
        env.ALLOWED_AUDIENCES || "",
        getGoogleJwks,
        Math.floor(now / 1000),
        env.READ_ONLY_AUDIENCES || ""
      );
      if (!auth.ok) return jsonResponse({ error: auth.error }, auth.status);
      sub = auth.principal.sub;
      email = auth.principal.email;
      readOnly = Boolean(auth.principal.readOnly);
    }

    const deviceId = request.headers.get("X-InkFlow-Device-Id") || "";

    if (readOnly && (request.method === "PUT" || request.method === "DELETE")) {
      return jsonResponse({ error: "READ_ONLY_BRIDGE_CLIENT" }, 403);
    }

    // Per-account rate limit (stops buggy infinite retry loops)
    const rateOk = await checkAndIncrementRateLimit(env.DB, sub, limits.maxRequestsPerMin, now);
    if (!rateOk) return jsonResponse({ error: "RATE_LIMIT_EXCEEDED" }, 429);

    // POST /v1/auth/session — Exchange a verified Google token for a 90-day read-only browser session
    if (path === "/v1/auth/session" && request.method === "POST") {
      if (isSessionBearer && activeSessionExpiresAt !== null) {
        return jsonResponse({
          sessionToken: bearer,
          expiresAt: activeSessionExpiresAt,
          email,
          readOnly: true,
          renewed: true,
        });
      }
      const profile = extractJwtDisplayProfile(bearer);
      const created = await createReaderSession(env.DB, { sub, email, readOnly: true }, profile, now);
      return jsonResponse({
        sessionToken: created.sessionToken,
        expiresAt: created.expiresAt,
        email,
        name: created.name,
        picture: created.picture,
        readOnly: true,
      });
    }

    // POST /v1/auth/logout — Immediately revoke the browser's long-lived session in D1
    if (path === "/v1/auth/logout" && request.method === "POST") {
      if (activeSessionHash) {
        cachedReaderSessions.delete(activeSessionHash);
        await env.DB.prepare(`DELETE FROM reader_sessions WHERE token_hash = ?`).bind(activeSessionHash).run();
      }
      return jsonResponse({ ok: true });
    }

    const monthKey = currentMonthKey(now);

    // POST /v1/ws-ticket — Issue single-use 60s WebSocket connection ticket
    if (path === "/v1/ws-ticket" && request.method === "POST") {
      const ticketBytes = crypto.getRandomValues(new Uint8Array(24));
      const ticket = [...ticketBytes].map((b) => b.toString(16).padStart(2, "0")).join("");
      await env.DB.prepare(
        `INSERT INTO ws_tickets (ticket, account_sub, email, device_id, expires_at) VALUES (?, ?, ?, ?, ?)`
      )
        .bind(ticket, sub, email, deviceId, now + 60_000)
        .run();
      return jsonResponse({ ticket, expiresInSec: 60 });
    }

    // GET /v1/quota — Live $0.00 Guard & Revision Status (D1 only, 0 R2 ops!)
    if (path === "/v1/quota" && request.method === "GET") {
      const usage = await getOrInitMonthlyUsage(env.DB, monthKey, now);
      const acct = await env.DB.prepare(`SELECT current_rev, stored_bytes FROM account_state WHERE account_sub = ?`)
        .bind(sub)
        .first<{ current_rev: number; stored_bytes: number }>();
      const guardTriggered =
        usage.classAOps >= limits.maxClassAOps ||
        usage.classBOps >= limits.maxClassBOps ||
        usage.storedBytes >= limits.maxStorageBytes;
      return jsonResponse({
        month: monthKey,
        email,
        classAOps: usage.classAOps,
        maxClassAOps: limits.maxClassAOps,
        classBOps: usage.classBOps,
        maxClassBOps: limits.maxClassBOps,
        storedBytes: usage.storedBytes,
        maxStorageBytes: limits.maxStorageBytes,
        currentRev: Number(acct?.current_rev || 0),
        guardTriggered,
      });
    }

    // GET /v1/changes?sinceRev=N — Delta manifest (D1 only, 0 R2 ops!)
    if (path === "/v1/changes" && request.method === "GET") {
      const sinceRev = Math.max(0, Number(url.searchParams.get("sinceRev") || "0"));
      const limit = Math.min(500, Math.max(1, Number(url.searchParams.get("limit") || "250")));
      const acct = await env.DB.prepare(`SELECT current_rev FROM account_state WHERE account_sub = ?`)
        .bind(sub)
        .first<{ current_rev: number }>();
      const rows = await env.DB.prepare(
        `SELECT rev, obj_key, op, sha256, size_bytes, updated_at, device_id
         FROM sync_revisions WHERE account_sub = ? AND rev > ? ORDER BY rev ASC LIMIT ?`
      )
        .bind(sub, sinceRev, limit)
        .all();
      return jsonResponse({
        currentRev: Number(acct?.current_rev || 0),
        changes: rows.results || [],
        hasMore: (rows.results || []).length === limit,
      });
    }

    // Object routes: /v1/objects/<objKey>
    if (path.startsWith("/v1/objects/")) {
      const rawKey = decodeURIComponent(path.slice("/v1/objects/".length));
      if (!isValidObjectKey(rawKey)) return jsonResponse({ error: "INVALID_OBJECT_KEY" }, 400);
      const r2Key = `u/${sub}/${rawKey}`;

      if (request.method === "PUT") {
        const bodyBuf = await request.arrayBuffer();
        if (bodyBuf.byteLength === 0) return jsonResponse({ error: "EMPTY_BODY" }, 400);

        const contentHash = await sha256Hex(bodyBuf);
        const contentType = request.headers.get("Content-Type") || "application/octet-stream";

        // 1. D1 SHA-256 Dedupe check: if identical bytes already stored, spend ZERO R2 Class A ops!
        const existing = await env.DB.prepare(
          `SELECT sha256, size_bytes, rev, deleted FROM sync_objects WHERE account_sub = ? AND obj_key = ?`
        )
          .bind(sub, rawKey)
          .first<{ sha256: string; size_bytes: number; rev: number; deleted: number }>();

        if (existing && existing.deleted === 0 && existing.sha256 === contentHash) {
          return jsonResponse({
            deduped: true,
            objKey: rawKey,
            sha256: contentHash,
            sizeBytes: existing.size_bytes,
            rev: existing.rev,
          });
        }

        // 2. Hard $0.00 Free-Tier Guard BEFORE touching R2!
        const oldBytes = existing && existing.deleted === 0 ? Number(existing.size_bytes || 0) : 0;
        const netDeltaBytes = bodyBuf.byteLength - oldBytes;
        const usage = await getOrInitMonthlyUsage(env.DB, monthKey, now);
        const guard = evaluateGuard(usage, "class_a_put", netDeltaBytes, limits);
        if (!guard.allowed) {
          return jsonResponse({ error: guard.reason || "FREE_TIER_GUARD_ACTIVE", guardTriggered: true }, 429);
        }

        // 3. Reserve Class A op in D1 BEFORE calling R2 (fail-safe: never undercount!)
        await env.DB.prepare(
          `UPDATE usage_monthly SET class_a_ops = class_a_ops + 1, stored_bytes = MAX(0, stored_bytes + ?), updated_at = ?
           WHERE month_key = ?`
        )
          .bind(netDeltaBytes, now, monthKey)
          .run();

        // 4. Write to private R2 bucket
        await env.R2_BUCKET.put(r2Key, bodyBuf, {
          httpMetadata: { contentType },
          customMetadata: { sha256: contentHash, email },
        });

        const rev = await nextRevision(env.DB, sub, email, now);
        await env.DB.batch([
          env.DB.prepare(
            `UPDATE account_state SET stored_bytes = MAX(0, stored_bytes + ?), updated_at = ? WHERE account_sub = ?`
          ).bind(netDeltaBytes, now, sub),
          env.DB.prepare(
            `INSERT INTO sync_objects (account_sub, obj_key, r2_key, sha256, size_bytes, content_type, updated_at, rev, deleted)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)
             ON CONFLICT(account_sub, obj_key) DO UPDATE SET
               r2_key = excluded.r2_key,
               sha256 = excluded.sha256,
               size_bytes = excluded.size_bytes,
               content_type = excluded.content_type,
               updated_at = excluded.updated_at,
               rev = excluded.rev,
               deleted = 0`
          ).bind(sub, rawKey, r2Key, contentHash, bodyBuf.byteLength, contentType, now, rev),
          env.DB.prepare(
            `INSERT INTO sync_revisions (account_sub, rev, obj_key, op, sha256, size_bytes, updated_at, device_id)
             VALUES (?, ?, ?, 'put', ?, ?, ?, ?)`
          ).bind(sub, rev, rawKey, contentHash, bodyBuf.byteLength, now, deviceId),
        ]);

        await broadcastDelta(env, sub, {
          type: "delta",
          rev,
          objKey: rawKey,
          op: "put",
          sha256: contentHash,
          sizeBytes: bodyBuf.byteLength,
          deviceId,
        });

        return jsonResponse({ deduped: false, objKey: rawKey, sha256: contentHash, sizeBytes: bodyBuf.byteLength, rev });
      }

      if (request.method === "GET") {
        const meta = await env.DB.prepare(
          `SELECT r2_key, sha256, size_bytes, content_type, rev, deleted FROM sync_objects WHERE account_sub = ? AND obj_key = ?`
        )
          .bind(sub, rawKey)
          .first<{ r2_key: string; sha256: string; size_bytes: number; content_type: string; rev: number; deleted: number }>();

        if (!meta || meta.deleted === 1) return jsonResponse({ error: "NOT_FOUND" }, 404);

        // Hard $0.00 Free-Tier Guard for Class B ops BEFORE R2 get!
        const usage = await getOrInitMonthlyUsage(env.DB, monthKey, now);
        const guard = evaluateGuard(usage, "class_b_get", 0, limits);
        if (!guard.allowed) {
          return jsonResponse({ error: guard.reason || "FREE_TIER_GUARD_ACTIVE", guardTriggered: true }, 429);
        }

        await env.DB.prepare(`UPDATE usage_monthly SET class_b_ops = class_b_ops + 1, updated_at = ? WHERE month_key = ?`)
          .bind(now, monthKey)
          .run();

        const obj = await env.R2_BUCKET.get(meta.r2_key);
        if (!obj) return jsonResponse({ error: "OBJECT_MISSING_IN_STORE" }, 404);

        return new Response(obj.body, {
          status: 200,
          headers: {
            "Content-Type": meta.content_type || "application/octet-stream",
            "X-InkFlow-Sha256": meta.sha256,
            "X-InkFlow-Rev": String(meta.rev),
            "Cache-Control": "no-store",
          },
        });
      }

      if (request.method === "DELETE") {
        const existing = await env.DB.prepare(
          `SELECT r2_key, size_bytes, deleted FROM sync_objects WHERE account_sub = ? AND obj_key = ?`
        )
          .bind(sub, rawKey)
          .first<{ r2_key: string; size_bytes: number; deleted: number }>();

        if (!existing || existing.deleted === 1) return jsonResponse({ ok: true, alreadyDeleted: true });

        const usage = await getOrInitMonthlyUsage(env.DB, monthKey, now);
        const guard = evaluateGuard(usage, "class_a_delete", 0, limits);
        if (!guard.allowed) {
          return jsonResponse({ error: guard.reason || "FREE_TIER_GUARD_ACTIVE", guardTriggered: true }, 429);
        }

        const freed = Number(existing.size_bytes || 0);
        await env.DB.prepare(
          `UPDATE usage_monthly SET class_a_ops = class_a_ops + 1, stored_bytes = MAX(0, stored_bytes - ?), updated_at = ? WHERE month_key = ?`
        )
          .bind(freed, now, monthKey)
          .run();

        await env.R2_BUCKET.delete(existing.r2_key);
        const rev = await nextRevision(env.DB, sub, email, now);

        await env.DB.batch([
          env.DB.prepare(
            `UPDATE account_state SET stored_bytes = MAX(0, stored_bytes - ?), updated_at = ? WHERE account_sub = ?`
          ).bind(freed, now, sub),
          env.DB.prepare(`UPDATE sync_objects SET deleted = 1, size_bytes = 0, updated_at = ?, rev = ? WHERE account_sub = ? AND obj_key = ?`).bind(
            now,
            rev,
            sub,
            rawKey
          ),
          env.DB.prepare(
            `INSERT INTO sync_revisions (account_sub, rev, obj_key, op, sha256, size_bytes, updated_at, device_id)
             VALUES (?, ?, ?, 'delete', NULL, 0, ?, ?)`
          ).bind(sub, rev, rawKey, now, deviceId),
        ]);

        await broadcastDelta(env, sub, { type: "delta", rev, objKey: rawKey, op: "delete", deviceId });
        return jsonResponse({ ok: true, objKey: rawKey, rev });
      }
    }

    return jsonResponse({ error: "NOT_FOUND" }, 404);
}

/**
 * SQLite-backed Durable Object using WebSocket Hibernation API.
 * One isolated hub per Google account (`sub`) so every tablet/phone signed into
 * the same Google account receives instant push deltas at $0 idle compute.
 */
export class UserSyncHub {
  private state: DurableObjectState;

  constructor(state: DurableObjectState) {
    this.state = state;
  }

  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname === "/broadcast" && request.method === "POST") {
      const msg = await request.text();
      for (const ws of this.state.getWebSockets()) {
        try {
          ws.send(msg);
        } catch {
          try {
            ws.close(1011, "send_failed");
          } catch {}
        }
      }
      return new Response("ok", { status: 200 });
    }

    if (request.headers.get("Upgrade")?.toLowerCase() === "websocket") {
      const pair = new WebSocketPair();
      const client = pair[0];
      const server = pair[1];
      this.state.acceptWebSocket(server);
      return new Response(null, { status: 101, webSocket: client });
    }

    return new Response("Not found", { status: 404 });
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer) {
    if (typeof message === "string" && message === "ping") {
      ws.send(JSON.stringify({ type: "pong", ts: Date.now() }));
    }
  }

  async webSocketClose(ws: WebSocket, code: number, reason: string) {
    try {
      ws.close(code, reason);
    } catch {}
  }
}
