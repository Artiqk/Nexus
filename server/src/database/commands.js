/** Table « commands ». */

/** @import { Command, Outcome } from '../types' */

/**
 * @param {any} row
 * @returns {Command}
 */
function toCommand(row) {
  const { parameters, result, error_code, error_message, ...command } = row
  return {
    ...command,
    parameters: JSON.parse(parameters),
    error: error_code ? { code: error_code, message: error_message } : null,
  }
}

/** @param {import('node:sqlite').DatabaseSync} db */
function createCommandTable(db) {
  const ACTIVE = "status IN ('waiting', 'running')"
  const sql = {
    insert: db.prepare(`INSERT INTO commands
      (request_id, cmd_id, parameters, agent_id, issued_by, status, created_at, expires_at)
      VALUES (?, ?, ?, ?, ?, 'waiting', ?, ?)`),
    byId: db.prepare('SELECT * FROM commands WHERE request_id = ?'),
    result: db.prepare('SELECT result FROM commands WHERE request_id = ?'),
    latest: db.prepare('SELECT * FROM commands ORDER BY created_at DESC, rowid DESC LIMIT ?'),
    latestOf: db.prepare('SELECT * FROM commands WHERE issued_by = ? ORDER BY created_at DESC, rowid DESC'),
    latestOfFor: db.prepare('SELECT * FROM commands WHERE issued_by = ? AND agent_id = ? AND cmd_id = ? ORDER BY created_at DESC, rowid DESC LIMIT ?'),
    start: db.prepare("UPDATE commands SET status = 'running', started_at = ? WHERE request_id = ? AND status = 'waiting'"),
    // La condition sur le statut garantit qu'une commande ne se termine qu'une fois.
    finish: db.prepare(`UPDATE commands
      SET status = ?, result = ?, error_code = ?, error_message = ?, finished_at = ?
      WHERE request_id = ? AND ${ACTIVE}`),
    active: db.prepare(`SELECT * FROM commands WHERE ${ACTIVE}`),
    activeOf: db.prepare(`SELECT * FROM commands WHERE agent_id = ? AND ${ACTIVE}`),
    expired: db.prepare(`SELECT * FROM commands WHERE ${ACTIVE} AND expires_at < ?`),
    activity: db.prepare(`SELECT finished_at / 60000 AS minute, SUM(status = 'done') AS done, SUM(status = 'failed') AS failed
      FROM commands WHERE finished_at >= ? GROUP BY minute ORDER BY minute`),
    removeBefore: db.prepare('DELETE FROM commands WHERE created_at < ?'),
  }

  return {
    /** @param {Pick<Command, 'request_id' | 'cmd_id' | 'parameters' | 'agent_id' | 'issued_by' | 'created_at' | 'expires_at'>} command */
    insert(command) {
      const { request_id, cmd_id, parameters, agent_id, issued_by, created_at, expires_at } = command
      sql.insert.run(request_id, cmd_id, JSON.stringify(parameters), agent_id, issued_by, created_at, expires_at)
    },

    /** @param {string} id @returns {Command | null} */
    find(id) {
      const row = sql.byId.get(id)
      return row ? toCommand(row) : null
    },

    /** Le résultat est lu à part : il peut être lourd. @param {string} id @returns {unknown} */
    findResult: (id) => JSON.parse(/** @type {string | null} */ (sql.result.get(id)?.result) ?? 'null'),

    /** Les plus récentes d'abord. @param {number} limit */
    list: (limit) => sql.latest.all(limit).map(toCommand),

    /** Les plus récentes d'abord, lues une par une : on s'arrête quand on veut. @param {string} issuedBy */
    *eachByIssuer(issuedBy) {
      for (const row of sql.latestOf.iterate(issuedBy)) yield toCommand(row)
    },
    /**
     * Les dernières commandes d'un appareil pour un PC et une commande (LAST RUN de l'application).
     * @param {string} issuedBy @param {string} agentId @param {string} cmdId @param {number} limit
     */
    listByIssuerFor: (issuedBy, agentId, cmdId, limit) => sql.latestOfFor.all(issuedBy, agentId, cmdId, limit).map(toCommand),

    /** Retourne false si la commande n'était pas en attente. @param {string} id @param {number} at */
    start: (id, at) => sql.start.run(at, id).changes > 0,

    /** Retourne false si la commande était déjà terminée. @param {string} id @param {Outcome} outcome @param {number} at */
    finish(id, outcome, at) {
      const result = outcome.status === 'done' ? JSON.stringify(outcome.result ?? null) : null
      const error = outcome.status === 'failed' ? outcome.error : null
      return sql.finish.run(outcome.status, result, error?.code ?? null, error?.message ?? null, at, id).changes > 0
    },

    listActive: () => sql.active.all().map(toCommand),
    /** @param {string} agentId */
    listActiveOf: (agentId) => sql.activeOf.all(agentId).map(toCommand),
    /** @param {number} now */
    listExpired: (now) => sql.expired.all(now).map(toCommand),

    /** Commandes terminées, minute par minute. @param {number} since */
    activity: (since) => /** @type {{ minute: number, done: number, failed: number }[]} */ (
      /** @type {unknown} */ (sql.activity.all(since))),

    /** @param {number} date */
    removeBefore: (date) => { sql.removeBefore.run(date) },
  }
}

module.exports = { createCommandTable }
