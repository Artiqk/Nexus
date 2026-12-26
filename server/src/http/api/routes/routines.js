const { Router } = require('express')
const { currentDevice } = require('../../middleware/authenticate')
const { NexusError } = require('../../../shared/errors')

/**
 * Routines d'un PC. Elles appartiennent au PC, pas au téléphone qui les a créées : une application
 * voit et modifie toutes celles dont elle a le droit de lancer chaque étape. Le PC doit être
 * déverrouillé (HACK).
 *
 *   GET    /api/v1/routines?agent_id=…   la liste
 *   POST   /api/v1/routines              { agent_id, name, steps, stop_on_failure, wait_between }
 *   PUT    /api/v1/routines/:id          { name, steps, stop_on_failure, wait_between }
 *   DELETE /api/v1/routines/:id
 *
 * @param {{
 *   routines: import('../../../services/routines').Routines,
 *   rights: import('../../../services/rights').Rights,
 *   unlocks: import('../../../services/unlocks').Unlocks,
 * }} deps
 */
function routineRoutes({ routines, rights, unlocks }) {
  const router = Router()

  /** @param {import('express').Response} res @param {unknown} agentId */
  const check = (res, agentId) => {
    rights.check(currentDevice(res).device_id, agentId)
    unlocks.check(currentDevice(res).device_id, agentId)
  }
  /** @param {import('express').Response} res @param {import('../../../types').Routine} routine */
  const allowed = (res, { agent_id, steps }) => steps.every((step) => rights.allows(currentDevice(res).device_id, agent_id, step.cmd_id))
  /** Les étapes envoyées ; leur forme est vérifiée par le service. @param {import('express').Response} res @param {unknown} agentId @param {unknown} steps */
  const checkSteps = (res, agentId, steps) => {
    if (Array.isArray(steps)) rights.check(currentDevice(res).device_id, agentId, ...steps.map((step) => step?.cmd_id))
  }

  router.param('id', (req, res, next, id) => {
    const routine = routines.get(id)
    if (!allowed(res, routine)) throw new NexusError('ROUTINE_NOT_FOUND', 'This routine does not exist.')
    check(res, routine.agent_id)
    next()
  })

  router.get('/', (req, res) => {
    check(res, req.query.agent_id)
    res.json({ routines: routines.listOf(req.query.agent_id).filter((routine) => allowed(res, routine)) })
  })

  router.post('/', (req, res) => {
    check(res, req.body?.agent_id)
    checkSteps(res, req.body?.agent_id, req.body?.steps)
    const routine = routines.create(req.body?.agent_id, req.body)
    res.status(201).location(`/api/v1/routines/${routine.id}`).json(routine)
  })

  router.get('/:id', (req, res) => {
    res.json(routines.get(req.params.id))
  })

  router.put('/:id', (req, res) => {
    checkSteps(res, routines.get(req.params.id).agent_id, req.body?.steps)
    res.json(routines.update(req.params.id, req.body))
  })

  router.delete('/:id', (req, res) => {
    routines.remove(req.params.id)
    res.status(204).end()
  })

  return router
}

module.exports = { routineRoutes }
