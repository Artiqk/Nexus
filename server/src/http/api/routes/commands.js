const express = require('express')
const { Router } = express
const { currentDevice } = require('../../middleware/authenticate')
const { clientAddress } = require('../../../shared/address')
const { NexusError } = require('../../../shared/errors')
const { readSigned } = require('../../../shared/signed')
const { createThrottle } = require('../../../shared/limiter')
const { COMMANDS_BURST, COMMANDS_PER_SECOND, MESSAGE_BYTES_MAX, SECOND } = require('../../../shared/limits')

/** Pendant un gros fichier, de quoi tenir ouverts le PC et le résultat. */
const KEEP_ALIVE = 10 * SECOND

/**
 * Le premier octet demandé par un téléchargement qui reprend (« Range: bytes=1048576- »), sinon 0.
 * Toute autre forme est ignorée : répondre le fichier entier est toujours permis.
 * @param {import('express').Request} req @param {string} etag @param {number} size
 */
function resumeAt(req, etag, size) {
  const from = Number(/^bytes=(\d+)-$/.exec(req.get('range') ?? '')?.[1] ?? 0)
  const same = (req.get('if-range') ?? etag) === etag
  return same && from < size ? from : 0
}

/** Au plus autant de derniers lancements par requête filtrée. */
const LAST_RUNS_MAX = 10

/**
 * Une application ne voit que ses propres commandes. Envoyer et lire un résultat demandent un PC
 * déverrouillé (HACK) ; la liste sans résultats, non.
 *
 * @param {{
 *   commands: import('../../../services/commands').Commands,
 *   rights: import('../../../services/rights').Rights,
 *   unlocks: import('../../../services/unlocks').Unlocks,
 *   transfers: import('../../../services/transfers').Transfers,
 * }} deps
 */
function commandRoutes({ commands, rights, unlocks, transfers }) {
  const router = Router()
  const take = createThrottle({ burst: COMMANDS_BURST, perSecond: COMMANDS_PER_SECOND })

  /** Avant la lecture du corps, qui peut peser 25 Mo. @type {import('express').RequestHandler} */
  const throttle = (req, res, next) => {
    if (!take(currentDevice(res).device_id)) throw new NexusError('TOO_MANY_COMMANDS', 'Too many commands at once. Try again in a few seconds.')
    next()
  }

  // Un droit retiré ferme aussi les commandes déjà envoyées : résultat, fichier, arrêt.
  router.param('id', (req, res, next, id) => {
    const deviceId = currentDevice(res).device_id
    const { agent_id, cmd_id } = commands.get(id, deviceId)
    rights.check(deviceId, agent_id, cmd_id)
    next()
  })

  // 202 : « accepté, pas encore terminé ». Location indique où lire le résultat.
  router.post('/', throttle, express.json({ limit: MESSAGE_BYTES_MAX }), (req, res) => {
    const request = readSigned(req.body)
    rights.check(currentDevice(res).device_id, request.agentId, request.cmdId)
    unlocks.check(currentDevice(res).device_id, request.agentId)
    const command = commands.create({ ...request, issuedBy: currentDevice(res).device_id, sender: clientAddress(req.ip) })
    res.status(202).location(`/api/v1/commands/${command.request_id}`).json(command)
  })

  // ?agent_id=…&cmd_id=… : les derniers lancements de cette commande sur ce PC, résultats
  // compris (LAST RUN). Sans cmd_id : les 50 dernières commandes, vers ce PC ou vers tous, sans les résultats.
  router.get('/', (req, res) => {
    const deviceId = currentDevice(res).device_id
    const { agent_id, cmd_id, limit } = req.query
    if (typeof agent_id === 'string' && typeof cmd_id === 'string') {
      rights.check(deviceId, agent_id, cmd_id)
      unlocks.check(deviceId, agent_id)
      const count = Math.min(LAST_RUNS_MAX, Math.max(1, Number.parseInt(String(limit ?? '1'), 10) || 1))
      res.json({ commands: commands.lastRuns(deviceId, agent_id, cmd_id, count) })
      return
    }
    res.json({ commands: commands.listBy(deviceId, (agentId) => rights.sees(deviceId, agentId), typeof agent_id === 'string' ? agent_id : undefined) })
  })

  router.get('/:id', (req, res) => {
    const command = commands.get(req.params.id, currentDevice(res).device_id)
    unlocks.check(currentDevice(res).device_id, command.agent_id)
    res.json(command)
  })

  // 202 : la demande est partie. La commande dit elle-même comment elle a fini.
  router.post('/:id/abort', (req, res) => {
    const deviceId = currentDevice(res).device_id
    unlocks.check(deviceId, commands.get(req.params.id, deviceId).agent_id)
    res.status(202).json(commands.abort(req.params.id, deviceId))
  })

  // Le fichier rendu par TRANSFER ou FILES, en octets : sa taille est connue d'avance,
  // l'application peut afficher la progression. Le type réel est dans le résultat.
  router.get('/:id/file', async (req, res) => {
    const { id } = req.params
    const deviceId = currentDevice(res).device_id
    const agentId = commands.get(id, deviceId).agent_id
    unlocks.check(deviceId, agentId)
    const { name, size, bytes } = commands.file(id, deviceId)
    const head = () => res.attachment(name).type('application/octet-stream').set('X-Content-Type-Options', 'nosniff')
    if (bytes) {
      head().send(bytes)
      return
    }

    // Resté sur le PC : il part sans être gardé ici. L'ETag permet de reprendre après une coupure ;
    // l'agent refuse si le fichier a changé entre-temps.
    const etag = `"${id}"`
    const offset = resumeAt(req, etag, size)
    const begin = () => {
      head().set({ ETag: etag, 'Accept-Ranges': 'bytes', 'Content-Length': String(size - offset) })
      if (offset) res.status(206).set('Content-Range', `bytes ${offset}-${size - 1}/${size}`)
    }
    const alive = setInterval(() => { commands.touch(id); unlocks.touch(deviceId, agentId) }, KEEP_ALIVE)
    try {
      await transfers.deliver({ requestId: id, deviceId, agentId, offset, size }, res, begin)
      commands.touch(id)
    } catch (error) {
      // Coupé en route : les en-têtes sont partis, le téléphone reprendra où il en est.
      if (res.headersSent || res.destroyed) res.destroy()
      else throw error
    } finally {
      clearInterval(alive)
    }
  })

  return router
}

module.exports = { commandRoutes }
