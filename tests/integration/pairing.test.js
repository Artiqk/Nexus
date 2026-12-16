const assert = require('node:assert/strict')
const test = require('node:test')
const { setup } = require('../helpers/scene')

test('pairing : un code donne un jeton, une seule fois', async (t) => {
  const { api, admin } = await setup(t)
  const { body: { code } } = await admin('/pairing-codes', { method: 'POST', body: { type: 'agent', name: 'PC Bureau' } })
  assert.match(code, /^[0-9A-Z]{4}-[0-9A-Z]{4}$/)

  const first = await api('/pairing', { method: 'POST', body: { code: code.toLowerCase() } })
  assert.equal(first.status, 201)
  assert.equal(first.body.device_id, 'AGENT-001')
  assert.match(first.body.token, /^nxs_.{43}$/)
  assert.equal((await api('/pairing', { method: 'POST', body: { code } })).status, 401)
  assert.equal((await api('/me', { token: first.body.token })).body.name, 'PC Bureau')
})

test('pairing : un code expiré est refusé', async (t) => {
  const { api, admin } = await setup(t, { pairingTtl: -1 })
  const { body: { code } } = await admin('/pairing-codes', { method: 'POST', body: { type: 'agent', name: 'PC' } })
  assert.equal((await api('/pairing', { method: 'POST', body: { code } })).body.error.code, 'INVALID_CODE')
})

test('pairing : les essais sont limités', async (t) => {
  const { api } = await setup(t)
  for (let i = 0; i < 10; i++) assert.equal((await api('/pairing', { method: 'POST', body: { code: 'AAAA-AAAA' } })).status, 401)
  assert.equal((await api('/pairing', { method: 'POST', body: { code: 'AAAA-AAAA' } })).status, 429)
})
