const express = require('express')
const { Router } = express
const { currentDevice } = require('../../middleware/authenticate')
const { clientAddress } = require('../../../shared/address')
const { NexusError } = require('../../../shared/errors')
const { createThrottle } = require('../../../shared/limiter')
const { COMMANDS_BURST, COMMANDS_PER_SECOND, MESSAGE_BYTES_MAX } = require('../../../shared/limits')

/** Au plus autant de derniers lancements par requête filtrée. */
const LAST_RUNS_MAX = 10

/** Une application ne voit que ses propres commandes. @param {{ commands: import('../../../services/commands').Commands }} deps */
function commandRoutes({ commands }) {
  const router = Router()
  const take = createThrottle({ burst: COMMANDS_BURST, perSecond: COMMANDS_PER_SECOND })

  /** Avant la lecture du corps, qui peut peser 25 Mo. @type {import('express').RequestHandler} */
  const throttle = (req, res, next) => {
    if (!take(currentDevice(res).device_id)) throw new NexusError('TOO_MANY_COMMANDS', 'Too many commands at once. Try again in a few seconds.')
    next()
  }

  // 202 : « accepté, pas encore terminé ». Location indique où lire le résultat.
  router.post('/', throttle, express.json({ limit: MESSAGE_BYTES_MAX }), (req, res) => {
    const { cmd_id, agent_id, parameters } = req.body ?? {}
    const command = commands.create({ cmdId: cmd_id, agentId: agent_id, parameters, issuedBy: currentDevice(res).device_id, sender: clientAddress(req.ip) })
    res.status(202).location(`/api/v1/commands/${command.request_id}`).json(command)
  })

  // ?agent_id=…&cmd_id=… : les derniers lancements de cette commande sur ce PC, résultats
  // compris (LAST RUN). Sans filtre : les 50 dernières commandes, sans les résultats.
  router.get('/', (req, res) => {
    const deviceId = currentDevice(res).device_id
    const { agent_id, cmd_id, limit } = req.query
    if (typeof agent_id === 'string' && typeof cmd_id === 'string') {
      const count = Math.min(LAST_RUNS_MAX, Math.max(1, Number.parseInt(String(limit ?? '1'), 10) || 1))
      res.json({ commands: commands.lastRuns(deviceId, agent_id, cmd_id, count) })
      return
    }
    res.json({ commands: commands.listBy(deviceId) })
  })

  router.get('/:id', (req, res) => {
    res.json(commands.get(req.params.id, currentDevice(res).device_id))
  })

  // Le fichier rendu par TRANSFER ou FILES, en octets : sa taille est connue d'avance,
  // l'application peut afficher la progression. Le type réel est dans le résultat.
  router.get('/:id/file', (req, res) => {
    const file = commands.file(req.params.id, currentDevice(res).device_id)
    res.attachment(file.name).type('application/octet-stream').set('X-Content-Type-Options', 'nosniff').send(file.bytes)
  })

  return router
}

module.exports = { commandRoutes }
