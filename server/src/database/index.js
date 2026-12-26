/**
 * Accès à la base SQLite, via le module intégré à Node (rien à compiler).
 *
 * Ce dossier est le seul à contenir du SQL. Il lit et écrit, sans appliquer de
 * règle : les décisions se prennent dans services/.
 */
const fs = require('node:fs')
const path = require('node:path')
const { DatabaseSync } = require('node:sqlite')
const { migrate } = require('./migrate')
const { createDeviceTable } = require('./devices')
const { createCommandTable } = require('./commands')
const { createEventTable } = require('./events')
const { createAlertTable } = require('./alerts')
const { createRoutineTable } = require('./routines')
const { createLockTable } = require('./locks')
const { createRightTable } = require('./rights')

/** @param {string} file chemin du fichier, ou « :memory: » pour les tests */
function openDatabase(file) {
  if (file !== ':memory:') fs.mkdirSync(path.dirname(file), { recursive: true })
  const db = new DatabaseSync(file)
  db.exec('PRAGMA journal_mode = WAL; PRAGMA foreign_keys = ON;')
  migrate(db)

  return {
    devices: createDeviceTable(db),
    commands: createCommandTable(db),
    events: createEventTable(db),
    alerts: createAlertTable(db),
    routines: createRoutineTable(db),
    locks: createLockTable(db),
    rights: createRightTable(db),
    /** Une copie complète et cohérente de la base dans file (qui ne doit pas exister). */
    backup: (/** @type {string} */ file) => { db.prepare('VACUUM INTO ?').run(file) },
    close: () => db.close(),
  }
}

/** @typedef {ReturnType<typeof openDatabase>} Database */

module.exports = { openDatabase }
