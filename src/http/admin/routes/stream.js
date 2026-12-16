const { Router } = require('express')

const KEEP_ALIVE = 20_000

/**
 * Flux temps réel (Server-Sent Events) : une réponse HTTP qui ne se termine pas.
 *
 * Premier message : l'état complet. Ensuite, uniquement ce qui change. Si la connexion
 * coupe, le navigateur se reconnecte tout seul et reçoit un état neuf.
 *
 * @param {{
 *   views: import('../../../services/views').Views,
 *   changes: import('../../../services/changes').Changes,
 * }} deps
 */
function streamRoutes({ views, changes }) {
  const router = Router()
  /** @type {Set<import('express').Response>} */
  const streams = new Set()

  router.get('/', (req, res) => {
    res.set({ 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-store' })
    /** @param {string} type @param {unknown} data */
    const send = (type, data) => res.write(`event: ${type}\ndata: ${JSON.stringify(data)}\n\n`)

    send('state', views.dashboard())
    const unsubscribe = changes.subscribe((type, data) => {
      if (type !== 'device') return send(type, data)
      // Les services publient l'identifiant de l'appareil ; on envoie sa vue à jour.
      const device = views.device(/** @type {string} */ (data))
      if (device) send(type, device)
    })
    const keepAlive = setInterval(() => res.write(':\n\n'), KEEP_ALIVE)

    streams.add(res)
    res.on('close', () => {
      clearInterval(keepAlive)
      unsubscribe()
      streams.delete(res)
    })
  })

  return { router, close: () => streams.forEach((stream) => stream.end()) }
}

module.exports = { streamRoutes }
