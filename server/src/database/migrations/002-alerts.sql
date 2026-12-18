-- Alertes destinées au téléphone : un PC passe en ligne ou hors ligne, une session
-- s'ouvre ou se déverrouille. L'application les lit avec GET /api/v1/alerts.
CREATE TABLE alerts (
  id        INTEGER PRIMARY KEY AUTOINCREMENT,
  at        INTEGER NOT NULL,
  kind      TEXT NOT NULL CHECK (kind IN ('online', 'offline', 'session')),
  agent_id  TEXT NOT NULL REFERENCES devices (device_id),
  detail    TEXT                     -- JSON : événement de session, utilisateur
);
CREATE INDEX alerts_by_date ON alerts (at);
