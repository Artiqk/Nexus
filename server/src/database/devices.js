/** Table « devices ». Les appareils révoqués restent en base mais ne sont plus jamais retournés. */

/** @import { AgentInfo, Device, DeviceType } from '../types' */

/**
 * @param {any} row
 * @returns {Device | null}
 */
function toDevice(row) {
  if (!row) return null
  const { token_hash, unlock_key, all_pcs, info, ...device } = row // l'empreinte du jeton ne sort pas d'ici
  return { ...device, info: info ? JSON.parse(info) : null }
}

/** @param {import('node:sqlite').DatabaseSync} db */
function createDeviceTable(db) {
  const sql = {
    count: db.prepare('SELECT COUNT(*) AS n FROM devices WHERE type = ?'),
    insert: db.prepare('INSERT INTO devices (device_id, type, name, token_hash, unlock_key, created_at) VALUES (?, ?, ?, ?, ?, ?)'),
    unlockKey: db.prepare('SELECT unlock_key FROM devices WHERE device_id = ? AND revoked_at IS NULL'),
    byId: db.prepare('SELECT * FROM devices WHERE device_id = ? AND revoked_at IS NULL'),
    byToken: db.prepare('SELECT * FROM devices WHERE token_hash = ? AND revoked_at IS NULL'),
    all: db.prepare('SELECT * FROM devices WHERE revoked_at IS NULL ORDER BY created_at, device_id'),
    setLastSeen: db.prepare('UPDATE devices SET last_seen = ? WHERE device_id = ?'),
    setInfo: db.prepare('UPDATE devices SET info = ? WHERE device_id = ?'),
    setName: db.prepare('UPDATE devices SET name = ? WHERE device_id = ?'),
    setRevoked: db.prepare('UPDATE devices SET revoked_at = ? WHERE device_id = ?'),
  }

  return {
    /** Nombre d'appareils jamais créés de ce type, révoqués compris. @param {DeviceType} type */
    count: (type) => Number(sql.count.get(type)?.n),

    /** @param {{ device_id: string, type: DeviceType, name: string, token_hash: string, unlock_key: string | null, created_at: number }} device */
    insert: ({ device_id, type, name, token_hash, unlock_key, created_at }) => { sql.insert.run(device_id, type, name, token_hash, unlock_key, created_at) },

    /** @param {string} id @returns {string | null} */
    unlockKey: (id) => /** @type {{ unlock_key: string | null } | undefined} */ (sql.unlockKey.get(id))?.unlock_key ?? null,

    /** @param {string} id */
    find: (id) => toDevice(sql.byId.get(id)),

    /** @param {string} tokenHash */
    findByTokenHash: (tokenHash) => toDevice(sql.byToken.get(tokenHash)),

    list: () => sql.all.all().map((row) => /** @type {Device} */ (toDevice(row))),

    /** @param {string} id @param {number} at */
    setLastSeen: (id, at) => { sql.setLastSeen.run(at, id) },

    /** @param {string} id @param {AgentInfo} info */
    setInfo: (id, info) => { sql.setInfo.run(JSON.stringify(info), id) },

    /** @param {string} id @param {string} name */
    setName: (id, name) => { sql.setName.run(name, id) },

    /** @param {string} id @param {number} at */
    setRevoked: (id, at) => { sql.setRevoked.run(at, id) },
  }
}

module.exports = { createDeviceTable }
