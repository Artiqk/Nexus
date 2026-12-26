/**
 * Assemblage. C'est le seul fichier qui connaît tous les modules : il crée chacun
 * d'eux et lui donne ce dont il a besoin. Les tests et la démo passent aussi par ici,
 * avec leur propre configuration.
 */

/** @import { Config } from './types' */

const http = require('node:http')
const os = require('node:os')
const path = require('node:path')
const config = require('./config')
const { openDatabase } = require('./database')
const { createAdmin } = require('./http/admin')
const { createApi } = require('./http/api')
const { createAgentVersion } = require('./services/agent-version')
const { createAlerts } = require('./services/alerts')
const { createBackups } = require('./services/backups')
const { createRoutines } = require('./services/routines')
const { createChanges } = require('./services/changes')
const { createCommands } = require('./services/commands')
const { createDevices } = require('./services/devices')
const { createDiscovery } = require('./services/discovery')
const { createJournal } = require('./services/journal')
const { startMaintenance } = require('./services/maintenance')
const { createPairing } = require('./services/pairing')
const { createRights } = require('./services/rights')
const { createTransfers } = require('./services/transfers')
const { createUnlocks } = require('./services/unlocks')
const { createViews } = require('./services/views')
const { isLocalAddress, LOOPBACK } = require('./shared/address')
const { createHub } = require('./websocket/hub')

/**
 * @param {http.Server} server
 * @param {number} port 0 pour laisser le système choisir
 * @param {string} host
 * @returns {Promise<string>} l'adresse locale du serveur
 */
function listen(server, port, host) {
  return new Promise((resolve, reject) => {
    server.once('error', reject)
    server.listen(port, host, () => {
      const address = /** @type {import('node:net').AddressInfo} */ (server.address())
      resolve(`http://127.0.0.1:${address.port}`)
    })
  })
}

/** @param {http.Server} server @returns {Promise<void>} */
function close(server) {
  return new Promise((resolve) => {
    server.close(() => resolve())
    server.closeIdleConnections()
  })
}

/** @param {Partial<Config>} [overrides] remplace certains réglages */
function createNexus(overrides = {}) {
  const options = { ...config, ...overrides }
  let publicUrl = options.publicUrl ?? ''
  let apiPort = options.port

  /** PUBLIC_URL, sauf si elle ne marche que depuis cette machine. */
  const reachableUrl = () => (LOOPBACK.has(new URL(publicUrl).hostname) ? null : publicUrl)
  /** Les adresses qu'un téléphone peut montrer, à comparer avec la sienne à l'appairage. */
  const addresses = () => {
    const url = reachableUrl()
    if (url || LOOPBACK.has(options.host)) return [url ?? publicUrl]
    const found = Object.values(os.networkInterfaces()).flatMap((list) => list ?? [])
      .filter((item) => item.family === 'IPv4' && !item.internal && isLocalAddress(item.address))
    return found.length ? found.map((item) => `http://${item.address}:${apiPort}`) : [publicUrl]
  }

  // Données, puis services, puis points d'entrée : chaque étage ne dépend que des précédents.
  const database = openDatabase(options.dbPath)
  const changes = createChanges()
  const journal = createJournal({ events: database.events, changes })
  const devices = createDevices({ table: database.devices, journal, changes })
  const rights = createRights({ table: database.rights, devices, journal, changes })
  const pairing = createPairing({ devices, journal, changes, ttl: options.pairingTtl })
  const hub = createHub({ devices, journal, heartbeatInterval: options.heartbeatInterval, helloTimeout: options.helloTimeout })
  const commands = createCommands({ table: database.commands, devices, hub, journal, changes, volatileTtl: options.volatileTtl, volatileBytesMax: options.volatileBytesMax })
  const alerts = createAlerts({ table: database.alerts, devices, journal, changes, hub, offlineGrace: options.offlineGrace })
  const unlocks = createUnlocks({ table: database.locks, devices, journal, idle: options.unlockIdle })
  const transfers = createTransfers({ hub, arrivalMax: options.transferArrivalMax, stallMax: options.transferStallMax })
  const discovery = createDiscovery({ journal, answer: () => ({ url: reachableUrl(), port: apiPort }) })
  const routines = createRoutines({ table: database.routines, devices, journal })
  const views = createViews({ devices, pairing, commands, journal, hub, publicUrl: () => publicUrl, addresses, rights, agentVersion: createAgentVersion(options.agentExe) })

  const admin = createAdmin({ devices, pairing, commands, views, rights, changes, agentExe: options.agentExe, publicUrl: () => publicUrl })
  const apiServer = http.createServer(createApi({ devices, pairing, commands, views, alerts, routines, rights, unlocks, transfers, agentExe: options.agentExe }))
  apiServer.requestTimeout = 0 // un gros fichier peut mettre plus de 5 minutes ; voir http/api/index.js
  const adminServer = http.createServer(admin.app)
  hub.attach(apiServer)

  // Liens entre modules qui ne se connaissent pas.
  for (const event of /** @type {const} */ (['online', 'offline', 'latency'])) {
    hub.on(event, (id) => changes.publish('device', id))
  }
  changes.subscribe((type, data) => {
    if (type === 'rights') transfers.cut(({ deviceId, agentId }) => !rights.allows(deviceId, agentId, 'file_get'))
    if (type !== 'revoked') return
    hub.disconnect(/** @type {string} */ (data))
    transfers.cut(({ deviceId, agentId }) => deviceId === data || agentId === data)
  })

  // Pas de sauvegarde pour une base en mémoire (tests) ni si BACKUP_KEEP vaut 0
  const backups = options.dbPath === ':memory:' || options.backupKeep <= 0 ? null
    : createBackups({ backup: database.backup, folder: options.backupDir ?? path.join(path.dirname(options.dbPath), 'backups'), keep: options.backupKeep, journal })
  const stopMaintenance = startMaintenance({ devices, pairing, commands, unlocks, journal, alerts, backups, retention: options.retention })

  return {
    async start() {
      const apiUrl = await listen(apiServer, options.port, options.host)
      const adminUrl = await listen(adminServer, options.adminPort, '127.0.0.1')
      publicUrl ||= apiUrl
      apiPort = Number(new URL(apiUrl).port)
      // Fermé au réseau (derrière Caddy, par exemple) : personne à qui répondre.
      if (!LOOPBACK.has(options.host)) await discovery.start(options.discoveryPort, '0.0.0.0')
      journal.info('Server started')
      return { apiUrl, adminUrl, publicUrl }
    },

    async stop() {
      stopMaintenance()
      alerts.close()
      discovery.stop()
      transfers.close()
      hub.close()
      admin.closeStreams()
      await Promise.all([close(apiServer), close(adminServer)])
      database.close()
    },
  }
}

module.exports = { createNexus }
