/** API REST publique (port 3000), utilisée par l'application Android et par l'appairage. */

const express = require('express')
const { authenticate, requireApplication } = require('../middleware/authenticate')
const { errorHandler, notFound } = require('../middleware/errors')
const { agentUpdateRoutes } = require('./routes/agent-update')
const { agentRoutes } = require('./routes/agents')
const { alertRoutes } = require('./routes/alerts')
const { catalogueRoutes } = require('./routes/catalogue')
const { commandRoutes } = require('./routes/commands')
const { meRoutes } = require('./routes/me')
const { pairingRoutes } = require('./routes/pairing')
const { routineRoutes } = require('./routes/routines')
const { unlockRoutes } = require('./routes/unlock')

/**
 * @param {{
 *   devices: import('../../services/devices').Devices,
 *   pairing: import('../../services/pairing').Pairing,
 *   commands: import('../../services/commands').Commands,
 *   views: import('../../services/views').Views,
 *   alerts: import('../../services/alerts').Alerts,
 *   routines: import('../../services/routines').Routines,
 *   agentExe: string,
 *   unlocks: import('../../services/unlocks').Unlocks,
 * }} deps
 */
function createApi({ devices, pairing, commands, views, alerts, routines, unlocks, agentExe }) {
  const app = express()
  app.disable('x-powered-by')
  app.set('trust proxy', 'loopback') // vraie adresse IP du client derrière Caddy
  // Petit corps partout, sauf l'envoi d'une commande, qui lit le sien après l'authentification
  // (un fichier de drop_file y tient en base64).
  const small = express.json({ limit: '16kb' })
  app.use((req, res, next) => (req.method === 'POST' && req.path === '/api/v1/commands' ? next() : small(req, res, next)))

  app.get('/health', (req, res) => { res.json({ status: 'ok' }) })

  // L'ordre compte : chaque ligne « use » protège tout ce qui vient après elle.
  const v1 = express.Router()
  v1.use('/pairing', pairingRoutes({ pairing }))
  v1.use(authenticate(devices))
  v1.use('/me', meRoutes({ devices }))
  v1.use('/agent-update', agentUpdateRoutes({ agentExe }))
  v1.use(requireApplication)
  v1.use('/catalogue', catalogueRoutes())
  v1.use('/agents', agentRoutes({ devices, views }))
  v1.use('/commands', commandRoutes({ commands, unlocks }))
  v1.use('/alerts', alertRoutes({ alerts }))
  v1.use('/routines', routineRoutes({ routines, unlocks }))
  v1.use('/unlock', unlockRoutes({ unlocks }))

  app.use('/api/v1', v1)
  app.use(notFound)
  app.use(errorHandler)
  return app
}

module.exports = { createApi }
