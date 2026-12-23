/**
 * Une commande signée par un téléphone (docs/PROTOCOLE.md, « Commandes signées »).
 *
 * Le serveur lit « payload » pour vérifier et enregistrer la commande, puis le transmet tel quel
 * avec sa signature : c'est l'agent qui la vérifie, avec les téléphones approuvés sur le PC. Le
 * serveur ne peut donc ni inventer une commande, ni en changer une.
 */

/** @import { SignedCommand } from '../types' */

const { NexusError } = require('./errors')

/** Une clé EC P-256 en SPKI base64 fait 124 caractères, une signature DER 96 au plus. */
const PROOF_CHARS_MAX = 200

/** @param {unknown} value */
const isProof = (value) => typeof value === 'string' && value.length > 0 && value.length <= PROOF_CHARS_MAX

/**
 * @param {any} body le corps envoyé par l'application
 * @returns {{ cmdId: unknown, agentId: unknown, parameters: unknown, signed: SignedCommand }}
 */
function readSigned(body) {
  const { payload, signature, key } = body ?? {}
  if (typeof payload !== 'string' || !isProof(signature) || !isProof(key)) {
    throw new NexusError('INVALID_PARAMETER', 'This app does not sign its commands. Update the app.')
  }
  let content
  try {
    content = JSON.parse(payload)
  } catch { /* même refus qu'un contenu qui n'est pas un objet */ }
  if (content === null || typeof content !== 'object') throw new NexusError('INVALID_PARAMETER', '“payload” is not valid JSON.')
  return { cmdId: content.cmd_id, agentId: content.agent_id, parameters: content.parameters, signed: { payload, signature, key } }
}

module.exports = { readSigned }
