/**
 * Mise à jour des agents : le dernier exécutable et sa signature, déposés à la main.
 *
 *   GET /api/v1/agent-update        { version, size, sha256, signature }
 *   GET /api/v1/agent-update/file   l'exécutable, sans rien ajouté à la fin
 *
 * Le serveur ne vérifie rien et n'a aucune clé : c'est l'agent qui contrôle la signature.
 */

const { Router } = require('express')
const { NexusError } = require('../../../shared/errors')
const { currentDevice } = require('../../middleware/authenticate')

/** @param {{ agentExe: string }} deps */
function agentUpdateRoutes({ agentExe }) {
  const router = Router()

  router.use((req, res, next) => {
    if (currentDevice(res).type !== 'agent') throw new NexusError('FORBIDDEN', 'This route is for agents only.')
    next()
  })

  /** @param {string} file @returns {import('express').RequestHandler} */
  const send = (file) => (req, res, next) => {
    res.set('Cache-Control', 'no-store')
    res.sendFile(file, { dotfiles: 'allow', cacheControl: false }, (error) => {
      if (error && !res.headersSent) next(new NexusError('NOT_FOUND', 'No agent update on this server.'))
    })
  }
  router.get('/', send(`${agentExe}.json`))
  router.get('/file', send(agentExe))

  return router
}

module.exports = { agentUpdateRoutes }
