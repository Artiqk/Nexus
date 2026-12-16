/**
 * Appairage : l'administrateur crée un code à usage unique, l'appareil l'échange
 * contre un jeton. Les codes vivent en mémoire : ils durent quelques minutes, les
 * perdre au redémarrage est sans gravité.
 */

/** @import { Device, PairingCode } from '../types' */

const crypto = require('node:crypto')
const { NexusError } = require('../shared/errors')
const { checkName } = require('./devices')

// 32 caractères, sans I, L, O ni U, faciles à confondre. 8 caractères = 40 bits.
const ALPHABET = '0123456789ABCDEFGHJKMNPQRSTVWXYZ'
const CODE_LENGTH = 8

const MAX_FAILURES = 10
const FAILURE_WINDOW = 60_000

/** « k7qf 2m9x » et « K7QF-2M9X » désignent le même code. @param {unknown} code */
const normalize = (code) => String(code ?? '').toUpperCase().replace(/[^0-9A-Z]/g, '')

/**
 * @param {{
 *   devices: import('./devices').Devices,
 *   journal: import('./journal').Journal,
 *   changes: import('./changes').Changes,
 *   ttl: number,
 * }} deps
 */
function createPairing({ devices, journal, changes, ttl }) {
  /** @type {Map<string, PairingCode>} code normalisé → code */
  const codes = new Map()
  /** @type {Map<string, { count: number, resetAt: number }>} adresse IP → échecs récents */
  const failures = new Map()

  const list = () => [...codes.values()]
  const publish = () => changes.publish('codes', list())

  /** @param {string} ip */
  function failuresOf(ip) {
    const now = Date.now()
    let counter = failures.get(ip)
    if (!counter || counter.resetAt < now) failures.set(ip, (counter = { count: 0, resetAt: now + FAILURE_WINDOW }))
    return counter
  }

  return {
    list,

    /**
     * @param {unknown} type
     * @param {unknown} name nom que portera l'appareil
     * @returns {PairingCode}
     */
    create(type, name) {
      if (type !== 'agent' && type !== 'application') {
        throw new NexusError('INVALID_TYPE', 'The type must be “agent” or “application”.')
      }
      const raw = Array.from({ length: CODE_LENGTH }, () => ALPHABET[crypto.randomInt(ALPHABET.length)]).join('')
      const now = Date.now()
      /** @type {PairingCode} */
      const entry = { code: `${raw.slice(0, 4)}-${raw.slice(4)}`, type, name: checkName(name), created_at: now, expires_at: now + ttl }
      codes.set(raw, entry)
      publish()
      return entry
    },

    /**
     * Échange un code contre un appareil et son jeton.
     *
     * @param {unknown} code
     * @param {string} ip sert à limiter les essais
     * @returns {{ device: Device, token: string }}
     */
    claim(code, ip) {
      const counter = failuresOf(ip)
      if (counter.count >= MAX_FAILURES) {
        throw new NexusError('TOO_MANY_ATTEMPTS', 'Too many attempts. Try again in a minute.')
      }

      const key = normalize(code)
      const entry = codes.get(key)
      if (!entry || entry.expires_at < Date.now()) {
        counter.count++
        journal.warning(`Pairing code rejected (from ${ip})`)
        // Même réponse pour un code inconnu ou expiré : on ne donne pas d'indice.
        throw new NexusError('INVALID_CODE', 'This code is unknown or expired.')
      }

      codes.delete(key) // usage unique
      const created = devices.create(entry.type, entry.name)
      publish()
      return created
    },

    /** @param {string} code */
    cancel(code) {
      if (codes.delete(normalize(code))) publish()
    },

    /** Oublie ce qui a expiré. */
    sweep() {
      const now = Date.now()
      let expired = false
      for (const [key, entry] of codes) if (entry.expires_at < now) expired = codes.delete(key)
      for (const [ip, counter] of failures) if (counter.resetAt < now) failures.delete(ip)
      if (expired) publish()
    },
  }
}

/** @typedef {ReturnType<typeof createPairing>} Pairing */

module.exports = { createPairing }
