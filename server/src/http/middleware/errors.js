/** Transforme les erreurs en réponses HTTP. */

const { NexusError } = require('../../shared/errors')

/**
 * Statut HTTP de chaque code d'erreur. Un nouveau code s'ajoute ici et dans
 * docs/PROTOCOLE.md : un test vérifie que les deux listes concordent.
 * @type {Record<string, number>}
 */
const HTTP_STATUS = {
  INVALID_JSON: 400,
  INVALID_PARAMETER: 400,
  INVALID_NAME: 400,
  INVALID_TYPE: 400,
  UNKNOWN_COMMAND: 400,
  UNAUTHORIZED: 401,
  INVALID_CODE: 401,
  FORBIDDEN: 403,
  UNLOCK_REFUSED: 403,
  PAIR_AGAIN: 403,
  NOT_FOUND: 404,
  DEVICE_NOT_FOUND: 404,
  AGENT_NOT_FOUND: 404,
  COMMAND_NOT_FOUND: 404,
  ROUTINE_NOT_FOUND: 404,
  FILE_NOT_AVAILABLE: 404,
  AGENT_OFFLINE: 409,
  AGENT_OUTDATED: 409,
  COMMAND_NOT_ALLOWED: 409,
  TOO_MANY_ROUTINES: 409,
  BODY_TOO_LARGE: 413,
  LOCKED: 423,
  TOO_MANY_ATTEMPTS: 429,
  TOO_MANY_COMMANDS: 429,
  INTERNAL_ERROR: 500,
  NOT_IMPLEMENTED: 501,
}

/** Erreurs levées par express.json(), traduites dans notre format. @param {any} error */
function translate(error) {
  if (error instanceof NexusError) return error
  if (error?.type === 'entity.parse.failed') return new NexusError('INVALID_JSON', 'The request body is not valid JSON.')
  if (error?.type === 'entity.too.large') return new NexusError('BODY_TOO_LARGE', 'The request body is too large.')
  // Erreur imprévue : le détail va dans la console, jamais au client.
  console.error(error)
  return new NexusError('INTERNAL_ERROR', 'Internal server error.')
}

/** @type {import('express').ErrorRequestHandler} */
function errorHandler(error, req, res, next) {
  if (res.headersSent) return next(error)
  const { code, message } = translate(error)
  res.status(HTTP_STATUS[code] ?? 500).json({ error: { code, message } })
}

/** @type {import('express').RequestHandler} */
function notFound() {
  throw new NexusError('NOT_FOUND', 'This route does not exist.')
}

module.exports = { errorHandler, notFound, HTTP_STATUS }
