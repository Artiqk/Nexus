const assert = require('node:assert/strict')
const http = require('node:http')
const test = require('node:test')
const { setup, until } = require('../helpers/scene')

test('admin : refusé sans en-tête, ou avec un nom d’hôte étranger', async (t) => {
  const { admin, adminUrl } = await setup(t)
  const body = { type: 'agent', name: 'X' }
  assert.equal((await admin('/pairing-codes', { method: 'POST', body, headers: {} })).status, 403)
  const status = await new Promise((resolve) => {
    http.get(`${adminUrl}/api/stream`, { headers: { host: 'pirate.example' } }, (res) => { res.resume(); resolve(res.statusCode) })
  })
  assert.equal(status, 403)
})

test('admin : le flux envoie l’état puis les changements, sans jeton ni hash', async (t) => {
  const { adminUrl, pair } = await setup(t)
  const abort = new AbortController()
  const response = await fetch(`${adminUrl}/api/stream`, { signal: abort.signal })
  let text = ''
  const reading = (async () => { for await (const part of response.body) text += Buffer.from(part) })().catch(() => {})
  await until(() => text.includes('event: state'))
  const { token } = await pair('agent', 'Nouveau PC')
  await until(() => text.includes('event: device') && text.includes('Nouveau PC'))
  assert.ok(!text.includes(token) && !text.includes('token_hash'))
  abort.abort()
  await reading
})

test('admin : le tableau de bord ne peut pas envoyer de commande', async (t) => {
  const { admin } = await setup(t)
  assert.equal((await admin('/commands', { method: 'POST', body: { cmd_id: 'ping', agent_id: 'AGENT-001' } })).status, 404)
})
