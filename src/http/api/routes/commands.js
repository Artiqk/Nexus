const express = require('express')
const { Router } = express
const { currentDevice } = require('../../middleware/authenticate')
const { clientAddress } = require('../../../shared/address')
const { MESSAGE_BYTES_MAX } = require('../../../shared/limits')

/** Une application ne voit que ses propres commandes. @param {{ commands: import('../../../services/commands').Commands }} deps */
function commandRoutes({ commands }) {
  const router = Router()

  // 202 : « accepté, pas encore terminé ». Location indique où lire le résultat.
  router.post('/', express.json({ limit: MESSAGE_BYTES_MAX }), (req, res) => {
    const { cmd_id, agent_id, parameters } = req.body ?? {}
    const command = commands.create({ cmdId: cmd_id, agentId: agent_id, parameters, issuedBy: currentDevice(res).device_id, sender: clientAddress(req.ip) })
    res.status(202).location(`/api/v1/commands/${command.request_id}`).json(command)
  })

  router.get('/', (req, res) => {
    res.json({ commands: commands.listBy(currentDevice(res).device_id) })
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
