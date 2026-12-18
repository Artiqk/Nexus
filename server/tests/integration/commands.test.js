const assert = require('node:assert/strict')
const test = require('node:test')
const { scene, until, pause } = require('../helpers/scene')

test('commande : waiting → running → done', async (t) => {
  const { command, read, agent, status } = await scene(t)
  const created = await command('ping', { host: '1.1.1.1' })
  assert.equal(created.status, 202)
  assert.equal(created.body.status, 'waiting')
  const id = created.body.request_id

  const received = await until(() => agent.inbox[0])
  assert.deepEqual(received, { protocol_version: 1, type: 'command', request_id: id, cmd_id: 'ping', parameters: { host: '1.1.1.1' } })
  assert.equal(await status(), 'busy')

  agent.send({ type: 'running', request_id: id })
  await until(async () => (await read(id)).status === 'running')
  agent.send({ type: 'result', request_id: id, status: 'done', result: { reply: 'pong' } })
  const done = await until(async () => { const c = await read(id); return c.status === 'done' && c })
  assert.deepEqual(done.result, { reply: 'pong' })
  assert.equal(await status(), 'online')
})

test('commandes simultanées : chaque réponse retrouve sa demande, même dans le désordre', async (t) => {
  const { command, read, agent } = await scene(t)
  const ids = await Promise.all([1, 2, 3].map(async () => (await command('ping')).body.request_id))
  await until(() => agent.inbox.length === 3)
  for (const id of [...ids].reverse()) agent.send({ type: 'result', request_id: id, status: 'done', result: { id } })
  for (const id of ids) await until(async () => (await read(id)).result?.id === id)
})

test('commande refusée : inconnue, non acceptée par l’agent, prévue, paramètre invalide', async (t) => {
  const { command } = await scene(t)
  const code = async (...args) => (await command(...args)).body.error?.code
  assert.equal(await code('format_disk'), 'UNKNOWN_COMMAND')
  assert.equal(await code('shell', { command: 'dir' }), 'COMMAND_NOT_ALLOWED')
  assert.equal(await code('live_feed'), 'NOT_IMPLEMENTED')
  assert.equal(await code('ping', { host: '-n 1000' }), 'INVALID_PARAMETER')
  assert.equal(await code('ping', { host: '1.1.1.1 & calc' }), 'INVALID_PARAMETER')
  assert.equal(await code('ping', { autre: 'x' }), 'INVALID_PARAMETER')
  assert.equal(await code('launch_app', { app_id: 'inconnue' }), 'INVALID_PARAMETER')
  assert.equal((await command('launch_app', { app_id: 'firefox' })).status, 202)
})

test('délai dépassé : failed, et la réponse tardive est ignorée', async (t) => {
  const { command, read, agent } = await scene(t)
  const realNow = Date.now
  t.after(() => { Date.now = realNow })
  const id = (await command('ping')).body.request_id
  Date.now = () => realNow() + 60_000 // on avance l'horloge au lieu d'attendre
  const failed = await until(async () => { const c = await read(id); return c.status === 'failed' && c })
  assert.equal(failed.error.code, 'TIMEOUT')
  agent.send({ type: 'result', request_id: id, status: 'done', result: {} })
  await pause()
  assert.equal((await read(id)).status, 'failed')
})

test('capture d’écran : lisible, mais jamais écrite en base', async (t) => {
  const { command, read, agent } = await scene(t, { volatileTtl: 1 })
  const id = (await command('screenshot')).body.request_id
  await until(() => agent.inbox.length)
  agent.send({ type: 'result', request_id: id, status: 'done', result: { mime: 'image/png', data: 'AAAA' } })
  const done = await until(async () => { const c = await read(id); return c.status === 'done' && c })
  assert.equal(done.result.data, 'AAAA')
  const later = await until(async () => { const c = await read(id); return c.result_expired && c })
  assert.equal(later.result, null)
})

