/** Lecture du message « hello », par lequel un agent se présente. */

/** @import { AgentInfo, AgentMessage } from '../types' */

/** @param {unknown} value @param {number} max */
const text = (value, max) => (typeof value === 'string' ? value.slice(0, max) : null)

/**
 * Ne garde que les champs attendus, à une taille raisonnable.
 * @param {AgentMessage} message
 * @returns {AgentInfo}
 */
function readHello(message) {
  const commands = Array.isArray(message.commands) ? message.commands.slice(0, 200) : []
  const apps = Array.isArray(message.apps) ? message.apps.slice(0, 100) : []
  return {
    hostname: text(message.hostname, 100),
    os: text(message.os, 100),
    agent_version: text(message.agent_version, 30),
    commands: commands.filter((item) => typeof item === 'string'),
    apps: apps
      .filter((app) => typeof app?.id === 'string' && typeof app?.name === 'string')
      .map((app) => ({ id: app.id.slice(0, 60), name: app.name.slice(0, 60) })),
    can_abort: message.can_abort === true,
    can_powershell: message.can_powershell === true,
  }
}

module.exports = { readHello }
