/**
 * La clé d'un téléphone simulé. Un vrai en a deux : celle du déverrouillage, que l'empreinte
 * débloque, et celle des commandes. Ici la même sert aux deux.
 */
const crypto = require('node:crypto')

/** @returns {{ publicKey: string, privateKey: string }} publique en SPKI base64, privée en PEM */
function createKey() {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('ec', { namedCurve: 'prime256v1' })
  return {
    publicKey: publicKey.export({ format: 'der', type: 'spki' }).toString('base64'),
    privateKey: privateKey.export({ format: 'pem', type: 'pkcs8' }).toString(),
  }
}

const sign = (privateKey, deviceId, agentId, challenge, action = 'nexus-unlock') =>
  crypto.sign('sha256', Buffer.from(`${action}:1:${deviceId}:${agentId}:${challenge}`), privateKey).toString('base64')

/** Déverrouille un PC : post(route, corps) envoie une requête du téléphone et rend la réponse. */
async function unlock(post, { device_id, private_key }, agentId) {
  const { challenge } = await post('/unlock/challenge', { agent_id: agentId })
  return post('/unlock', { agent_id: agentId, signature: sign(private_key, device_id, agentId, challenge) })
}

const SIGNED_PREFIX = 'nexus-command:1:'

/** Le corps de POST /commands : la commande, signée pour ce PC, à cette heure, une seule fois. */
function signCommand(privateKey, { agent_id, cmd_id, parameters = {} }) {
  const payload = JSON.stringify({ agent_id, cmd_id, parameters, at: Date.now(), nonce: crypto.randomUUID() })
  return {
    payload,
    signature: crypto.sign('sha256', Buffer.from(SIGNED_PREFIX + payload), privateKey).toString('base64'),
    key: crypto.createPublicKey(privateKey).export({ format: 'der', type: 'spki' }).toString('base64'),
  }
}

/** Ce que l'agent vérifie : la signature a bien été faite par cette clé. */
const isSigned = ({ payload, signature, key }) =>
  crypto.verify('sha256', Buffer.from(SIGNED_PREFIX + payload), { key: Buffer.from(key, 'base64'), format: 'der', type: 'spki' }, Buffer.from(signature, 'base64'))

module.exports = { createKey, sign, unlock, signCommand, isSigned }
