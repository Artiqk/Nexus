/**
 * Protection du tableau de bord. Il n'écoute que sur 127.0.0.1, mais « local » ne veut
 * pas dire « à l'abri » : un site ouvert dans ton navigateur peut lui envoyer des requêtes.
 */

const { NexusError } = require('../../shared/errors')

const LOCAL_HOSTS = new Set(['localhost', '127.0.0.1', '[::1]'])
const SAFE_METHODS = new Set(['GET', 'HEAD'])

/** @type {import('express').RequestHandler} */
const localOnly = (req, res, next) => {
  // Le nom demandé doit être local, ce qui bloque le « DNS rebinding ».
  if (!LOCAL_HOSTS.has((req.headers.host ?? '').replace(/:\d+$/, ''))) {
    throw new NexusError('FORBIDDEN', 'The dashboard is only reachable locally.')
  }
  // Toute modification exige un en-tête qu'un autre site ne peut pas ajouter sans une
  // autorisation CORS, que ce serveur ne donne jamais.
  if (!SAFE_METHODS.has(req.method) && req.headers['x-nexus-admin'] !== '1') {
    throw new NexusError('FORBIDDEN', 'Missing X-Nexus-Admin header.')
  }
  res.set({
    'Content-Security-Policy': "default-src 'self'; img-src 'self' data:; frame-ancestors 'none'; base-uri 'none'; form-action 'none'",
    'X-Content-Type-Options': 'nosniff',
    'Referrer-Policy': 'no-referrer',
  })
  next()
}

module.exports = { localOnly }
