/**
 * La version de l'agent déposée sur le serveur, lue dans NexusAgent.exe.json (« NexusAgent.exe sign »).
 * Relue à chaque fois : déposer un nouvel agent ne demande pas de redémarrer le serveur.
 *
 * Elle sert seulement à prévenir l'application : la signature, c'est l'agent qui la contrôle.
 */

const fs = require('node:fs')

const VERSION = /^\d{1,5}\.\d{1,5}\.\d{1,5}$/

/** @param {string} a @param {string} b */
function isNewer(a, b) {
  const [left, right] = [a, b].map((version) => version.split('.').map(Number))
  const at = left.findIndex((part, i) => part !== right[i])
  return at >= 0 && left[at] > right[at]
}

/** @param {string} agentExe */
function createAgentVersion(agentExe) {
  return {
    /** La version à proposer à un agent, ou null s'il est à jour. @param {string | null} current @returns {string | null} */
    newerThan(current) {
      if (!current || !VERSION.test(current)) return null
      try {
        const { version } = JSON.parse(fs.readFileSync(`${agentExe}.json`, 'utf8'))
        return typeof version === 'string' && VERSION.test(version) && isNewer(version, current) ? version : null
      } catch {
        return null // rien de déposé, ou un fichier illisible
      }
    },
  }
}

/** @typedef {ReturnType<typeof createAgentVersion>} AgentVersion */

module.exports = { createAgentVersion }
