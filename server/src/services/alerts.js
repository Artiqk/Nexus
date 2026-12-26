/**
 * Alertes pour le téléphone : un PC passe en ligne ou hors ligne, quelqu'un ouvre ou
 * déverrouille une session, un nouvel appareil est appairé. L'application les attend avec GET /api/v1/alerts (requête
 * longue), sans service de notification extérieur.
 *
 * Une coupure brève (redémarrage du Wi-Fi, mise à jour de l'agent) ne prévient
 * personne : l'alerte « hors ligne » n'est émise qu'après offlineGrace, et un retour
 * entre-temps n'émet rien du tout.
 */

/** @import { AgentMessage, Alert, AlertView, SessionDetail, SessionEventName } from '../types' */

/** @type {Record<SessionEventName, string>} */
const SESSION_WORDS = {
  logon: 'signed in',
  logoff: 'signed out',
  lock: 'locked the session',
  unlock: 'unlocked the session',
  remote_connect: 'connected remotely',
  remote_disconnect: 'disconnected remotely',
}

/** Au-delà, un agent qui s'emballe est ignoré jusqu'à la minute suivante. */
const SESSION_EVENTS_PER_MINUTE = 20
const MAX_BATCH = 100
const MAX_WAIT = 25_000

/**
 * Lit un événement de session envoyé par un agent. Rien n'y est sûr : on borne tout.
 * @param {AgentMessage} message
 * @returns {SessionDetail | null}
 */
function readSessionEvent(message) {
  const event = /** @type {SessionEventName} */ (message.event)
  if (typeof event !== 'string' || !Object.hasOwn(SESSION_WORDS, event)) return null
  const user = typeof message.user === 'string' && message.user.trim() ? message.user.trim().slice(0, 100) : null
  const id = Number.isInteger(message.session_id) ? /** @type {number} */ (message.session_id) : null
  return { event, user, session_id: id }
}

/**
 * @param {{
 *   table: import('../database').Database['alerts'],
 *   devices: import('./devices').Devices,
 *   journal: import('./journal').Journal,
 *   changes: import('./changes').Changes,
 *   hub: import('../websocket/hub').Hub,
 *   offlineGrace: number,
 * }} deps
 */
function createAlerts({ table, devices, journal, changes, hub, offlineGrace }) {
  /** @type {Map<string, NodeJS.Timeout>} */
  const pendingOffline = new Map()
  /** @type {Set<{ after: number, hears: (alert: Alert) => boolean, deliver: (alerts: Alert[]) => void }>} */
  const waiters = new Set()
  /** @type {Map<string, { minute: number, count: number }>} */
  const rates = new Map()

  /**
   * Les prochaines alertes que ce téléphone a le droit d'entendre. Le curseur passe aussi les
   * autres : sinon, elles finiraient par remplir toutes les lectures.
   * @param {number} after @param {(alert: Alert) => boolean} hears
   * @returns {{ cursor: number, alerts: Alert[] }}
   */
  function read(after, hears) {
    for (let cursor = after; ;) {
      const batch = table.after(cursor, MAX_BATCH)
      cursor = batch.at(-1)?.id ?? cursor
      const heard = batch.filter(hears)
      if (heard.length || !batch.length) return { cursor, alerts: heard }
    }
  }

  /** @param {Alert['kind']} kind @param {string} agentId @param {Alert['detail']} [detail] */
  function add(kind, agentId, detail = null) {
    table.insert({ at: Date.now(), kind, agent_id: agentId, detail })
    for (const waiter of [...waiters]) {
      const { cursor, alerts } = read(waiter.after, waiter.hears)
      waiter.after = cursor
      if (alerts.length) waiter.deliver(alerts)
    }
  }

  changes.subscribe((type, data) => {
    if (type !== 'paired') return
    const device = devices.get(data)
    if (device) add('paired', device.device_id, { type: device.type })
  })

  hub.on('online', (agentId) => {
    const pending = pendingOffline.get(agentId)
    if (pending) {
      // Revenu avant la fin du délai : personne n'a été prévenu du départ
      clearTimeout(pending)
      pendingOffline.delete(agentId)
      return
    }
    // Après un redémarrage du serveur, les agents déjà signalés en ligne reviennent sans bruit
    if (table.lastPresence(agentId) !== 'online') add('online', agentId)
  })

  hub.on('offline', (agentId) => {
    if (pendingOffline.has(agentId)) return
    pendingOffline.set(agentId, setTimeout(() => {
      pendingOffline.delete(agentId)
      if (!hub.status(agentId).online && devices.get(agentId)) add('offline', agentId)
    }, offlineGrace))
  })

  hub.on('message', (agentId, message) => {
    if (message.type !== 'session_event') return
    const detail = readSessionEvent(message)
    const name = devices.get(agentId)?.name ?? agentId
    if (!detail) return journal.warning(`${name} sent an unreadable session event`, agentId)

    const minute = Math.floor(Date.now() / 60_000)
    const rate = rates.get(agentId)
    if (rate?.minute === minute) {
      if (++rate.count > SESSION_EVENTS_PER_MINUTE) return
    } else {
      rates.set(agentId, { minute, count: 1 })
    }

    journal.info(`${name}: ${detail.user ?? 'someone'} ${SESSION_WORDS[detail.event]}`, agentId)
    add('session', agentId, detail)
  })

  return {
    /** Numéro de la dernière alerte : le point de départ d'une application qui s'abonne. */
    cursor: () => table.lastId(),

    /**
     * Les alertes après « after ». S'il n'y en a pas encore, attend jusqu'à wait ms
     * qu'il en arrive. cancel() libère l'attente si le client part avant.
     * @param {number} after
     * @param {number} wait
     * @param {(alert: Alert) => boolean} hears
     * @returns {{ result: Promise<{ cursor: number, alerts: Alert[] }>, cancel: () => void }}
     */
    wait(after, wait, hears) {
      const ready = read(after, hears)
      if (ready.alerts.length || wait <= 0) return { result: Promise.resolve(ready), cancel: () => {} }

      /** @type {() => void} */
      let cancel = () => {}
      const result = new Promise((resolve) => {
        const waiter = {
          after: ready.cursor,
          hears,
          /** @param {Alert[]} alerts */
          deliver(alerts) {
            clearTimeout(timer)
            waiters.delete(waiter)
            resolve({ cursor: waiter.after, alerts })
          },
        }
        const timer = setTimeout(() => waiter.deliver([]), Math.min(wait, MAX_WAIT))
        waiters.add(waiter)
        cancel = () => waiter.deliver([])
      })
      return { result, cancel }
    },

    /** @param {Alert} alert @returns {AlertView} */
    view: (alert) => ({ ...alert, agent_name: devices.get(alert.agent_id)?.name ?? alert.agent_id }),

    /** @param {number} date */
    purge: (date) => table.removeBefore(date),

    close() {
      for (const timer of pendingOffline.values()) clearTimeout(timer)
      pendingOffline.clear()
      for (const waiter of [...waiters]) waiter.deliver([])
    },
  }
}

/** @typedef {ReturnType<typeof createAlerts>} Alerts */

module.exports = { createAlerts, MAX_WAIT }
