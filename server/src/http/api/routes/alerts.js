const { Router } = require('express')
const { NexusError } = require('../../../shared/errors')

const MAX_WAIT_SECONDS = 25

/**
 * GET /api/v1/alerts?after=N&wait=S
 *
 * Sans « after » : répond tout de suite avec le curseur actuel, pour commencer à
 * écouter à partir de maintenant. Avec : les alertes suivantes, en attendant au plus
 * S secondes (25 max) qu'il en arrive.
 *
 * @param {{ alerts: import('../../../services/alerts').Alerts }} deps
 */
function alertRoutes({ alerts }) {
  const router = Router()

  router.get('/', async (req, res) => {
    if (req.query.after === undefined) {
      res.json({ cursor: alerts.cursor(), alerts: [] })
      return
    }
    const after = Number(req.query.after)
    const wait = req.query.wait === undefined ? 0 : Number(req.query.wait)
    if (!Number.isSafeInteger(after) || after < 0) throw new NexusError('INVALID_PARAMETER', '« after » must be a positive integer.')
    if (!Number.isFinite(wait) || wait < 0) throw new NexusError('INVALID_PARAMETER', '« wait » must be a number of seconds.')

    const pending = alerts.wait(after, Math.min(wait, MAX_WAIT_SECONDS) * 1000)
    // Le téléphone peut couper la requête (écran éteint, changement de réseau)
    res.on('close', pending.cancel)
    const list = await pending.result
    if (res.writableEnded || res.destroyed) return
    const cursor = list.length ? list[list.length - 1].id : after
    res.json({ cursor, alerts: list.map(alerts.view) })
  })

  return router
}

module.exports = { alertRoutes }