test('fichier rendu par l’agent : hors du JSON, servi en octets à son seul demandeur', async (t) => {
  const { command, read, agent, apiUrl, app, pair } = await scene(t, { volatileTtl: 1 })
  const id = (await command('file_get', { path: 'Documents/note.txt' })).body.request_id
  await until(() => agent.inbox.length)
  const bytes = Buffer.from('contenu du fichier')
  agent.send({ type: 'result', request_id: id, status: 'done', result: { name: 'note.txt', size: bytes.length, mime: 'text/plain', data: bytes.toString('base64') } })
  const done = await until(async () => { const c = await read(id); return c.status === 'done' && c })
  assert.deepEqual(done.result, { name: 'note.txt', size: bytes.length, mime: 'text/plain', download: true })

  const download = (token) => fetch(`${apiUrl}/api/v1/commands/${id}/file`, { headers: { authorization: `Bearer ${token}` } })
  const response = await download(app.token)
  assert.equal(response.status, 200)
  assert.equal(response.headers.get('content-type'), 'application/octet-stream')
  assert.equal(Number(response.headers.get('content-length')), bytes.length)
  assert.deepEqual(Buffer.from(await response.arrayBuffer()), bytes)

  const stranger = await pair('application', 'Autre')
  assert.equal((await download(stranger.token)).status, 404)
  await until(async () => (await read(id)).result_expired)
  assert.equal((await (await download(app.token)).json()).error.code, 'FILE_NOT_AVAILABLE')
})

test('presse-papiers : l’agent reçoit le texte, le serveur ne garde que sa longueur', async (t) => {
  const { command, agent } = await scene(t)
  const response = await command('clipboard_set', { text: 'secret' })
  assert.equal(response.status, 202)
  assert.deepEqual(response.body.parameters, { text: '6 characters' })
  assert.equal((await until(() => agent.inbox[0])).parameters.text, 'secret')
})

test('traceroute sans hôte : la route vers l’appareil qui envoie la commande', async (t) => {
  const { command, agent } = await scene(t)
  assert.equal((await command('traceroute', {})).status, 202)
  const received = await until(() => agent.inbox[0])
  assert.equal(received.cmd_id, 'traceroute')
  assert.match(received.parameters.host, /^(127\.0\.0\.1|::1)$/)
})

test('drop_file : l’agent reçoit le fichier, le serveur ne garde que sa taille', async (t) => {
  const { command, agent } = await scene(t)
  const data = Buffer.alloc(3 * 1024 * 1024, 7).toString('base64') // plus gros que l'ancienne limite de 16 Ko
  const response = await command('drop_file', { name: 'photo.jpg', data })
  assert.equal(response.status, 202)
  const created = response.body
  assert.deepEqual(created.parameters, { name: 'photo.jpg', data: '3.0 MB' })
  const received = await until(() => agent.inbox[0])
  assert.equal(received.parameters.data, data)
})

test('LAST RUN : le dernier lancement d’une commande sur ce PC, résultat et saisie compris', async (t) => {
  const { command, agent, api, app, agentId } = await scene(t)
  const first = (await command('ping', { host: '1.1.1.1' })).body.request_id
  await until(() => agent.inbox.length === 1)
  agent.send({ type: 'result', request_id: first, status: 'done', result: { n: 1 } })
  const second = (await command('ping', { host: '8.8.8.8' })).body.request_id
  await until(() => agent.inbox.length === 2)
  agent.send({ type: 'result', request_id: second, status: 'done', result: { n: 2 } })
  await command('port_scan')
  const last = async (query) => (await api(`/commands?${query}`, { token: app.token })).body.commands
  await until(async () => (await last(`agent_id=${agentId}&cmd_id=ping`))[0]?.result?.n === 2)
  const runs = await last(`agent_id=${agentId}&cmd_id=ping&limit=5`)
  assert.deepEqual(runs.map((c) => c.request_id), [second, first])
  assert.equal(runs[1].result.n, 1)
  // La dernière saisie revient avec : l'application la propose à nouveau
  assert.deepEqual(runs[0].parameters, { host: '8.8.8.8' })
  assert.deepEqual(await last(`agent_id=${agentId}&cmd_id=traceroute`), [])
  assert.deepEqual(await last('agent_id=nope&cmd_id=ping'), [])
})
