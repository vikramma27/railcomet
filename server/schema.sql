-- Railcomet's whole database. Safe to run again: nothing is dropped.
-- No PNR, ticket or watchlist is ever stored here.

-- One row per source: health, breaker and allowance ledger.
CREATE TABLE IF NOT EXISTS sources (
  id TEXT PRIMARY KEY,
  key_fp TEXT,                          -- 8 characters of a hash, to notice a changed key
  last_try INTEGER, last_ok INTEGER,
  last_err_at INTEGER, err_kind TEXT, err_text TEXT,
  fails INTEGER NOT NULL DEFAULT 0,
  open_until INTEGER NOT NULL DEFAULT 0,
  min_key INTEGER, min_used INTEGER NOT NULL DEFAULT 0,
  day_key TEXT, day_used INTEGER NOT NULL DEFAULT 0, day_user INTEGER NOT NULL DEFAULT 0,
  month_key TEXT, month_used INTEGER NOT NULL DEFAULT 0
);
INSERT OR IGNORE INTO sources(id) VALUES
  ('railradar'),('railcore'),('irctcdev'),('indianrailapi'),('railkit'),('sr-press'),('x-posts'),('x-embed'),('fcm');

CREATE TABLE IF NOT EXISTS events (
  seq INTEGER PRIMARY KEY AUTOINCREMENT,  -- the cursor phones ask with
  id TEXT NOT NULL UNIQUE,
  slot TEXT NOT NULL,                     -- train, subject and date: what the event is about
  detail TEXT NOT NULL,
  source TEXT NOT NULL,
  rank INTEGER NOT NULL,                  -- 3 official, 2 third_party, 1 unconfirmed
  active INTEGER NOT NULL DEFAULT 1,      -- 0 once a later event replaces it
  last_date TEXT,
  created_at INTEGER NOT NULL,
  body TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS events_slot ON events(slot);
CREATE INDEX IF NOT EXISTS events_created ON events(created_at);

-- What each source listed last time, to see changes without reading the events table.
CREATE TABLE IF NOT EXISTS lists (
  source TEXT PRIMARY KEY,
  hash TEXT, items TEXT NOT NULL DEFAULT '',
  pending INTEGER NOT NULL DEFAULT 0,
  etag TEXT, modified TEXT,
  updated_at INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS devices (
  id TEXT PRIMARY KEY,
  token TEXT NOT NULL UNIQUE,
  created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL,
  pending INTEGER NOT NULL DEFAULT 0,     -- events not yet announced to this phone
  fails INTEGER NOT NULL DEFAULT 0,
  retry_at INTEGER NOT NULL DEFAULT 0,
  last_ok INTEGER
);

-- Every phone that runs the app. `id` is made with this server's own secret from a number Android gives the app,
-- so it cannot be turned back into the phone. No name, number, model or place is kept.
CREATE TABLE IF NOT EXISTS installs (
  id TEXT PRIMARY KEY,
  kind TEXT NOT NULL,                     -- owner, phone, guest or off
  made_at INTEGER NOT NULL, made_day TEXT NOT NULL, seen_at INTEGER NOT NULL,
  min_key INTEGER, min_used INTEGER NOT NULL DEFAULT 0,
  day_key TEXT, day_used INTEGER NOT NULL DEFAULT 0, day_asks INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS installs_day ON installs(made_day);

-- Short-lived answers. A PNR never gets here.
CREATE TABLE IF NOT EXISTS cache (
  key TEXT PRIMARY KEY, source TEXT NOT NULL, body TEXT NOT NULL,
  fetched_at INTEGER NOT NULL, expires_at INTEGER NOT NULL
);

-- Small working values: Google's hourly access token, the request counter.
CREATE TABLE IF NOT EXISTS kv (
  key TEXT PRIMARY KEY, value TEXT NOT NULL, expires_at INTEGER NOT NULL
);

-- The railway's own accounts on X. `id` is X's number, which stays the same when the name changes.
CREATE TABLE IF NOT EXISTS x_accounts (
  id TEXT PRIMARY KEY, handle TEXT NOT NULL,
  newest INTEGER,                         -- everything up to this moment is known
  last_ok INTEGER, via TEXT
);
-- Every post ever looked at, kept for good, so that none is announced twice.
CREATE TABLE IF NOT EXISTS posts (
  id TEXT PRIMARY KEY, author TEXT NOT NULL, at INTEGER NOT NULL
);

-- The owner's private copy of a printed timetable. Only their own phones can ask for it, until the railway allows more.
CREATE TABLE IF NOT EXISTS files (
  name TEXT PRIMARY KEY, version TEXT NOT NULL, body TEXT NOT NULL, updated_at INTEGER NOT NULL
);
