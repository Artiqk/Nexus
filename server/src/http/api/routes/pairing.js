const { Router } = require('express')

/** Seule route accessible sans jeton. @param {{ pairing: import('../../../services/pairing').Pairing }} deps */
function pairingRoutes({ pairing }) {
  const router = Router()

  router.post('/', (req, res) => {
    const { device, token } = pairing.claim(req.body?.code, req.ip ?? 'inconnue', req.body?.unlock_key)
    res.status(201).json({ device_id: device.device_id, type: device.type, name: device.name, token })
  })

  return router
}

module.exports = { pairingRoutes }
