/**
 * Déverrouillage d'un PC par un téléphone (HACK). Le jeton seul ne suffit pas à commander :
 * le téléphone signe un défi avec une clé que seule l'empreinte ou le code du téléphone
 * débloque. Le PC reste ouvert à ce téléphone tant qu'il s'en sert.
 *
 * Les ouvertures vivent en mémoire : un redémarrage du serveur reverrouille tout. Seul le verrou
 * coupé (setLock) est gardé en base, pour un téléphone et un PC : ce PC s'ouvre sans empreinte.
 */

/** @import { Device } from '../types' */

const crypto = require('node:crypto')
const { NexusError } = require('../shared/errors')
const { createFailures } = require('../shared/limiter')

/** Le téléphone demande le défi une fois l'empreinte acceptée, et le signe aussitôt. */
const CHALLENGE_TTL = 30_000
const MAX_FAILURES = 10
const FAILURE_WINDOW = 60_000

/**
 * Ce que le téléphone signe : le défi ne vaut que pour cette action, ce téléphone et ce PC.
 * Une signature de HACK ne peut donc pas couper le verrou.
 * @param {'nexus-unlock' | 'nexus-lock-off'} action @param {string} deviceId @param {string} agentId @param {string} challenge
 */
const messageOf = (action, deviceId, agentId, challenge) => Buffer.from(`${action}:1:${deviceId}:${agentId}:${challenge}`)

/** @param {string} key SPKI en base64 */
const toPublicKey = (key) => crypto.createPublicKey({ key: Buffer.from(key, 'base64'), format: 'der', type: 'spki' })

/**
 * La clé publique donnée à l'appairage, si c'en est bien une (EC P-256).
 * @param {unknown} key
 * @returns {string}
 */
function checkUnlockKey(key) {
  try {
    if (typeof key === 'string' && toPublicKey(key).asymmetricKeyDetails?.namedCurve === 'prime256v1') return key
  } catch { /* illisible : même refus */ }
  throw new NexusError('INVALID_PARAMETER', 'This app did not send its unlock key. Update the app, then pair again with the same code.')
}

/**
 * @param {{
 *   table: import('../database').Database['locks'],
 *   devices: import('./devices').Devices,
 *   journal: import('./journal').Journal,
 *   idle: number,
 * }} deps
 */
function createUnlocks({ table, devices, journal, idle }) {
  /** @type {Map<string, { value: string, expires_at: number }>} un défi au plus par téléphone et par PC */
  const challenges = new Map()
  /** @type {Map<string, number>} « APP-001|AGENT-001 » → fin de l'ouverture */
  const open = new Map()
  const failures = createFailures({ max: MAX_FAILURES, window: FAILURE_WINDOW })

  /** @param {string} deviceId @param {string} agentId */
  const pairOf = (deviceId, agentId) => `${deviceId}|${agentId}`

  /** @param {unknown} agentId @returns {Device} */
  function agentOf(agentId) {
    const agent = devices.get(agentId)
    if (agent?.type !== 'agent') throw new NexusError('AGENT_NOT_FOUND', 'This agent does not exist.')
    return agent
  }

  /**
   * Vérifie le défi signé, et refuse sinon.
   * @param {'nexus-unlock' | 'nexus-lock-off'} action @param {Device} device @param {Device} agent @param {unknown} signature
   */
  function verify(action, device, agent, signature) {
    const id = device.device_id
    if (failures.blocked(id)) throw new NexusError('TOO_MANY_ATTEMPTS', 'Too many attempts. Try again in a minute.')
    const key = devices.unlockKey(id)
    if (!key) throw new NexusError('PAIR_AGAIN', 'This phone was paired before the HACK lock. Pair it again.')

    const pair = pairOf(id, agent.device_id)
    const challenge = challenges.get(pair)
    challenges.delete(pair) // usage unique, même raté
    const valid = challenge && challenge.expires_at >= Date.now() && typeof signature === 'string'
      && crypto.verify('sha256', messageOf(action, id, agent.device_id, challenge.value), toPublicKey(key), Buffer.from(signature, 'base64'))
    if (!valid) {
      failures.add(id)
      journal.warning(`${device.name} failed to unlock ${agent.name}`, agent.device_id)
      throw new NexusError('UNLOCK_REFUSED', 'The unlock was refused. Try again.')
    }
  }

  return {
    /** @param {Device} device @param {unknown} agentId */
    challenge(device, agentId) {
      const agent = agentOf(agentId)
      const value = crypto.randomBytes(32).toString('base64url')
      challenges.set(pairOf(device.device_id, agent.device_id), { value, expires_at: Date.now() + CHALLENGE_TTL })
      return { challenge: value, expires_in: CHALLENGE_TTL }
    },

    /** Ouvre le PC à ce téléphone si la signature du défi est bonne, ou si son verrou est coupé. @param {Device} device @param {unknown} agentId @param {unknown} signature */
    unlock(device, agentId, signature) {
      const agent = agentOf(agentId)
      if (!table.isOff(device.device_id, agent.device_id)) verify('nexus-unlock', device, agent, signature)
      open.set(pairOf(device.device_id, agent.device_id), Date.now() + idle)
      journal.info(`${device.name} unlocked ${agent.name}`, agent.device_id)
      return { idle_ms: idle }
    },

    /** Couper le verrou demande l'empreinte, le remettre non. @param {Device} device @param {unknown} agentId @param {unknown} on @param {unknown} signature */
    setLock(device, agentId, on, signature) {
      const agent = agentOf(agentId)
      if (typeof on !== 'boolean') throw new NexusError('INVALID_PARAMETER', '“on” must be true or false.')
      if (!on) verify('nexus-lock-off', device, agent, signature)
      table.set(device.device_id, agent.device_id, on)
      if (on) {
        open.delete(pairOf(device.device_id, agent.device_id)) // l'empreinte redevient due tout de suite
        journal.info(`${device.name} turned the lock on for ${agent.name}`, agent.device_id)
      } else journal.warning(`${device.name} turned the lock off for ${agent.name}`, agent.device_id)
      return { lock: on }
    },

    /** @param {string} deviceId @param {string} agentId */
    lockOn: (deviceId, agentId) => !table.isOff(deviceId, agentId),

    /** Refuse si le PC est verrouillé pour ce téléphone ; sinon, repousse le verrouillage. @param {string} deviceId @param {unknown} agentId */
    check(deviceId, agentId) {
      const agent = agentOf(agentId)
      if (table.isOff(deviceId, agent.device_id)) return
      const pair = pairOf(deviceId, agent.device_id)
      if ((open.get(pair) ?? 0) < Date.now()) throw new NexusError('LOCKED', 'This PC is locked. Unlock it with HACK.')
      open.set(pair, Date.now() + idle)
    },

    /** Un fichier part vers ce téléphone : le PC reste ouvert, mais ne se rouvre jamais. @param {string} deviceId @param {string} agentId */
    touch(deviceId, agentId) {
      const pair = pairOf(deviceId, agentId)
      if ((open.get(pair) ?? 0) >= Date.now()) open.set(pair, Date.now() + idle)
    },

    /** Oublie ce qui a expiré. */
    sweep() {
      const now = Date.now()
      for (const [pair, until] of open) if (until < now) open.delete(pair)
      for (const [pair, challenge] of challenges) if (challenge.expires_at < now) challenges.delete(pair)
      failures.sweep()
    },
  }
}

/** @typedef {ReturnType<typeof createUnlocks>} Unlocks */

module.exports = { createUnlocks, checkUnlockKey }
