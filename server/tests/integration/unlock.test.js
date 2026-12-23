const assert = require('node:assert/strict')
const test = require('node:test')
const { scene, setup } = require('../helpers/scene')
const { createKey, sign, signCommand } = require('../../simulator/lib/phone-key')

test('verrou : le jeton seul ne commande rien et ne lit aucun résultat', async (t) => {
  const { api, agent, agentId, app, command, read, pair, hack } = await scene(t)
  const locked = async (route, options) => {
    const { status, body } = await api(route, options)
    assert.equal(status, 423, route)
    assert.equal(body.error.code, 'LOCKED')
  }
  const { token, ...phone } = await pair('application', 'Autre')
  const body = signCommand(phone.private_key, { cmd_id: 'ping', agent_id: agentId })
  await locked('/commands', { method: 'POST', token, body })
  await locked(`/commands?agent_id=${agentId}&cmd_id=ping`, { token })
  await locked(`/routines?agent_id=${agentId}`, { token })
  await locked('/routines', { method: 'POST', token, body: { agent_id: agentId } })
  const routine = (await api('/routines', { method: 'POST', token: app.token, body: { agent_id: agentId, name: 'X', steps: [{ cmd_id: 'volume_set', parameters: { level: '1' } }] } })).body
  await locked(`/routines/${routine.id}`, { token })
  await locked(`/routines/${routine.id}`, { method: 'PUT', token, body: {} })
  await locked(`/routines/${routine.id}`, { method: 'DELETE', token })
  assert.equal((await api('/agents', { token })).status, 200)
  assert.equal(agent.inbox.length, 0)

  await hack({ token, ...phone }, agentId)
  const sent = await api('/commands', { method: 'POST', token, body })
  assert.equal(sent.status, 202)
  assert.equal((await read((await command('ping')).body.request_id)).status, 'waiting')
})

test('verrou : ouvert PC par PC, et refermé sans activité', async (t) => {
  const { api, app, agentId, pair, connect, command } = await scene(t, { unlockIdle: 300 })
  const other = await pair('agent', 'Portable')
  await connect(other.token)
  assert.equal((await api('/commands', { method: 'POST', token: app.token, body: signCommand(app.private_key, { cmd_id: 'ping', agent_id: other.device_id }) })).status, 423)
  // S'en servir repousse la fermeture au-delà du premier délai
  let id
  for (let i = 0; i < 4; i++) {
    const sent = await command('file_get', { path: 'a' })
    assert.equal(sent.status, 202)
    id = sent.body.request_id
    await new Promise((resolve) => setTimeout(resolve, 120))
  }
  await new Promise((resolve) => setTimeout(resolve, 400))
  assert.equal((await command('ping')).status, 423)
  assert.equal((await api(`/commands/${id}`, { token: app.token })).status, 423)
  assert.equal((await api(`/commands/${id}/file`, { token: app.token })).status, 423)
  assert.equal((await api(`/routines?agent_id=${agentId}`, { token: app.token })).status, 423)
})

test('verrou : une signature ne vaut que pour son défi, son PC et sa clé', async (t) => {
  const { api, app, agentId, pair } = await scene(t)
  const other = (await pair('agent', 'Portable')).device_id
  const post = async (route, body) => (await api(route, { method: 'POST', token: app.token, body }))
  const ask = async (id) => (await post('/unlock/challenge', { agent_id: id })).body.challenge
  const refused = async (id, signature) => assert.equal((await post('/unlock', { agent_id: id, signature })).body.error.code, 'UNLOCK_REFUSED')

  await refused(other, 'AAAA') // sans défi
  await refused(other, sign(app.private_key, app.device_id, agentId, await ask(other))) // autre PC
  await refused(other, sign(createKey().privateKey, app.device_id, other, await ask(other))) // autre clé
  await ask(other)
  await refused(other, undefined)

  const good = sign(app.private_key, app.device_id, other, await ask(other))
  assert.equal((await post('/unlock', { agent_id: other, signature: good })).status, 200)
  await refused(other, good) // rejouée
  for (let i = 0; i < 5; i++) await refused(other, 'AAAA')
  assert.equal((await post('/unlock', { agent_id: other, signature: 'AAAA' })).status, 429)
  assert.equal((await post('/unlock/challenge', { agent_id: 'AGENT-404' })).status, 404)
})

test('verrou : un téléphone sans clé doit être mis à jour, puis appairé à nouveau', async (t) => {
  const { api, admin } = await setup(t)
  const { body: { code } } = await admin('/pairing-codes', { method: 'POST', body: { type: 'application', name: 'Pixel' } })
  const pair = (unlock_key) => api('/pairing', { method: 'POST', body: { code, unlock_key } })
  for (const key of [undefined, 'AAAA', 42]) assert.equal((await pair(key)).body.error.code, 'INVALID_PARAMETER')
  assert.equal((await pair(createKey().publicKey)).status, 201) // le code n'a pas été usé
})

test('verrou coupé : avec une signature faite pour ça, pour ce téléphone et ce PC seulement', async (t) => {
  const { api, app, agentId, pair, hack } = await scene(t, { unlockIdle: 100 })
  const other = await pair('application', 'Autre')
  const challenge = async () => (await api('/unlock/challenge', { method: 'POST', token: app.token, body: { agent_id: agentId } })).body.challenge
  const set = async (on, signature) => api('/unlock/lock', { method: 'PUT', token: app.token, body: { agent_id: agentId, on, signature } })
  const lock = async ({ token }) => (await api(`/agents/${agentId}`, { token })).body.lock
  const ping = async ({ token, private_key }) => (await api('/commands', { method: 'POST', token, body: signCommand(private_key, { cmd_id: 'ping', agent_id: agentId }) })).status
  const idle = () => new Promise((resolve) => setTimeout(resolve, 150))

  // Ni sans signature, ni avec celle d'un HACK, ni même PC ouvert
  await hack(app, agentId)
  assert.equal((await set(false)).body.error.code, 'UNLOCK_REFUSED')
  assert.equal((await set(false, sign(app.private_key, app.device_id, agentId, await challenge()))).body.error.code, 'UNLOCK_REFUSED')
  for (const on of [undefined, 'false', 0]) assert.equal((await set(on)).body.error.code, 'INVALID_PARAMETER')
  assert.equal(await lock(app), true)

  assert.deepEqual((await set(false, sign(app.private_key, app.device_id, agentId, await challenge(), 'nexus-lock-off'))).body, { lock: false })
  assert.equal(await lock(app), false)
  assert.equal((await api('/agents', { token: app.token })).body.agents[0].lock, false)
  await idle()
  assert.equal(await ping(app), 202) // jamais reverrouillé
  assert.equal((await api('/unlock', { method: 'POST', token: app.token, body: { agent_id: agentId } })).status, 200)

  assert.equal(await lock(other), true)
  assert.equal(await ping(other), 423)
  assert.equal((await api('/unlock', { method: 'POST', token: other.token, body: { agent_id: agentId } })).status, 403)

  // Remis sans empreinte, et effectif tout de suite
  assert.deepEqual((await set(true)).body, { lock: true })
  assert.equal(await ping(app), 423)
})
