/**
 * Détection sur le réseau local : le téléphone à appairer demande « NEXUS? » à tout le réseau
 * (UDP), le serveur répond son nom et son adresse. Rien de secret ne passe ici.
 */

const dgram = require('node:dgram')
const os = require('node:os')
const { isLocalAddress } = require('../shared/address')

const QUESTION = 'NEXUS?1'

/**
 * @param {{
 *   journal: import('./journal').Journal,
 *   answer: () => { url: string | null, port: number },
 * }} deps url : null si seule l'adresse d'où vient la réponse est connue
 */
function createDiscovery({ journal, answer }) {
  /** @type {import('node:dgram').Socket | null} */
  let socket = null

  return {
    /** @param {number} port @param {string} host @returns {Promise<number | null>} le port, ou null si la détection est impossible */
    start: (port, host) => new Promise((resolve) => {
      const opened = dgram.createSocket('udp4')
      // Une panne de détection n'arrête pas le serveur : l'adresse peut toujours se taper.
      opened.on('error', (error) => {
        journal.warning(`Local detection is off: ${error.message}`)
        opened.close()
        socket = null
        resolve(null)
      })
      opened.on('message', (message, from) => {
        if (message.toString() !== QUESTION || !isLocalAddress(from.address)) return
        opened.send(JSON.stringify({ nexus: 1, name: os.hostname(), ...answer() }), from.port, from.address, () => {})
      })
      opened.bind(port, host, () => {
        socket = opened
        resolve(opened.address().port)
      })
    }),
    stop: () => { socket?.close(); socket = null },
  }
}

module.exports = { createDiscovery }
