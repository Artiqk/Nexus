const { Router } = require('express')

/**
 * @param {{
 *   devices: import('../../../services/devices').Devices,
 *   views: import('../../../services/views').Views,
 * }} deps
 */
function deviceRoutes({ devices, views }) {
  const router = Router()

  router.patch('/:id', (req, res) => {
    devices.rename(req.params.id, req.body?.name)
    res.json(views.device(req.params.id))
  })

  router.post('/:id/revoke', (req, res) => {
    devices.revoke(req.params.id)
    res.status(204).end()
  })

  return router
}

module.exports = { deviceRoutes }
