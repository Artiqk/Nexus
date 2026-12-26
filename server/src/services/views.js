/**
 * Ce qu'on montre à l'extérieur. Réunit ce que savent la base (nom, système) et le
 * hub (en ligne, latence), sans jamais laisser sortir un jeton ou un WebSocket.
 */

/** @import { AgentInfo, AgentView, Device } from '../types' */

const catalogue = require('../catalogue')
const { version } = require('../../package.json')

/** @type {AgentInfo} */
const NO_INFO = { hostname: null, os: null, agent_version: null, commands: [], apps: [], can_abort: false, can_powershell: false }

/**
 * @param {{
 *   devices: import('./devices').Devices,
 *   pairing: import('./pairing').Pairing,
 *   commands: import('./commands').Commands,
 *   journal: import('./journal').Journal,
 *   hub: import('../websocket/hub').Hub,
 *   publicUrl: () => string,
 *   addresses: () => string[],
 *   rights: import('./rights').Rights,
 *   agentVersion: import('./agent-version').AgentVersion,
 * }} deps
 */
function createViews({ devices, pairing, commands, journal, hub, publicUrl, addresses, rights, agentVersion }) {
  const startedAt = Date.now()

  /** @param {Device} device @returns {AgentView} */
  function agent(device) {
    const link = hub.status(device.device_id)
    const active = commands.activeCount(device.device_id)
    return {
      ...(device.info ?? NO_INFO),
      device_id: device.device_id,
      name: device.name,
      status: !link.online ? 'offline' : active ? 'busy' : 'online',
      active_commands: active,
      latency_ms: link.latency_ms,
      connected_since: link.connected_since,
      last_seen: device.last_seen,
      // Un agent qui n'annonce pas la commande ne sait pas se mettre à jour : rien à proposer.
      update: device.info?.commands.includes('agent_update') ? agentVersion.newerThan(device.info.agent_version) : null,
    }
  }

  /** Un appareil, vu par le tableau de bord. @param {string} id */
  function device(id) {
    const found = devices.get(id)
    if (!found) return null
    const { device_id, type, name, created_at, last_seen } = found
    if (type === 'application') return { device_id, type, name, created_at, last_seen, ...rights.of(id) }
    return { ...agent(found), type, created_at, latency_history: hub.status(id).latency_history }
  }

  return {
    agent,
    device,
    /** Tout ce qu'il faut au tableau de bord pour s'afficher. */
    dashboard: () => ({
      server: { version, node: process.version, started_at: startedAt, now: Date.now(), public_url: publicUrl(), addresses: addresses() },
      catalogue: { categories: catalogue.categories, commands: catalogue.commands },
      devices: devices.list().map((item) => device(item.device_id)),
      codes: pairing.list(),
      commands: commands.list(),
      events: journal.list(),
      activity: commands.activity(),
    }),
  }
}

/** @typedef {ReturnType<typeof createViews>} Views */

module.exports = { createViews }
