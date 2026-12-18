-- « IF NOT EXISTS » : les bases créées avant l'arrivée des migrations ont déjà ces tables.

CREATE TABLE IF NOT EXISTS devices (
  device_id   TEXT PRIMARY KEY,
  type        TEXT NOT NULL CHECK (type IN ('agent', 'application')),
  name        TEXT NOT NULL,
  token_hash  TEXT NOT NULL UNIQUE,   -- SHA-256 du jeton, jamais le jeton
  info        TEXT,                   -- JSON envoyé par l'agent à la connexion
  created_at  INTEGER NOT NULL,
  last_seen   INTEGER,
  revoked_at  INTEGER                 -- une ligne révoquée reste : son identifiant n'est pas réattribué
);

CREATE TABLE IF NOT EXISTS commands (
  request_id    TEXT PRIMARY KEY,
  cmd_id        TEXT NOT NULL,
  parameters    TEXT NOT NULL,        -- JSON
  agent_id      TEXT NOT NULL REFERENCES devices (device_id),
  issued_by     TEXT NOT NULL,        -- device_id de l'application, ou 'ADMIN'
  status        TEXT NOT NULL CHECK (status IN ('waiting', 'running', 'done', 'failed')),
  result        TEXT,                 -- JSON
  error_code    TEXT,
  error_message TEXT,
  created_at    INTEGER NOT NULL,
  started_at    INTEGER,
  finished_at   INTEGER,
  expires_at    INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS commands_by_date ON commands (created_at);
CREATE INDEX IF NOT EXISTS commands_active ON commands (status, expires_at);

CREATE TABLE IF NOT EXISTS events (
  id        INTEGER PRIMARY KEY AUTOINCREMENT,
  at        INTEGER NOT NULL,
  level     TEXT NOT NULL CHECK (level IN ('info', 'warning', 'error')),
  message   TEXT NOT NULL,
  device_id TEXT
);
