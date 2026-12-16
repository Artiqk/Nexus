const { Router } = require('express')

/** @param {{ pairing: import('../../../services/pairing').Pairing }} deps */
function pairingCodeRoutes({ pairing }) {
  const router = Router()

  router.post('/', (req, res) => {
    res.status(201).json(pairing.create(req.body?.type, req.body?.name))
  })

  router.delete('/:code', (req, res) => {
    pairing.cancel(req.params.code)
    res.status(204).end()
  })

  return router
}

module.exports = { pairingCodeRoutes }
