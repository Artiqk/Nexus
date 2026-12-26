-- Droits de chaque téléphone. all_pcs : tous les PC et toutes les commandes. Les téléphones déjà
-- appairés le gardent ; un nouveau ne voit aucun PC avant d'avoir reçu un droit.
ALTER TABLE devices ADD COLUMN all_pcs INTEGER NOT NULL DEFAULT 0;
UPDATE devices SET all_pcs = 1 WHERE type = 'application';
CREATE TABLE rights (
  device_id  TEXT NOT NULL REFERENCES devices (device_id), -- le téléphone
  agent_id   TEXT NOT NULL REFERENCES devices (device_id),
  commands   TEXT,                   -- JSON : les cmd_id accordés ; NULL : toutes, même futures
  PRIMARY KEY (device_id, agent_id)
);
