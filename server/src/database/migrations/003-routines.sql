-- Routines : une suite de commandes d'un PC, lancées l'une après l'autre par le
-- téléphone. Créées sur le téléphone, gardées ici pour survivre à une réinstallation.
CREATE TABLE routines (
  id               INTEGER PRIMARY KEY AUTOINCREMENT,
  agent_id         TEXT NOT NULL REFERENCES devices (device_id) ON DELETE CASCADE,
  name             TEXT NOT NULL,
  steps            TEXT NOT NULL,           -- JSON : [{ cmd_id, parameters }]
  stop_on_failure  INTEGER NOT NULL DEFAULT 1,
  wait_between     INTEGER NOT NULL DEFAULT 0,
  created_at       INTEGER NOT NULL,
  updated_at       INTEGER NOT NULL
);
CREATE INDEX routines_by_agent ON routines (agent_id);
