const { Router } = require('express')
const { currentDevice } = require('../../middleware/authenticate')

/**
 * HACK : le téléphone prouve que son propriétaire vient de poser le doigt ou de taper son code.
 *
 *   POST /api/v1/unlock/challenge  { agent_id }
 *   POST /api/v1/unlock            { agent_id, signature }
 *
 * @param {{ unlocks: import('../../../services/unlocks').Unlocks }} deps
 */
function unlockRoutes({ unlocks }) {
  const router = Router()

  router.post('/challenge', (req, res) => {
    res.json(unlocks.challenge(currentDevice(res), req.body?.agent_id))
  })

  router.post('/', (req, res) => {
    res.json(unlocks.unlock(currentDevice(res), req.body?.agent_id, req.body?.signature))
  })

  return router
}

module.exports = { unlockRoutes }
