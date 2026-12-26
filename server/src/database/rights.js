/** Table « rights » : ce que chaque téléphone peut faire sur chaque PC. Pas de ligne : aucun accès. */

/** @param {import('node:sqlite').DatabaseSync} db */
function createRightTable(db) {
  const sql = {
    allPcs: db.prepare('SELECT all_pcs FROM devices WHERE device_id = ?'),
    setAllPcs: db.prepare('UPDATE devices SET all_pcs = ? WHERE device_id = ?'),
    find: db.prepare('SELECT commands FROM rights WHERE device_id = ? AND agent_id = ?'),
    listOf: db.prepare('SELECT agent_id, commands FROM rights WHERE device_id = ?'),
    set: db.prepare('INSERT OR REPLACE INTO rights (device_id, agent_id, commands) VALUES (?, ?, ?)'),
    remove: db.prepare('DELETE FROM rights WHERE device_id = ? AND agent_id = ?'),
  }
  /** @param {any} row @returns {string[] | 'all'} */
  const granted = (row) => (row.commands === null ? 'all' : JSON.parse(row.commands))

  return {
    /** @param {string} deviceId */
    allPcs: (deviceId) => sql.allPcs.get(deviceId)?.all_pcs === 1,

    /** @param {string} deviceId @param {boolean} on */
    setAllPcs: (deviceId, on) => { sql.setAllPcs.run(on ? 1 : 0, deviceId) },

    /** Les commandes accordées, ou null sans aucun accès. @param {string} deviceId @param {string} agentId */
    find(deviceId, agentId) {
      const row = sql.find.get(deviceId, agentId)
      return row ? granted(row) : null
    },

    /** @param {string} deviceId @returns {Record<string, string[] | 'all'>} */
    listOf: (deviceId) => Object.fromEntries(sql.listOf.all(deviceId).map((row) => [row.agent_id, granted(row)])),

    /** Une liste vide retire l'accès. @param {string} deviceId @param {string} agentId @param {string[] | 'all'} commands */
    set(deviceId, agentId, commands) {
      if (commands.length === 0) sql.remove.run(deviceId, agentId)
      else sql.set.run(deviceId, agentId, commands === 'all' ? null : JSON.stringify(commands))
    },
  }
}

module.exports = { createRightTable }
