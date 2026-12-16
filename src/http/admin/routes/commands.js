const { Router } = require('express')
const { ADMIN } = require('../../../shared/constants')
const { clientAddress } = require('../../../shared/address')

/** L'administrateur voit toutes les commandes. @param {{ commands: import('../../../services/commands').Commands }} deps */
function adminCommandRoutes({ commands }) {
  const router = Router()

  router.post('/', (req, res) => {
    const { cmd_id, agent_id, parameters } = req.body ?? {}
    res.status(202).json(commands.create({ cmdId: cmd_id, agentId: agent_id, parameters, issuedBy: ADMIN, sender: clientAddress(req.ip) }))
  })

  router.get('/:id', (req, res) => {
    res.json(commands.get(req.params.id))
  })

  return router
}

module.exports = { adminCommandRoutes }
