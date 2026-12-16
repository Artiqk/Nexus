const { Router } = require('express')
const { currentDevice } = require('../../middleware/authenticate')

/** Permet à un appareil de vérifier que son jeton est encore valable. */
function meRoutes() {
  const router = Router()

  router.get('/', (req, res) => {
    const { device_id, type, name, created_at } = currentDevice(res)
    res.json({ device_id, type, name, created_at })
  })

  return router
}

module.exports = { meRoutes }
