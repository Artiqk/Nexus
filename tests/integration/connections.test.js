const assert = require('node:assert/strict')
const test = require('node:test')
const { setup, scene, until, pause } = require('../helpers/scene')

test('agent déconnecté : ses commandes échouent tout de suite', async (t) => {
  const { command, read, agent, status } = await scene(t)
  const id = (await command('ping')).body.request_id
  agent.ws.terminate()
  const failed = await until(async () => { const c = await read(id); return c.status === 'failed' && c })
  assert.equal(failed.error.code, 'AGENT_DISCONNECTED')
  assert.equal(await status(), 'offline')
  assert.equal((await command('ping')).body.error.code, 'AGENT_OFFLINE')
})

test('reconnexion : l’ancienne connexion ne déconnecte pas la nouvelle', async (t) => {
  const { agent, agentDevice, connect, status, command } = await scene(t)
  const second = await connect(agentDevice.token)
  assert.equal(await agent.ws.closed, 4000)
  await until(async () => (await status()) === 'online')
  await pause()
  assert.equal(await status(), 'online')
  await command('ping')
  await until(() => second.inbox.length === 1)
})

test('agent muet : détecté par le battement de cœur', async (t) => {
  const { agent, status } = await scene(t, { heartbeatInterval: 60 })
  agent.ws._socket.pause() // câble débranché : plus rien ne passe, mais rien n'est fermé
  await until(async () => (await status()) === 'offline')
})

test('agent qui ne se présente pas : fermé', async (t) => {
  const { pair, connect } = await setup(t, { helloTimeout: 40 })
  const { token } = await pair('agent')
  const agent = await connect(token, { skipHello: true })
  assert.equal(await agent.ws.closed, 4002)
})

test('messages illisibles : ignorés, l’agent reste connecté', async (t) => {
  const { agent, status } = await scene(t)
  for (const junk of ['{', 'null', '42', '[]', '{"type":"result"}', '{"type":"result","request_id":{}}']) agent.ws.send(junk)
  await pause()
  assert.equal(await status(), 'online')
})
