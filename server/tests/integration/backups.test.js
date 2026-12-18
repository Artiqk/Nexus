/** Sauvegarde quotidienne de la base : une par jour, les 7 plus récentes gardées. */
const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { DatabaseSync } = require('node:sqlite')
const { openDatabase } = require('../../src/database')
const { createBackups } = require('../../src/services/backups')

const journal = /** @type {any} */ ({ info() {}, error(message) { throw new Error(message) } })

test('sauvegarde : une copie lisible par jour, jamais deux, les 7 dernières gardées', () => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-backup-'))
  const database = openDatabase(path.join(folder, 'nexus.db'))
  let day = new Date(2026, 11, 1, 12)
  const backups = createBackups({ backup: database.backup, folder: path.join(folder, 'backups'), keep: 7, journal, now: () => day })

  const first = backups.run()
  assert.ok(first && fs.existsSync(first))
  assert.equal(backups.run(), null, 'pas une deuxième copie le même jour')
  const copy = new DatabaseSync(/** @type {string} */ (first), { readOnly: true })
  assert.ok(copy.prepare("SELECT count(*) AS n FROM sqlite_master WHERE type = 'table'").get()?.n)
  copy.close()

  for (let i = 1; i <= 9; i++) {
    day = new Date(2026, 11, 1 + i, 12)
    backups.run()
  }
  assert.deepEqual(backups.list(), ['04', '05', '06', '07', '08', '09', '10'].map((d) => `nexus-2026-12-${d}.db`))
  assert.ok(fs.readdirSync(path.join(folder, 'backups')).every((name) => !name.endsWith('.partial')))
  database.close()
  fs.rmSync(folder, { recursive: true, force: true })
})
