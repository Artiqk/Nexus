/** La clé de déverrouillage d'un téléphone simulé : celle que l'empreinte débloque sur un vrai. */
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

module.exports = { createKey, sign, unlock }
