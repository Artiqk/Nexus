const { Router } = require('express')
const { currentDevice } = require('../../middleware/authenticate')
const { NexusError } = require('../../../shared/errors')

/**
 * @param {{
 *   devices: import('../../../services/devices').Devices,
 *   views: import('../../../services/views').Views,
 *   unlocks: import('../../../services/unlocks').Unlocks,
 * }} deps
 */
function agentRoutes({ devices, views, unlocks }) {
  const router = Router()
  /** Le PC, et son verrou pour ce téléphone. @param {import('express').Response} res @param {import('../../../types').Device} device */
  const view = (res, device) => ({ ...views.agent(device), lock: unlocks.lockOn(currentDevice(res).device_id, device.device_id) })

  router.get('/', (req, res) => {
    res.json({ agents: devices.list().filter((device) => device.type === 'agent').map((device) => view(res, device)) })
  })

  router.get('/:id', (req, res) => {
    const device = devices.get(req.params.id)
    if (device?.type !== 'agent') throw new NexusError('AGENT_NOT_FOUND', 'This agent does not exist.')
    res.json(view(res, device))
  })

  return router
}

module.exports = { agentRoutes }
