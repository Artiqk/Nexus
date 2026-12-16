const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { WebSocket } = require('ws')
const { createNexus } = require('../../src/nexus')
const { until } = require('../helpers/scene')

test('redémarrage : les jetons restent valables, les commandes en cours échouent', async (t) => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-test-'))
  t.after(() => fs.rmSync(folder, { recursive: true, force: true }))
  const options = { dbPath: path.join(folder, 'nexus.db'), port: 0, adminPort: 0, host: '127.0.0.1' }
  const json = { 'content-type': 'application/json', 'x-nexus-admin': '1' }

  let nexus = createNexus(options)
  const first = await nexus.start()
  let apiUrl = first.apiUrl
  const post = async (url, body, headers) => (await fetch(url, { method: 'POST', headers: { ...json, ...headers }, body: JSON.stringify(body) })).json()
  const pair = async (type) => post(`${apiUrl}/api/v1/pairing`, { code: (await post(`${first.adminUrl}/api/pairing-codes`, { type, name: type })).code })
  const agent = await pair('agent')
  const app = await pair('application')
  const auth = { authorization: `Bearer ${app.token}` }

  const ws = new WebSocket(`${apiUrl.replace('http', 'ws')}/ws/agent`, { headers: { authorization: `Bearer ${agent.token}` } })
  await new Promise((resolve) => ws.on('open', resolve))
  ws.send(JSON.stringify({ type: 'hello', protocol_version: 1, commands: ['ping'] }))
  const sent = await until(async () => {
    const command = await post(`${apiUrl}/api/v1/commands`, { cmd_id: 'ping', agent_id: agent.device_id }, auth)
    return command.request_id && command
  })
  await nexus.stop()

  nexus = createNexus(options)
  ;({ apiUrl } = await nexus.start())
  t.after(() => nexus.stop())
  const after = await (await fetch(`${apiUrl}/api/v1/commands/${sent.request_id}`, { headers: auth })).json()
  assert.equal(after.status, 'failed')
  assert.equal(after.error.code, 'SERVER_RESTARTED')
  assert.equal((await fetch(`${apiUrl}/api/v1/me`, { headers: { authorization: `Bearer ${agent.token}` } })).status, 200)
})
