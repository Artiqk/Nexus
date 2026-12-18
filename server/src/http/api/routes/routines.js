const { Router } = require('express')

/**
 * Routines d'un PC. Toute application appairée les voit et les modifie : elles
 * appartiennent au PC, pas au téléphone qui les a créées.
 *
 *   GET    /api/v1/routines?agent_id=…   la liste
 *   POST   /api/v1/routines              { agent_id, name, steps, stop_on_failure, wait_between }
 *   PUT    /api/v1/routines/:id          { name, steps, stop_on_failure, wait_between }
 *   DELETE /api/v1/routines/:id
 *
 * @param {{ routines: import('../../../services/routines').Routines }} deps
 */
function routineRoutes({ routines }) {
  const router = Router()

  router.get('/', (req, res) => {
    res.json({ routines: routines.listOf(req.query.agent_id) })
  })

  router.post('/', (req, res) => {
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
