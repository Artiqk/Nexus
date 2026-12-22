const assert = require('node:assert/strict')
const test = require('node:test')
const { scene, until, pause } = require('../helpers/scene')

test('alertes : curseur de départ, puis événements de session', async (t) => {
  const { api, app, agent, agentId } = await scene(t)
  const start = await api('/alerts', { token: app.token })
  assert.equal(start.status, 200)
  assert.deepEqual(start.body.alerts, [])
  const waiting = api(`/alerts?after=${start.body.cursor}&wait=5`, { token: app.token })
  await pause()
  agent.send({ type: 'session_event', event: 'unlock', user: 'antoine', session_id: 1 })
  const { body } = await waiting
  assert.equal(body.alerts.length, 1)
  assert.equal(body.alerts[0].kind, 'session')
  assert.equal(body.alerts[0].agent_id, agentId)
  assert.equal(body.alerts[0].agent_name, 'PC')
  assert.deepEqual(body.alerts[0].detail, { event: 'unlock', user: 'antoine', session_id: 1 })
  assert.equal(body.cursor, body.alerts[0].id)
})

test('alertes : événements illisibles ignorés, et pas de « réponse inconnue »', async (t) => {
  const { api, app, agent, status } = await scene(t)
  const { cursor } = (await api('/alerts', { token: app.token })).body
  for (const junk of [{ event: 'explode' }, { event: 42 }, {}]) agent.send({ type: 'session_event', ...junk })
  agent.send({ type: 'session_event', event: 'lock', user: 'x'.repeat(500) })
  const { body } = await api(`/alerts?after=${cursor}&wait=2`, { token: app.token })
  assert.equal(body.alerts.length, 1)
  assert.equal(body.alerts[0].detail.user.length, 100)
  assert.equal(await status(), 'online')
})

test('alertes : une coupure brève ne prévient pas, une longue oui', async (t) => {
  const { api, app, agent, agentDevice, connect, status } = await scene(t, { offlineGrace: 150 })
  const first = await api('/alerts?after=0', { token: app.token })
  assert.deepEqual(first.body.alerts.map((a) => a.kind), ['paired', 'paired', 'online'])
  const cursor = first.body.cursor

  agent.ws.terminate()
  await until(async () => (await status()) === 'offline')
  await connect(agentDevice.token)
  await until(async () => (await status()) === 'online')
  await pause(250)
  assert.deepEqual((await api(`/alerts?after=${cursor}`, { token: app.token })).body.alerts, [])

  const second = await connect(agentDevice.token)
  second.ws.terminate()
  const { body } = await api(`/alerts?after=${cursor}&wait=3`, { token: app.token })
  assert.deepEqual(body.alerts.map((a) => a.kind), ['offline'])
})

test('alertes : paramètres invalides refusés, agents interdits', async (t) => {
  const { api, app, agentDevice } = await scene(t)
  assert.equal((await api('/alerts?after=-1', { token: app.token })).body.error.code, 'INVALID_PARAMETER')
  assert.equal((await api('/alerts?after=0&wait=abc', { token: app.token })).body.error.code, 'INVALID_PARAMETER')
  assert.equal((await api('/alerts', { token: agentDevice.token })).status, 403)
})

test('alertes : un nouvel appareil appairé prévient les téléphones déjà là', async (t) => {
  const { api, app, pair } = await scene(t)
  const { cursor } = (await api('/alerts', { token: app.token })).body
  const waiting = api(`/alerts?after=${cursor}&wait=5`, { token: app.token })
  await pause()
  const phone = await pair('application', 'Pixel 9')
  const [alert] = (await waiting).body.alerts
  assert.equal(alert.kind, 'paired')
  assert.equal(alert.agent_id, phone.device_id)
  assert.equal(alert.agent_name, 'Pixel 9')
  assert.deepEqual(alert.detail, { type: 'application' })
})
