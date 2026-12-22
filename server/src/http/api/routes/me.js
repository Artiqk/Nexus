const { Router } = require('express')
const { currentDevice } = require('../../middleware/authenticate')

/** Permet à un appareil de vérifier que son jeton est encore valable, et de le révoquer lui-même. @param {{ devices: import('../../../services/devices').Devices }} deps */
function meRoutes({ devices }) {
  const router = Router()

  router.get('/', (req, res) => {
    const { device_id, type, name, created_at } = currentDevice(res)
    res.json({ device_id, type, name, created_at })
  })

  // « Forget this pairing » sur le téléphone : le jeton cesse de fonctionner tout de suite.
  router.delete('/', (req, res) => {
    devices.revoke(currentDevice(res).device_id)
    res.status(204).end()
  })

  return router
}

module.exports = { meRoutes }
