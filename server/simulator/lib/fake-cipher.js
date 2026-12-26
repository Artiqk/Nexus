/**
 * SEC_CHAT côté PC, avec le vrai chiffrement (« Discussion chiffrée » dans docs/PROTOCOLE.md). La
 * personne imaginaire répond en répétant ce qu'on lui écrit ; « bye » lui fait couper la ligne.
 */
const crypto = require('node:crypto')

const TAG_BYTES = 16
const spki = (key) => key.export({ format: 'der', type: 'spki' }).toString('base64')
const createKeys = () => crypto.generateKeyPairSync('ec', { namedCurve: 'prime256v1' })
const fail = (code, message) => { throw Object.assign(new Error(message), { code }) }

/** Le texte que signe la clé d'identité du PC. */
const transcript = ({ agentId, phone, offer, key, ephemeral, chat }) => `nexus-cipher:1:${agentId}:${phone}:${offer}:${key}:${ephemeral}:${chat}`

/** Les deux clés d'une discussion : « phone » pour ce qu'écrit le téléphone, « pc » pour le PC. */
function lineKeys(privateKey, theirKey, text) {
  const secret = crypto.diffieHellman({ privateKey, publicKey: crypto.createPublicKey({ key: Buffer.from(theirKey, 'base64'), format: 'der', type: 'spki' }) })
  const salt = crypto.createHash('sha256').update(text).digest()
  const derive = (info) => Buffer.from(crypto.hkdfSync('sha256', secret, salt, info, 32))
  return { phone: derive('phone'), pc: derive('pc') }
}

function nonce(n) {
  const bytes = Buffer.alloc(12)
  bytes.writeBigUInt64BE(BigInt(n), 4)
  return bytes
}

function seal(key, n, text) {
  const cipher = crypto.createCipheriv('aes-256-gcm', key, nonce(n))
  return Buffer.concat([cipher.update(text, 'utf8'), cipher.final(), cipher.getAuthTag()]).toString('base64')
}

function open(key, n, sealed) {
  const bytes = Buffer.from(sealed, 'base64')
  const decipher = crypto.createDecipheriv('aes-256-gcm', key, nonce(n))
  decipher.setAuthTag(bytes.subarray(-TAG_BYTES))
  return Buffer.concat([decipher.update(bytes.subarray(0, -TAG_BYTES)), decipher.final()]).toString('utf8')
}

/** Une fonction par commande ; phone : la clé qui a signé. */
function createFakeCipher() {
  const identity = createKeys()
  let line = null
  const of = (chat, phone) => (line?.chat === chat && line.phone === phone ? line : fail('CHAT_CLOSED', 'This chat is closed.'))

  return {
    async cipher({ offer }, phone, agentId) {
      const mine = createKeys()
      const answer = { chat: crypto.randomUUID(), key: spki(identity.publicKey), ephemeral: spki(mine.publicKey) }
      const text = transcript({ agentId, phone, offer, ...answer })
      line = { chat: answer.chat, phone, keys: lineKeys(mine.privateKey, offer, text), received: 0, sent: 0, messages: [], closed: false }
      return { ...answer, signature: crypto.sign('sha256', Buffer.from(text), identity.privateKey).toString('base64') }
    },
    async cipher_wait({ chat, after }, phone) {
      const until = Date.now() + 20_000
      for (;;) {
        const { messages, closed } = of(chat, phone)
        const fresh = messages.filter((message) => message.n > Number(after))
        if (fresh.length || closed || Date.now() > until) return { messages: fresh, closed }
        await new Promise((resolve) => setTimeout(resolve, 100))
      }
    },
    async cipher_send({ chat, n, sealed }, phone) {
      const current = of(chat, phone)
      if (Number(n) === current.received + 1) {
        const text = open(current.keys.phone, Number(n), sealed)
        current.received++
        if (text === 'bye') current.closed = true
        else {
          current.sent++
          current.messages.push({ n: current.sent, sealed: seal(current.keys.pc, current.sent, `You said: ${text}`) })
        }
      }
      return { n: Number(n) }
    },
    async cipher_close({ chat }, phone) {
      of(chat, phone)
      line = null
      return { closed: true }
    },
  }
}

module.exports = { createFakeCipher, transcript, lineKeys, seal, open, createKeys, spki }
