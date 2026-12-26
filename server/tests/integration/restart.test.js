const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { WebSocket } = require('ws')
const { createNexus } = require('../../src/nexus')
const { until } = require('../helpers/scene')
const { createKey, unlock, signCommand } = require('../../simulator/lib/phone-key')

test('redémarrage : les jetons restent valables, les commandes en cours échouent', async (t) => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-test-'))
  const options = { dbPath: path.join(folder, 'nexus.db'), port: 0, adminPort: 0, host: '127.0.0.1' }
  const json = { 'content-type': 'application/json', 'x-nexus-admin': '1' }

  let nexus = createNexus(options)
  // Le serveur d'abord : Windows refuse d'effacer une base ouverte
  t.after(async () => {
    await nexus.stop()
    fs.rmSync(folder, { recursive: true, force: true })
  })
  const first = await nexus.start()
  let apiUrl = first.apiUrl
  const post = async (url, body, headers) => (await fetch(url, { method: 'POST', headers: { ...json, ...headers }, body: JSON.stringify(body) })).json()
  const key = createKey()
  const pair = async (type) => post(`${apiUrl}/api/v1/pairing`, { unlock_key: key.publicKey, code: (await post(`${first.adminUrl}/api/pairing-codes`, { type, name: type })).code })
  const agent = await pair('agent')
  const app = await pair('application')
  await fetch(`${first.adminUrl}/api/devices/${app.device_id}/rights/${agent.device_id}`, { method: 'PUT', headers: json, body: '{"commands":["ping"]}' })
  const auth = { authorization: `Bearer ${app.token}` }
  const hack = () => unlock((route, body) => post(`${apiUrl}/api/v1${route}`, body, auth), { ...app, private_key: key.privateKey }, agent.device_id)
  await hack()

  const ws = new WebSocket(`${apiUrl.replace('http', 'ws')}/ws/agent`, { headers: { authorization: `Bearer ${agent.token}` } })
  await new Promise((resolve) => ws.on('open', resolve))
  ws.send(JSON.stringify({ type: 'hello', protocol_version: 1, commands: ['trust_phone', 'ping'] }))
  const sent = await until(async () => {
    const command = await post(`${apiUrl}/api/v1/commands`, signCommand(key.privateKey, { cmd_id: 'ping', agent_id: agent.device_id }), auth)
    return command.request_id && command
  })
  await nexus.stop()

  nexus = createNexus(options)
  ;({ apiUrl } = await nexus.start())
  const read = async () => (await fetch(`${apiUrl}/api/v1/commands/${sent.request_id}`, { headers: auth })).json()
  assert.equal((await read()).error.code, 'LOCKED') // un redémarrage reverrouille
  await hack()
  const after = await read()
  assert.equal(after.status, 'failed')
  assert.equal(after.error.code, 'SERVER_RESTARTED')
  assert.equal((await fetch(`${apiUrl}/api/v1/me`, { headers: { authorization: `Bearer ${agent.token}` } })).status, 200)
})
