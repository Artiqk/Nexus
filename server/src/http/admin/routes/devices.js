const { Router } = require('express')

/**
 * @param {{
 *   devices: import('../../../services/devices').Devices,
 *   views: import('../../../services/views').Views,
 *   rights: import('../../../services/rights').Rights,
 * }} deps
 */
function deviceRoutes({ devices, views, rights }) {
  const router = Router()

  router.patch('/:id', (req, res) => {
    devices.rename(req.params.id, req.body?.name)
    res.json(views.device(req.params.id))
  })

  router.post('/:id/revoke', (req, res) => {
    devices.revoke(req.params.id)
    res.status(204).end()
  })

  // Les droits d'un téléphone : tous les PC, ou PC par PC.
  router.put('/:id/all-pcs', (req, res) => {
    rights.setAllPcs(req.params.id, req.body?.on)
    res.json(views.device(req.params.id))
  })

  router.put('/:id/rights/:agent', (req, res) => {
    rights.set(req.params.id, req.params.agent, req.body?.commands)
    res.json(views.device(req.params.id))
  })

  return router
}

module.exports = { deviceRoutes }
