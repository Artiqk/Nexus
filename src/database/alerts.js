/** Table « alerts » : ce que le téléphone doit apprendre sans le demander. */

/** @import { Alert, AlertKind, SessionDetail } from '../types' */

/** @param {any} row @returns {Alert} */
const toAlert = (row) => ({ id: row.id, at: row.at, kind: row.kind, agent_id: row.agent_id, detail: row.detail ? JSON.parse(row.detail) : null })

/** @param {import('node:sqlite').DatabaseSync} db */
function createAlertTable(db) {
  const sql = {
    insert: db.prepare('INSERT INTO alerts (at, kind, agent_id, detail) VALUES (?, ?, ?, ?)'),
    after: db.prepare('SELECT * FROM alerts WHERE id > ? ORDER BY id LIMIT ?'),
    last: db.prepare('SELECT COALESCE(MAX(id), 0) AS id FROM alerts'),
    presence: db.prepare("SELECT kind FROM alerts WHERE agent_id = ? AND kind IN ('online', 'offline') ORDER BY id DESC LIMIT 1"),
    removeBefore: db.prepare('DELETE FROM alerts WHERE at < ?'),
  }

  return {
    /**
     * @param {{ at: number, kind: AlertKind, agent_id: string, detail: SessionDetail | null }} alert
     * @returns {Alert}
     */
    insert(alert) {
      const detail = alert.detail ? JSON.stringify(alert.detail) : null
      const { lastInsertRowid } = sql.insert.run(alert.at, alert.kind, alert.agent_id, detail)
      return { id: Number(lastInsertRowid), ...alert }
    },

    /** Les alertes postérieures à id, les plus anciennes d'abord. @param {number} id @param {number} limit */
    after: (id, limit) => sql.after.all(id, limit).map(toAlert),

    /** Le numéro de la dernière alerte, 0 s'il n'y en a pas. */
    lastId: () => Number(/** @type {{ id: number }} */ (sql.last.get()).id),

    /** La dernière présence signalée d'un agent, ou null. @param {string} agentId @returns {AlertKind | null} */
    lastPresence: (agentId) => /** @type {{ kind: AlertKind } | undefined} */ (sql.presence.get(agentId))?.kind ?? null,

    /** @param {number} date */
    removeBefore: (date) => { sql.removeBefore.run(date) },
  }
}

module.exports = { createAlertTable }
