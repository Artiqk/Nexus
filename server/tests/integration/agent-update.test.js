const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { signCommand } = require('../../simulator/lib/phone-key')
const { setup, until } = require('../helpers/scene')

test('mise à jour de l’agent : servie telle quelle, aux agents appairés seulement', async (t) => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-update-'))
  t.after(() => fs.rmSync(folder, { recursive: true, force: true }))
  const agentExe = path.join(folder, 'NexusAgent.exe')
  const { api, apiUrl, pair } = await setup(t, { agentExe })
  const { token } = await pair('agent')
  const phone = await pair('application')

  // Rien de déposé : 404, au format d'erreur habituel.
  for (const route of ['/agent-update', '/agent-update/file']) {
    const missing = await api(route, { token })
    assert.equal(missing.status, 404)
    assert.equal(missing.body.error.code, 'NOT_FOUND')
  }

  const manifest = { version: '9.9.9', size: 13, sha256: 'ab', signature: 'cd' }
  fs.writeFileSync(agentExe, 'MZ fake agent')
  fs.writeFileSync(`${agentExe}.json`, JSON.stringify(manifest))

  assert.deepEqual((await api('/agent-update', { token })).body, manifest)
  const file = await fetch(`${apiUrl}/api/v1/agent-update/file`, { headers: { authorization: `Bearer ${token}` } })
  assert.equal(await file.text(), 'MZ fake agent') // sans la fin ajoutée au téléchargement du tableau de bord

  for (const route of ['/agent-update', '/agent-update/file']) {
    assert.equal((await api(route)).status, 401)
    assert.equal((await api(route, { token: phone.token })).status, 403)
  }
})

test('mise à jour de l’agent : proposée seulement à un PC en retard qui sait la faire', async (t) => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-update-'))
  t.after(() => fs.rmSync(folder, { recursive: true, force: true }))
  const agentExe = path.join(folder, 'NexusAgent.exe')
  const { api, pair, connect, hack } = await setup(t, { agentExe })
  const phone = await pair('application')
  const device = await pair('agent')
  const offered = async () => (await api(`/agents/${device.device_id}`, { token: phone.token })).body.update
  const drop = (/** @type {string} */ text) => fs.writeFileSync(`${agentExe}.json`, text)
  const hello = async (/** @type {object} */ fields) => {
    const agent = await connect(device.token, { hello: fields })
    await until(async () => (await api(`/agents/${device.device_id}`, { token: phone.token })).body.agent_version === fields.agent_version)
    return agent
  }
  const commands = ['trust_phone', 'agent_update']

  const agent = await hello({ agent_version: '1.9.0', commands })
  assert.equal(await offered(), null) // rien de déposé
  drop('{"version": "1.10.0"}')
  assert.equal(await offered(), '1.10.0') // sans redémarrer, et 1.10 est plus récent que 1.9
  for (const text of ['{"version": "1.9.0"}', '{"version": "1.8.9"}', '{"version": "../2.0.0"}', '{', 'null']) {
    drop(text)
    assert.equal(await offered(), null, text)
  }

  // La version approuvée sur le téléphone va jusqu'à l'agent, signée.
  drop('{"version": "1.10.0"}')
  await hack(phone, device.device_id)
  const body = signCommand(phone.private_key, { cmd_id: 'agent_update', agent_id: device.device_id, parameters: { version: '1.10.0' } })
  assert.equal((await api('/commands', { method: 'POST', token: phone.token, body })).status, 202)
  await until(() => agent.inbox.some((message) => message.payload === body.payload))

  await hello({ agent_version: '1.5.0', commands: ['trust_phone'] })
  assert.equal(await offered(), null) // trop ancien pour se mettre à jour depuis le téléphone
})
