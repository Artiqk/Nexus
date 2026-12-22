const { Router } = require('express')
const { currentDevice } = require('../../middleware/authenticate')

/**
 * Routines d'un PC. Toute application appairée les voit et les modifie : elles
 * appartiennent au PC, pas au téléphone qui les a créées. Le PC doit être déverrouillé (HACK).
 *
 *   GET    /api/v1/routines?agent_id=…   la liste
 *   POST   /api/v1/routines              { agent_id, name, steps, stop_on_failure, wait_between }
 *   PUT    /api/v1/routines/:id          { name, steps, stop_on_failure, wait_between }
 *   DELETE /api/v1/routines/:id
 *
 * @param {{
 *   routines: import('../../../services/routines').Routines,
 *   unlocks: import('../../../services/unlocks').Unlocks,
 * }} deps
 */
function routineRoutes({ routines, unlocks }) {
  const router = Router()

  /** @param {import('express').Response} res @param {unknown} agentId */
  const check = (res, agentId) => unlocks.check(currentDevice(res).device_id, agentId)

  router.param('id', (req, res, next, id) => {
    check(res, routines.get(id).agent_id)
    next()
  })

  router.get('/', (req, res) => {
    check(res, req.query.agent_id)
    res.json({ routines: routines.listOf(req.query.agent_id) })
  })

  router.post('/', (req, res) => {
    check(res, req.body?.agent_id)
    const routine = routines.create(req.body?.agent_id, req.body)
    res.status(201).location(`/api/v1/routines/${routine.id}`).json(routine)
  })

  router.get('/:id', (req, res) => {
    res.json(routines.get(req.params.id))
  })

  router.put('/:id', (req, res) => {
    res.json(routines.update(req.params.id, req.body))
  })

  router.delete('/:id', (req, res) => {
    routines.remove(req.params.id)
    res.status(204).end()
  })

  return router
}

module.exports = { routineRoutes }
