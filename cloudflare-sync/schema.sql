-- InkFlow Live Sync + Hard $0.00 Free-Tier Circuit Breaker Schema (Cloudflare D1)

CREATE TABLE IF NOT EXISTS usage_monthly (
    month_key TEXT PRIMARY KEY,
    class_a_ops INTEGER NOT NULL DEFAULT 0,
    class_b_ops INTEGER NOT NULL DEFAULT 0,
    stored_bytes INTEGER NOT NULL DEFAULT 0,
    updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS account_state (
    account_sub TEXT PRIMARY KEY,
    email TEXT NOT NULL,
    current_rev INTEGER NOT NULL DEFAULT 0,
    stored_bytes INTEGER NOT NULL DEFAULT 0,
    updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS sync_objects (
    account_sub TEXT NOT NULL,
    obj_key TEXT NOT NULL,
    r2_key TEXT NOT NULL,
    sha256 TEXT NOT NULL,
    size_bytes INTEGER NOT NULL,
    content_type TEXT NOT NULL,
    updated_at INTEGER NOT NULL,
    rev INTEGER NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (account_sub, obj_key)
);

CREATE INDEX IF NOT EXISTS idx_sync_objects_rev ON sync_objects(account_sub, rev);

CREATE TABLE IF NOT EXISTS sync_revisions (
    account_sub TEXT NOT NULL,
    rev INTEGER NOT NULL,
    obj_key TEXT NOT NULL,
    op TEXT NOT NULL,
    sha256 TEXT,
    size_bytes INTEGER NOT NULL DEFAULT 0,
    updated_at INTEGER NOT NULL,
    device_id TEXT,
    PRIMARY KEY (account_sub, rev)
);

CREATE TABLE IF NOT EXISTS rate_limits (
    bucket_key TEXT PRIMARY KEY,
    req_count INTEGER NOT NULL DEFAULT 0,
    window_start INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS ws_tickets (
    ticket TEXT PRIMARY KEY,
    account_sub TEXT NOT NULL,
    email TEXT NOT NULL,
    device_id TEXT,
    expires_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS reader_sessions (
    token_hash TEXT PRIMARY KEY,
    account_sub TEXT NOT NULL,
    email TEXT NOT NULL,
    name TEXT,
    picture TEXT,
    created_at INTEGER NOT NULL,
    last_used_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_reader_sessions_exp ON reader_sessions(expires_at);
