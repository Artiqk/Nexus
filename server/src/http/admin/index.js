/**
 * Tableau de bord (port 3001) : la page web et l'API qu'elle utilise.
 *
 * Il n'a pas de mot de passe : il n'écoute que sur 127.0.0.1, et sur le VPS on
 * l'atteint par un tunnel SSH. C'est SSH qui authentifie.
 */

const path = require('node:path')
const express = require('express')
const { errorHandler, notFound } = require('../middleware/errors')
const { localOnly } = require('../middleware/local-only')
const { agentRoutes } = require('./routes/agent')
const { adminCommandRoutes } = require('./routes/commands')
const { deviceRoutes } = require('./routes/devices')
const { pairingCodeRoutes } = require('./routes/pairing-codes')
const { streamRoutes } = require('./routes/stream')

const PUBLIC_FOLDER = path.join(__dirname, '..', '..', '..', 'public')

/**
 * @param {{
 *   devices: import('../../services/devices').Devices,
 *   pairing: import('../../services/pairing').Pairing,
 *   commands: import('../../services/commands').Commands,
 *   views: import('../../services/views').Views,
 *   rights: import('../../services/rights').Rights,
 *   changes: import('../../services/changes').Changes,
 *   agentExe: string,
 *   publicUrl: () => string,
 * }} deps
 */
function createAdmin({ devices, pairing, commands, views, rights, changes, agentExe, publicUrl }) {
  const app = express()
  app.disable('x-powered-by')
  app.use(localOnly)
  app.use(express.static(PUBLIC_FOLDER))
  app.use(express.json({ limit: '16kb' }))

  const stream = streamRoutes({ views, changes })
  app.use('/api/stream', stream.router)
  app.use('/api/pairing-codes', pairingCodeRoutes({ pairing }))
  app.use('/api/devices', deviceRoutes({ devices, views, rights }))
  app.use('/api/commands', adminCommandRoutes({ commands }))
  app.use('/api/agent', agentRoutes({ agentExe, publicUrl }))

  app.use(notFound)
  app.use(errorHandler)
  return { app, closeStreams: stream.close }
}

module.exports = { createAdmin }
