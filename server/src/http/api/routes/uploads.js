const { Router } = require('express')
const { currentDevice } = require('../../middleware/authenticate')
const { NexusError } = require('../../../shared/errors')

const isUpload = (/** @type {import('express').Request} */ req) => req.method === 'PUT' && req.path.startsWith('/api/v1/uploads/')

/**
 * Les octets d'un fichier qu'un téléphone attend (services/transfers.js), envoyés par le PC.
 * Seul l'agent à qui le serveur l'a demandé peut répondre.
 *
 * @param {{ transfers: import('../../../services/transfers').Transfers }} deps
 */
function uploadRoutes({ transfers }) {
  const router = Router()

  router.put('/:id', async (req, res) => {
    const { type, device_id: agentId } = currentDevice(res)
    if (type !== 'agent') throw new NexusError('FORBIDDEN', 'This route is for agents only.')
    const { socket } = req // un flux coupé par pipeline() perd le sien, et le laisse ouvert
    try {
      await transfers.feed(req.params.id, agentId, Number(req.get('content-length') ?? NaN), req)
    } catch (error) {
      if (!req.destroyed) throw error
      socket.destroy() // le téléphone n'en veut plus : que le PC arrête d'envoyer
      return
    }
    res.status(204).end()
  })

  return router
}

module.exports = { isUpload, uploadRoutes }
