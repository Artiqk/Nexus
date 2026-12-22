/** Appareils enregistrés, et authentification par jeton. */

/** @import { AgentInfo, Device, DeviceType } from '../types' */

const crypto = require('node:crypto')
const { NexusError } = require('../shared/errors')
const { createFailures } = require('../shared/limiter')

const PREFIX = { agent: 'AGENT', application: 'APP' }
const NAME_MAX = 40

/** Jetons refusés par adresse IP ; au-delà, plus aucun jeton n'est lu depuis cette adresse jusqu'à la fin de la minute. */
const MAX_BAD_TOKENS = 30
const BAD_TOKEN_WINDOW = 60_000

/**
 * Le jeton contient déjà 256 bits d'aléa : un simple SHA-256 suffit pour le stocker.
 * (bcrypt et argon2 servent à ralentir l'attaque de mots de passe devinables.)
 * @param {string} token
 */
const hash = (token) => crypto.createHash('sha256').update(token).digest('hex')

/**
 * @param {unknown} name
 * @returns {string} le nom nettoyé
 */
function checkName(name) {
  const value = typeof name === 'string' ? name.trim() : ''
  if (value.length < 1 || value.length > NAME_MAX) {
    throw new NexusError('INVALID_NAME', `The name must be between 1 and ${NAME_MAX} characters.`)
  }
  return value
}

/**
 * @param {{
 *   table: import('../database').Database['devices'],
 *   journal: import('./journal').Journal,
 *   changes: import('./changes').Changes,
 * }} deps
 */
function createDevices({ table, journal, changes }) {
  /** @param {string} id */
  function mustExist(id) {
    const device = table.find(id)
    if (!device) throw new NexusError('DEVICE_NOT_FOUND', 'This device does not exist.')
    return device
  }

  const badTokens = createFailures({ max: MAX_BAD_TOKENS, window: BAD_TOKEN_WINDOW })

  return {
    /**
     * Crée un appareil et son jeton. C'est la seule fois où le jeton existe en clair
     * côté serveur : ensuite, seule son empreinte est conservée.
     *
     * @param {DeviceType} type
     * @param {string} name
     * @param {string | null} [unlockKey] clé publique du téléphone (services/unlocks.js)
     * @returns {{ device: Device, token: string }}
     */
    create(type, name, unlockKey = null) {
      const number = table.count(type) + 1
      const id = `${PREFIX[type]}-${String(number).padStart(3, '0')}`
      const token = `nxs_${crypto.randomBytes(32).toString('base64url')}`
      table.insert({ device_id: id, type, name: checkName(name), token_hash: hash(token), unlock_key: unlockKey, created_at: Date.now() })
      const device = mustExist(id)
      journal.info(`${device.name} joined Nexus`, id)
      changes.publish('device', id)
      return { device, token }
    },

    /**
     * @param {string | undefined} authorization en-tête « Bearer <jeton> »
     * @param {string} ip sert à limiter les essais
     * @returns {Device | null} null si le jeton est absent, faux ou révoqué
     */
    authenticate(authorization, ip) {
      if (badTokens.blocked(ip)) throw new NexusError('TOO_MANY_ATTEMPTS', 'Too many invalid tokens from this address. Try again in a minute.')
      const [scheme, token] = (authorization ?? '').split(' ')
      if (scheme.toLowerCase() !== 'bearer' || !token) return null
      const device = table.findByTokenHash(hash(token))
      if (!device && badTokens.add(ip)) journal.warning(`Too many invalid tokens from ${ip}: address blocked for a minute`)
      return device
    },

    /** Oublie les adresses qui ne sont plus bloquées. */
    sweep: () => badTokens.sweep(),

    /** @param {unknown} id */
    get: (id) => (typeof id === 'string' ? table.find(id) : null),
    list: () => table.list(),
    /** @param {string} id */
    unlockKey: (id) => table.unlockKey(id),

    /** Note que l'appareil vient de donner signe de vie. @param {string} id */
    touch(id) {
      table.setLastSeen(id, Date.now())
      changes.publish('device', id)
    },

    /** @param {string} id @param {AgentInfo} info */
    setInfo: (id, info) => table.setInfo(id, info),

    /** @param {string} id @param {unknown} name */
    rename(id, name) {
      mustExist(id)
      table.setName(id, checkName(name))
      changes.publish('device', id)
    },

    /** Le jeton cesse de fonctionner immédiatement. @param {string} id */
    revoke(id) {
      const device = mustExist(id)
      table.setRevoked(id, Date.now())
      journal.warning(`${device.name} was revoked`, id)
      changes.publish('revoked', id)
    },
  }
}

/** @typedef {ReturnType<typeof createDevices>} Devices */

module.exports = { createDevices, checkName }
