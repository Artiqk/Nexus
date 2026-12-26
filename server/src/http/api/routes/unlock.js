const { Router } = require('express')
const { currentDevice } = require('../../middleware/authenticate')

/**
 * HACK : le téléphone prouve que son propriétaire vient de poser le doigt ou de taper son code.
 *
 *   POST /api/v1/unlock/challenge  { agent_id }
 *   POST /api/v1/unlock            { agent_id, signature }
 *   PUT  /api/v1/unlock/lock       { agent_id, on, signature }   signature seulement pour couper
 *
 * @param {{ unlocks: import('../../../services/unlocks').Unlocks, rights: import('../../../services/rights').Rights }} deps
 */
function unlockRoutes({ unlocks, rights }) {
  const router = Router()

  router.use((req, res, next) => {
    rights.check(currentDevice(res).device_id, req.body?.agent_id)
    next()
  })

  router.post('/challenge', (req, res) => {
    res.json(unlocks.challenge(currentDevice(res), req.body?.agent_id))
  })

  router.post('/', (req, res) => {
    res.json(unlocks.unlock(currentDevice(res), req.body?.agent_id, req.body?.signature))
  })

  router.put('/lock', (req, res) => {
    res.json(unlocks.setLock(currentDevice(res), req.body?.agent_id, req.body?.on, req.body?.signature))
  })

  return router
}

module.exports = { unlockRoutes }
