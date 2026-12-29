import test from "node:test";
import assert from "node:assert/strict";

// Mirror pure guard & validation rules to test without Cloudflare Workers runtime globals
function evaluateGuard(usage, op, deltaBytes, limits) {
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

function isValidObjectKey(objKey) {
  if (!objKey || objKey.length > 260) return false;
  if (objKey.startsWith("/") || objKey.includes("..") || objKey.includes("\\")) return false;
  return /^[a-zA-Z0-9._\-/]+$/.test(objKey);
}

const DEFAULT_LIMITS = {
  maxStorageBytes: 8_500_000_000,
  maxClassAOps: 800_000,
  maxClassBOps: 8_000_000,
  maxObjectBytes: 20_971_520,
  maxRequestsPerMin: 180,
};

test("allows normal InkFlow uploads well inside $0 free-tier buffer", () => {
  const res = evaluateGuard({ classAOps: 50, classBOps: 120, storedBytes: 50_000_000 }, "class_a_put", 250_000, DEFAULT_LIMITS);
  assert.equal(res.allowed, true);
});

test("hard-stops Class A writes before 1M Cloudflare free tier", () => {
  const res = evaluateGuard({ classAOps: 800_000, classBOps: 0, storedBytes: 0 }, "class_a_put", 1024, DEFAULT_LIMITS);
  assert.equal(res.allowed, false);
  assert.equal(res.reason, "FREE_TIER_GUARD_CLASS_A_LIMIT");
});

test("hard-stops R2 storage before 10 GB free tier (at 8.5 GB)", () => {
  const res = evaluateGuard({ classAOps: 100, classBOps: 100, storedBytes: 8_499_999_500 }, "class_a_put", 1024, DEFAULT_LIMITS);
  assert.equal(res.allowed, false);
  assert.equal(res.reason, "FREE_TIER_GUARD_STORAGE_LIMIT");
});

test("hard-stops Class B reads before 10M free tier (at 8M)", () => {
  const res = evaluateGuard({ classAOps: 10, classBOps: 8_000_000, storedBytes: 1000 }, "class_b_get", 0, DEFAULT_LIMITS);
  assert.equal(res.allowed, false);
  assert.equal(res.reason, "FREE_TIER_GUARD_CLASS_B_LIMIT");
});

test("allows deletions even when storage is at cap so users can free space", () => {
  const res = evaluateGuard({ classAOps: 500, classBOps: 0, storedBytes: 8_500_000_000 }, "class_a_delete", 0, DEFAULT_LIMITS);
  assert.equal(res.allowed, true);
});

test("rejects path traversal and unsafe object keys", () => {
  assert.equal(isValidObjectKey("meta/library.json"), true);
  assert.equal(isValidObjectKey("pages/nb-1/page_2.inkpage"), true);
  assert.equal(isValidObjectKey("assets/nb-1/hash_abc123.webp"), true);
  assert.equal(isValidObjectKey("../secret"), false);
  assert.equal(isValidObjectKey("/leading/slash"), false);
  assert.equal(isValidObjectKey("bad\\key"), false);
});

const ALLOWED_ORIGIN_PATTERNS = [
  /^https:\/\/inkflow-reader\.vercel\.app$/,
  /^https:\/\/inkflow-reader-[a-z0-9-]+\.vercel\.app$/,
  /^https:\/\/pageloft-bay\.vercel\.app$/,
  /^https:\/\/pageloft-[a-z0-9-]+\.vercel\.app$/,
  /^http:\/\/localhost(:\d+)?$/,
  /^http:\/\/127\.0\.0\.1(:\d+)?$/,
  /^tauri:\/\/localhost$/,
  /^https?:\/\/tauri\.localhost$/,
];

test("allows PageLoft Vercel, Tauri desktop, and localhost origins in CORS allowlist", () => {
  const resolve = (origin) => (ALLOWED_ORIGIN_PATTERNS.some((re) => re.test(origin)) ? origin : null);
  assert.equal(resolve("https://pageloft-bay.vercel.app"), "https://pageloft-bay.vercel.app");
  assert.equal(resolve("https://inkflow-reader.vercel.app"), "https://inkflow-reader.vercel.app");
  assert.equal(resolve("tauri://localhost"), "tauri://localhost");
  assert.equal(resolve("https://evil.example.com"), null);
});

const READER_SESSION_PREFIX = "ifsr_";
const READER_SESSION_RENEW_WINDOW_MS = 60 * 24 * 60 * 60 * 1000;
const READER_SESSION_TOUCH_INTERVAL_MS = 24 * 60 * 60 * 1000;

test("validates long-lived reader session prefix and sliding renewal window", () => {
  const isReader = (t) => t.startsWith(READER_SESSION_PREFIX) && t.length >= 32;
  const shouldRenew = (exp, lastUsed, now) =>
    exp - now < READER_SESSION_RENEW_WINDOW_MS || now - lastUsed > READER_SESSION_TOUCH_INTERVAL_MS;

  assert.equal(isReader("ifsr_" + "a".repeat(40)), true);
  assert.equal(isReader("ifsr_short"), false);
  assert.equal(isReader("eyJhbGciOiJSUzI1NiJ9.abc.def"), false);

  const now = 1_767_000_000_000;
  // Freshly used with 85 days left -> no D1 write needed
  assert.equal(shouldRenew(now + 85 * 86_400_000, now - 60_000, now), false);
  // Used 2 days ago -> touch/renew
  assert.equal(shouldRenew(now + 85 * 86_400_000, now - 2 * 86_400_000, now), true);
  // Fewer than 60 days remaining -> extend back to 90 days
  assert.equal(shouldRenew(now + 45 * 86_400_000, now - 10_000, now), true);
});
