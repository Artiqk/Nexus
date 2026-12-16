/** Table « events » : le journal. */

/** @import { EventLevel, JournalEvent } from '../types' */

/** @param {import('node:sqlite').DatabaseSync} db */
function createEventTable(db) {
  const sql = {
    insert: db.prepare('INSERT INTO events (at, level, message, device_id) VALUES (?, ?, ?, ?)'),
    latest: db.prepare('SELECT * FROM events ORDER BY id DESC LIMIT ?'),
    removeBefore: db.prepare('DELETE FROM events WHERE at < ?'),
  }

  return {
    /**
     * @param {{ at: number, level: EventLevel, message: string, device_id: string | null }} event
     * @returns {JournalEvent}
     */
    insert(event) {
      const { lastInsertRowid } = sql.insert.run(event.at, event.level, event.message, event.device_id)
      return { id: Number(lastInsertRowid), ...event }
    },

    /** Les plus récents d'abord. @param {number} limit */
    list: (limit) => /** @type {JournalEvent[]} */ (/** @type {unknown} */ (sql.latest.all(limit))),

    /** @param {number} date */
    removeBefore: (date) => { sql.removeBefore.run(date) },
  }
}

module.exports = { createEventTable }
