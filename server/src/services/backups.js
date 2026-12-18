/**
 * Sauvegarde quotidienne de la base : une copie par jour dans un dossier, les plus
 * récentes gardées (7 par défaut). Faite au démarrage s'il manque celle du jour, puis
 * vérifiée toutes les heures. Une copie ratée est notée au journal, sans arrêter le serveur.
 */
const fs = require('node:fs')
const path = require('node:path')

const PREFIX = 'nexus-'
const SUFFIX = '.db'
const NAME = /^nexus-\d{4}-\d{2}-\d{2}\.db$/

/**
 * @param {{
 *   backup: (file: string) => void,
 *   folder: string,
 *   keep: number,
 *   journal: import('./journal').Journal,
 *   now?: () => Date,
 * }} deps
 */
function createBackups({ backup, folder, keep, journal, now = () => new Date() }) {
  /** nexus-2026-12-18.db, à la date locale du serveur. */
  const nameFor = (/** @type {Date} */ date) => {
    const pad = (/** @type {number} */ n) => String(n).padStart(2, '0')
    return `${PREFIX}${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}${SUFFIX}`
  }

  /** Les sauvegardes présentes, de la plus ancienne à la plus récente. */
  function list() {
    if (!fs.existsSync(folder)) return []
    return fs.readdirSync(folder).filter((name) => NAME.test(name)).sort()
  }

  /** Fait la copie du jour si elle manque, puis retire les plus anciennes. Renvoie le fichier créé, ou null. */
  function run() {
    const file = path.join(folder, nameFor(now()))
    let made = null
    if (!fs.existsSync(file)) {
      try {
        fs.mkdirSync(folder, { recursive: true })
        // Écrite sous un autre nom puis renommée : jamais de sauvegarde à moitié faite
        const partial = `${file}.partial`
        fs.rmSync(partial, { force: true })
        backup(partial)
        fs.renameSync(partial, file)
        made = file
        journal.info(`Database backed up: ${path.basename(file)}`)
      } catch (error) {
        journal.error(`Database backup failed: ${error instanceof Error ? error.message : error}`)
        return null
      }
    }
    for (const old of list().slice(0, Math.max(0, list().length - keep))) fs.rmSync(path.join(folder, old), { force: true })
    return made
  }

  return { run, list }
}

/** @typedef {ReturnType<typeof createBackups>} Backups */

module.exports = { createBackups }
