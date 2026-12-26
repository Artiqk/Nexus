const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const test = require('node:test')
const { DatabaseSync } = require('node:sqlite')
const { migrate } = require('../../src/database/migrate')

const folder = path.join(__dirname, '..', '..', 'src', 'database', 'migrations')

test('migration 004 : garde les alertes, et leur compteur même si la table est vide', () => {
  for (const purged of [false, true]) {
    const db = new DatabaseSync(':memory:')
    for (const file of ['001-initial.sql', '002-alerts.sql', '003-routines.sql']) db.exec(fs.readFileSync(path.join(folder, file), 'utf8'))
    db.exec(`PRAGMA user_version = 3;
      INSERT INTO devices (device_id, type, name, token_hash, created_at) VALUES ('AGENT-001', 'agent', 'PC', 'x', 0);
      INSERT INTO alerts (id, at, kind, agent_id) VALUES (41, 1, 'online', 'AGENT-001')`)
    if (purged) db.exec('DELETE FROM alerts')
    migrate(db)
    assert.equal(db.prepare('SELECT COUNT(*) AS n FROM alerts').get().n, purged ? 0 : 1)
    db.exec("INSERT INTO alerts (at, kind, agent_id) VALUES (2, 'paired', 'AGENT-001')")
    assert.equal(db.prepare('SELECT MAX(id) AS id FROM alerts').get().id, 42)
    db.close()
  }
})

test('migration 007 : les téléphones déjà appairés gardent tous les PC', () => {
  const db = new DatabaseSync(':memory:')
  for (const file of fs.readdirSync(folder).sort().filter((name) => name < '007')) db.exec(fs.readFileSync(path.join(folder, file), 'utf8'))
  const insert = db.prepare("INSERT INTO devices (device_id, type, name, token_hash, created_at) VALUES (?, ?, 'x', ?, 0)")
  insert.run('APP-001', 'application', 'a')
  insert.run('AGENT-001', 'agent', 'b')
  db.exec('PRAGMA user_version = 6')
  migrate(db)
  insert.run('APP-002', 'application', 'c')
  assert.deepEqual(db.prepare('SELECT all_pcs FROM devices ORDER BY device_id').all().map((row) => row.all_pcs), [0, 1, 0])
  db.close()
})
