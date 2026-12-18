const { Router } = require('express')
const { NexusError } = require('../../../shared/errors')

/**
 * @param {{
 *   devices: import('../../../services/devices').Devices,
 *   views: import('../../../services/views').Views,
 * }} deps
 */
function agentRoutes({ devices, views }) {
  const router = Router()

  router.get('/', (req, res) => {
    res.json({ agents: devices.list().filter((device) => device.type === 'agent').map(views.agent) })
  })

  router.get('/:id', (req, res) => {
    const device = devices.get(req.params.id)
    if (device?.type !== 'agent') throw new NexusError('AGENT_NOT_FOUND', 'This agent does not exist.')
    res.json(views.agent(device))
  })

  return router
}

module.exports = { agentRoutes }
