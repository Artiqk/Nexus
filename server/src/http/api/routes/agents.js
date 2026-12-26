const { Router } = require('express')
const { currentDevice } = require('../../middleware/authenticate')

/**
 * @param {{
 *   devices: import('../../../services/devices').Devices,
 *   views: import('../../../services/views').Views,
 *   rights: import('../../../services/rights').Rights,
 *   unlocks: import('../../../services/unlocks').Unlocks,
 * }} deps
 */
function agentRoutes({ devices, views, rights, unlocks }) {
  const router = Router()
  /** Le PC, et son verrou pour ce téléphone. @param {import('express').Response} res @param {import('../../../types').Device} device */
  const view = (res, device) => {
    const phone = currentDevice(res).device_id
    return { ...rights.restrict(phone, views.agent(device)), lock: unlocks.lockOn(phone, device.device_id) }
  }

  router.get('/', (req, res) => {
    res.json({ agents: devices.list().filter((device) => device.type === 'agent' && rights.sees(currentDevice(res).device_id, device.device_id)).map((device) => view(res, device)) })
  })

  router.get('/:id', (req, res) => {
    rights.check(currentDevice(res).device_id, req.params.id)
    res.json(view(res, /** @type {import('../../../types').Device} */ (devices.get(req.params.id))))
  })

  return router
}

module.exports = { agentRoutes }
