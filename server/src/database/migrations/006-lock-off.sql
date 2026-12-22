-- PC dont le propriétaire a coupé le verrou HACK pour un téléphone. Pas de ligne : verrou actif.
CREATE TABLE lock_off (
  device_id  TEXT NOT NULL REFERENCES devices (device_id), -- le téléphone
  agent_id   TEXT NOT NULL REFERENCES devices (device_id),
  PRIMARY KEY (device_id, agent_id)
);
