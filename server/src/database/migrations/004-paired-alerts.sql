-- Nouvelle alerte « paired » : un téléphone ou un PC vient d'être appairé. SQLite ne sait pas
-- modifier un CHECK : la table est recopiée. Son compteur aussi, sinon une table vidée par la
-- purge repartirait de 1, derrière le curseur gardé par les téléphones.
CREATE TABLE alerts_new (
  id        INTEGER PRIMARY KEY AUTOINCREMENT,
  at        INTEGER NOT NULL,
  kind      TEXT NOT NULL CHECK (kind IN ('online', 'offline', 'session', 'paired')),
  agent_id  TEXT NOT NULL REFERENCES devices (device_id), -- l'appareil appairé, même un téléphone, pour « paired »
  detail    TEXT                     -- JSON : événement de session, ou type de l'appareil appairé
);
INSERT INTO alerts_new SELECT id, at, kind, agent_id, detail FROM alerts;
DELETE FROM sqlite_sequence WHERE name = 'alerts_new';
INSERT INTO sqlite_sequence (name, seq) SELECT 'alerts_new', seq FROM sqlite_sequence WHERE name = 'alerts';
DROP TABLE alerts;
ALTER TABLE alerts_new RENAME TO alerts;
CREATE INDEX alerts_by_date ON alerts (at);
