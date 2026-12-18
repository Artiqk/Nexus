const assert = require('node:assert/strict')
const test = require('node:test')
const { setup, scene, pause } = require('../helpers/scene')

test('autorisations : jeton absent, jeton faux, agent sur une route d’application', async (t) => {
  const { api, pair, connect } = await setup(t)
  assert.equal((await api('/agents')).status, 401)
  assert.equal((await api('/agents', { token: 'nxs_faux' })).status, 401)
  const agent = await pair('agent')
  assert.equal((await api('/agents', { token: agent.token })).status, 403)
  const app = await pair('application')
  await assert.rejects(connect(app.token), /403/)
  await assert.rejects(connect('nxs_faux'), /401/)
})

test('isolation : ni les autres apps ni les autres agents n’accèdent à une commande', async (t) => {
  const { command, api, pair, connect, read } = await scene(t)
  const id = (await command('ping')).body.request_id
  const otherApp = await pair('application')
  assert.equal((await api(`/commands/${id}`, { token: otherApp.token })).status, 404)
  const otherAgent = await connect((await pair('agent')).token)
  otherAgent.send({ type: 'result', request_id: id, status: 'done', result: 'usurpé' })
  await pause()
  assert.equal((await read(id)).status, 'waiting')
})

test('révocation : connexion coupée et jeton inutilisable', async (t) => {
  const { admin, agent, agentId, agentDevice, app, api, connect, pair } = await scene(t)
  assert.equal((await admin(`/devices/${agentId}/revoke`, { method: 'POST' })).status, 204)
  assert.equal(await agent.ws.closed, 4001)
  await assert.rejects(connect(agentDevice.token), /401/)
  await admin(`/devices/${app.device_id}/revoke`, { method: 'POST' })
  assert.equal((await api('/me', { token: app.token })).status, 401)
  assert.equal((await pair('agent')).device_id, 'AGENT-002') // identifiant jamais réattribué
})
