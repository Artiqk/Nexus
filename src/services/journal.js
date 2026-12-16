/** Journal du serveur : ce qui s'est passé, en phrases lisibles. */

/** @import { EventLevel } from '../types' */

/**
 * @param {{
 *   events: import('../database').Database['events'],
 *   changes: import('./changes').Changes,
 * }} deps
 */
function createJournal({ events, changes }) {
  /** @param {EventLevel} level @param {string} message @param {string | null} deviceId */
  function log(level, message, deviceId) {
    changes.publish('event', events.insert({ at: Date.now(), level, message, device_id: deviceId }))
  }

  return {
    /** @param {string} message @param {string | null} [deviceId] */
    info: (message, deviceId = null) => log('info', message, deviceId),
    /** @param {string} message @param {string | null} [deviceId] */
    warning: (message, deviceId = null) => log('warning', message, deviceId),
    /** @param {string} message @param {string | null} [deviceId] */
    error: (message, deviceId = null) => log('error', message, deviceId),
    list: (limit = 200) => events.list(limit),
    /** @param {number} date */
    purge: (date) => events.removeBefore(date),
  }
}

/** @typedef {ReturnType<typeof createJournal>} Journal */

module.exports = { createJournal }
