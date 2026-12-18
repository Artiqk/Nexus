/** Table « routines » : les suites de commandes de chaque PC. */

/** @import { Routine, RoutineStep } from '../types' */

/** @param {any} row @returns {Routine} */
const toRoutine = (row) => ({
  id: row.id,
  agent_id: row.agent_id,
  name: row.name,
  steps: JSON.parse(row.steps),
  stop_on_failure: row.stop_on_failure === 1,
  wait_between: row.wait_between === 1,
  created_at: row.created_at,
  updated_at: row.updated_at,
})

/** @param {import('node:sqlite').DatabaseSync} db */
function createRoutineTable(db) {
  const sql = {
    insert: db.prepare('INSERT INTO routines (agent_id, name, steps, stop_on_failure, wait_between, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)'),
    update: db.prepare('UPDATE routines SET name = ?, steps = ?, stop_on_failure = ?, wait_between = ?, updated_at = ? WHERE id = ?'),
    find: db.prepare('SELECT * FROM routines WHERE id = ?'),
    listOf: db.prepare('SELECT * FROM routines WHERE agent_id = ? ORDER BY id'),
    countOf: db.prepare('SELECT COUNT(*) AS count FROM routines WHERE agent_id = ?'),
    remove: db.prepare('DELETE FROM routines WHERE id = ?'),
  }

  return {
    /**
     * @param {{ agent_id: string, name: string, steps: RoutineStep[], stop_on_failure: boolean, wait_between: boolean }} routine
     * @param {number} now
     * @returns {number}
     */
    insert(routine, now) {
      const { lastInsertRowid } = sql.insert.run(routine.agent_id, routine.name, JSON.stringify(routine.steps),
        routine.stop_on_failure ? 1 : 0, routine.wait_between ? 1 : 0, now, now)
      return Number(lastInsertRowid)
    },

    /**
     * @param {number} id
     * @param {{ name: string, steps: RoutineStep[], stop_on_failure: boolean, wait_between: boolean }} routine
     * @param {number} now
     */
    update(id, routine, now) {
      sql.update.run(routine.name, JSON.stringify(routine.steps), routine.stop_on_failure ? 1 : 0, routine.wait_between ? 1 : 0, now, id)
    },

    /** @param {number} id @returns {Routine | null} */
    find(id) {
      const row = sql.find.get(id)
      return row ? toRoutine(row) : null
    },

    /** @param {string} agentId @returns {Routine[]} */
    listOf: (agentId) => sql.listOf.all(agentId).map(toRoutine),

    /** @param {string} agentId */
    countOf: (agentId) => Number(/** @type {{ count: number }} */ (sql.countOf.get(agentId)).count),

    /** @param {number} id */
    remove: (id) => { sql.remove.run(id) },
  }
}

module.exports = { createRoutineTable }
