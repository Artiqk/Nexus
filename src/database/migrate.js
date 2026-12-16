/**
 * Évolution du schéma. Chaque fichier de migrations/ est appliqué une seule fois,
 * dans l'ordre de son numéro. SQLite retient le dernier numéro dans « user_version ».
 *
 * Pour changer le schéma : ajouter un fichier 002-….sql. Ne jamais modifier une
 * migration déjà publiée, elle ne serait pas rejouée sur les bases existantes.
 */
const fs = require('node:fs')
const path = require('node:path')

const FOLDER = path.join(__dirname, 'migrations')

/** @param {import('node:sqlite').DatabaseSync} db */
function migrate(db) {
  const row = /** @type {{ user_version: number }} */ (db.prepare('PRAGMA user_version').get())
  const files = fs.readdirSync(FOLDER).filter((file) => file.endsWith('.sql')).sort()

  for (const file of files) {
    const number = Number.parseInt(file, 10)
    if (number <= row.user_version) continue
    db.exec('BEGIN')
    try {
      db.exec(fs.readFileSync(path.join(FOLDER, file), 'utf8'))
      db.exec(`PRAGMA user_version = ${number}`)
      db.exec('COMMIT')
    } catch (error) {
      db.exec('ROLLBACK')
      throw new Error(`Migration ${file} failed`, { cause: error })
    }
  }
}

module.exports = { migrate }
