/**
 * Décor des tests d'intégration : de vrais serveurs HTTP, de vrais WebSockets, et une
 * base en mémoire. Tout est arrêté automatiquement à la fin de chaque test.
 */
const assert = require('node:assert/strict')
const { WebSocket } = require('ws')
const { createNexus } = require('../../src/nexus')
const { createKey, unlock, signCommand } = require('../../simulator/lib/phone-key')

/** Un serveur vide, et de quoi l'appeler, appairer un appareil ou connecter un agent. */
async function setup(t, overrides = {}) {
  const nexus = createNexus({ dbPath: ':memory:', port: 0, adminPort: 0, host: '127.0.0.1', ...overrides })
  const { apiUrl, adminUrl } = await nexus.start()
  const sockets = []
  t.after(async () => { sockets.forEach((ws) => ws.terminate()); await nexus.stop() })

  const call = async (url, { method = 'GET', body, token, headers = {} } = {}) => {
    const response = await fetch(url, {
      method,
      headers: { 'content-type': 'application/json', ...(token && { authorization: `Bearer ${token}` }), ...headers },
      body: body && JSON.stringify(body),
    })
    const text = await response.text()
    return { status: response.status, body: text ? JSON.parse(text) : null }
  }
  const api = (route, options) => call(`${apiUrl}/api/v1${route}`, options)
  const admin = (route, options) => call(`${adminUrl}/api${route}`, { headers: { 'x-nexus-admin': '1' }, ...options })

  /** Un téléphone reçoit tous les PC, sauf pour tester les droits. */
  const pair = async (type, name = 'Test', { allPcs = true } = {}) => {
    const { body: { code } } = await admin('/pairing-codes', { method: 'POST', body: { type, name } })
    const key = createKey()
    const { body: device } = await api('/pairing', { method: 'POST', body: { code, unlock_key: key.publicKey } })
    if (type === 'application' && allPcs) await admin(`/devices/${device.device_id}/all-pcs`, { method: 'PUT', body: { on: true } })
    return { ...device, private_key: key.privateKey }
  }
  /** HACK : ouvre un PC à un téléphone. */
  const hack = (app, agentId) => unlock(async (route, body) => (await api(route, { method: 'POST', token: app.token, body })).body, app, agentId)

  // Agent minimal, piloté à la main par le test.
  const connect = async (token, { hello = {}, skipHello = false } = {}) => {
    const ws = new WebSocket(`${apiUrl.replace('http', 'ws')}/ws/agent`, { headers: { authorization: `Bearer ${token}` } })
    sockets.push(ws)
    const inbox = []
    ws.on('message', (data) => inbox.push(JSON.parse(data)))
    ws.closed = new Promise((resolve) => ws.on('close', resolve))
    await new Promise((resolve, reject) => {
      ws.on('open', resolve)
      ws.on('unexpected-response', (req, res) => reject(new Error(String(res.statusCode))))
      ws.on('error', reject)
    })
    const agent = { ws, inbox, send: (message) => ws.send(JSON.stringify(message)) }
    if (!skipHello) {
      agent.send({ type: 'hello', protocol_version: 1, hostname: 'PC', os: 'Windows', commands: ['trust_phone', 'ping', 'traceroute', 'screenshot', 'launch_app', 'shutdown', 'drop_file', 'volume_set', 'file_get', 'clipboard_set'], apps: [{ id: 'firefox', name: 'Firefox' }], ...hello })
    }
    return agent
  }
  return { nexus, apiUrl, adminUrl, api, admin, pair, hack, connect }
}

/** Attend qu'une condition devienne vraie, 3 secondes au plus. */
async function until(check, message = 'condition jamais atteinte') {
  for (let i = 0; i < 300; i++) {
    const value = await check()
    if (value) return value
    await new Promise((resolve) => setTimeout(resolve, 10))
  }
  assert.fail(message)
}

/** Un agent en ligne et une application, prêts à dialoguer. */
async function scene(t, overrides) {
  const s = await setup(t, overrides)
  const agentDevice = await s.pair('agent', 'PC')
  const app = await s.pair('application', 'Téléphone')
  const agent = await s.connect(agentDevice.token)
  const agentId = agentDevice.device_id
  await s.hack(app, agentId)
  const status = async () => (await s.api(`/agents/${agentId}`, { token: app.token })).body.status
  await until(async () => (await status()) === 'online')
  const command = (cmd_id, parameters, phone = app) => s.api('/commands', { method: 'POST', token: phone.token, body: signCommand(phone.private_key, { cmd_id, agent_id: agentId, parameters }) })
  const read = async (id, token = app.token) => (await s.api(`/commands/${id}`, { token })).body
  return { ...s, agentDevice, agentId, app, agent, status, command, read }
}

/** Laisse passer un court instant, pour vérifier que rien ne se produit. */
const pause = (ms = 50) => new Promise((resolve) => setTimeout(resolve, ms))

/** Ce que le téléphone a signé, dans un message reçu par l'agent. */
const signedIn = (message) => JSON.parse(message.payload)

module.exports = { setup, scene, until, pause, signedIn }
