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
const { isUpload, uploadRoutes } = require('./routes/uploads')
const { version } = require('../../../package.json')

/** Le temps laissé à une requête pour arriver en entier. */
const REQUEST_MAX = 5 * 60_000

/**
 * @param {{
 *   devices: import('../../services/devices').Devices,
 *   pairing: import('../../services/pairing').Pairing,
 *   commands: import('../../services/commands').Commands,
 *   views: import('../../services/views').Views,
 *   alerts: import('../../services/alerts').Alerts,
 *   routines: import('../../services/routines').Routines,
 *   rights: import('../../services/rights').Rights,
 *   unlocks: import('../../services/unlocks').Unlocks,
 *   transfers: import('../../services/transfers').Transfers,
 *   agentExe: string,
 * }} deps
 */
function createApi({ devices, pairing, commands, views, alerts, routines, rights, unlocks, transfers, agentExe }) {
  const app = express()
  app.disable('x-powered-by')
  app.set('trust proxy', 'loopback') // vraie adresse IP du client derrière Caddy
  // Le délai de Node (requestTimeout) couperait un gros fichier envoyé par un PC : il est retiré
  // dans nexus.js, et remplacé ici pour toutes les autres requêtes.
  app.use((req, res, next) => {
    if (isUpload(req)) res.set('Connection', 'close') // refusé en route, son corps n'est pas attendu
    else setTimeout(() => { if (!req.complete) req.destroy() }, REQUEST_MAX).unref()
    next()
  })
  // Petit corps partout, sauf l'envoi d'une commande, qui lit le sien après l'authentification
  // (un fichier de drop_file y tient en base64).
  const small = express.json({ limit: '16kb' })
  app.use((req, res, next) => (req.method === 'POST' && req.path === '/api/v1/commands' ? next() : small(req, res, next)))

  app.get('/health', (req, res) => { res.json({ status: 'ok', version }) })

  // L'ordre compte : chaque ligne « use » protège tout ce qui vient après elle.
  const v1 = express.Router()
  v1.use('/pairing', pairingRoutes({ pairing }))
  v1.use(authenticate(devices))
  v1.use('/me', meRoutes({ devices }))
  v1.use('/uploads', uploadRoutes({ transfers })) // réservée aux agents
  v1.use('/agent-update', agentUpdateRoutes({ agentExe })) // réservée aux agents
  v1.use(requireApplication)
  v1.use('/catalogue', catalogueRoutes())
  v1.use('/agents', agentRoutes({ devices, views, rights, unlocks }))
  v1.use('/commands', commandRoutes({ commands, rights, unlocks, transfers }))
  v1.use('/alerts', alertRoutes({ alerts, rights }))
  v1.use('/routines', routineRoutes({ routines, rights, unlocks }))
  v1.use('/unlock', unlockRoutes({ unlocks, rights }))

  app.use('/api/v1', v1)
  app.use(notFound)
  app.use(errorHandler)
  return app
}

module.exports = { createApi }
