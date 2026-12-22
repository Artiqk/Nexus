/** Table « lock_off » : les PC qu'un téléphone ouvre sans empreinte. */

/** @param {import('node:sqlite').DatabaseSync} db */
function createLockTable(db) {
  const sql = {
    find: db.prepare('SELECT 1 FROM lock_off WHERE device_id = ? AND agent_id = ?'),
    insert: db.prepare('INSERT OR IGNORE INTO lock_off (device_id, agent_id) VALUES (?, ?)'),
    remove: db.prepare('DELETE FROM lock_off WHERE device_id = ? AND agent_id = ?'),
  }

  return {
    /** @param {string} deviceId @param {string} agentId */
    isOff: (deviceId, agentId) => sql.find.get(deviceId, agentId) !== undefined,

    /** @param {string} deviceId @param {string} agentId @param {boolean} on */
    set: (deviceId, agentId, on) => { (on ? sql.remove : sql.insert).run(deviceId, agentId) },
  }
}

module.exports = { createLockTable }
