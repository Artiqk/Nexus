const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { scene, until, pause, signedIn } = require('../helpers/scene')
const { signCommand, isSigned } = require('../../simulator/lib/phone-key')

test('commande : waiting → running → done', async (t) => {
  const { command, read, agent, status } = await scene(t)
  const created = await command('ping', { host: '1.1.1.1' })
  assert.equal(created.status, 202)
  assert.equal(created.body.status, 'waiting')
  const id = created.body.request_id

  const received = await until(() => agent.inbox[0])
  assert.equal(received.type, 'command')
  assert.equal(received.request_id, id)
  const { cmd_id, parameters } = signedIn(received)
  assert.deepEqual({ cmd_id, parameters }, { cmd_id: 'ping', parameters: { host: '1.1.1.1' } })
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

test('signature : transmise telle quelle, et obligatoire', async (t) => {
  const { api, app, agent, agentId } = await scene(t)
  const post = (body) => api('/commands', { method: 'POST', token: app.token, body })
  const signed = signCommand(app.private_key, { cmd_id: 'ping', agent_id: agentId, parameters: { host: ' 1.1.1.1 ' } })
  assert.equal((await post(signed)).status, 202)
  const { payload, signature, key } = await until(() => agent.inbox[0])
  assert.deepEqual({ payload, signature, key }, signed)
  assert.ok(isSigned({ payload, signature, key }))

  const old = { cmd_id: 'ping', agent_id: agentId, parameters: {} }
  for (const body of [old, { ...old, ...signed, signature: undefined }, { ...signed, key: 42 }, { ...signed, payload: 'x' }, { ...signed, payload: 'null' }]) {
    assert.equal((await post(body)).body.error.code, 'INVALID_PARAMETER')
  }
  assert.equal(agent.inbox.length, 1)
})

test('agent d’avant les signatures : rien ne lui est envoyé', async (t) => {
  const { command, agentDevice, connect } = await scene(t)
  const old = await connect(agentDevice.token, { hello: { commands: ['ping'] } })
  await until(async () => (await command('ping')).body.error?.code === 'AGENT_OUTDATED')
  assert.equal(old.inbox.length, 0)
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

test('arrêter une commande : le PC répond ABORTED, ou son vrai résultat si c’est trop tard', async (t) => {
  const { api, app, agentDevice, connect, command, read, pair } = await scene(t)
  const hello = { commands: ['trust_phone', 'ping'] }
  const abort = (id, token = app.token) => api(`/commands/${id}/abort`, { method: 'POST', token })

  const old = (await command('ping')).body.request_id
  assert.equal((await abort(old)).body.error.code, 'AGENT_OUTDATED')

  const agent = await connect(agentDevice.token, { hello: { ...hello, can_abort: true } })
  const send = () => until(async () => (await command('ping')).body.request_id)
  const id = await send()
  assert.equal((await abort(id, (await pair('application', 'Autre')).token)).status, 404)
  const asked = await until(async () => { const answer = await abort(id); return answer.status === 202 && answer })
  assert.equal(asked.body.status, 'waiting')
  const received = await until(() => agent.inbox.find((message) => message.type === 'abort'))
  assert.equal(received.request_id, id)
  agent.send({ type: 'result', request_id: id, status: 'failed', error: { code: 'ABORTED', message: 'Stopped from the phone.' } })
  const stopped = await until(async () => { const c = await read(id); return c.status === 'failed' && c })
  assert.equal(stopped.error.code, 'ABORTED')
  assert.equal((await abort(id)).body.status, 'failed')
  assert.equal(agent.inbox.filter((message) => message.type === 'abort').length, 1)

  const late = await send()
  await abort(late)
  agent.send({ type: 'result', request_id: late, status: 'done', result: { reply: 'pong' } })
  await until(async () => (await read(late)).status === 'done')
})

test('sortie en direct : la dernière reçue, à son seul demandeur, oubliée à la fin', async (t) => {
  const { api, app, agentDevice, connect, command, read, pair } = await scene(t)
  const agent = await connect(agentDevice.token, { hello: { commands: ['trust_phone', 'shell'], can_powershell: true } })
  const send = (parameters) => command('shell', { command: 'ping -n 8 nexus', ...parameters })
  const id = await until(async () => (await send({ cwd: '~', shell: 'powershell' })).body.request_id)
  assert.equal((await send({ shell: 'bash' })).body.error.code, 'INVALID_PARAMETER')
  const { body: { agents } } = await api('/agents', { token: app.token })
  assert.equal(agents[0].can_powershell, true)

  // Pas encore commencée : rien à montrer.
  agent.send({ type: 'output', request_id: id, stdout: 'too early', stderr: '' })
  agent.send({ type: 'running', request_id: id })
  const started = await until(async () => { const c = await read(id); return c.status === 'running' && c })
  assert.equal(started.output, null)

  agent.send({ type: 'output', request_id: id, stdout: 'one\n', stderr: '' })
  agent.send({ type: 'output', request_id: id, stdout: 'one\ntwo\n', stderr: 42 })
  const live = await until(async () => { const c = await read(id); return c.output?.stdout.includes('two') && c })
  assert.deepEqual(live.output, { stdout: 'one\ntwo\n', stderr: '' })
  assert.equal(live.result, null)
  const other = await pair('application', 'Autre')
  assert.equal((await api(`/commands/${id}`, { token: other.token })).status, 404)

  agent.send({ type: 'output', request_id: id, stdout: `${'x'.repeat(30_000)}end`, stderr: '' })
  const long = await until(async () => { const c = await read(id); return c.output.stdout.endsWith('end') && c })
  assert.equal(long.output.stdout.length, 20_000)

  agent.send({ type: 'result', request_id: id, status: 'done', result: { exit_code: 0, stdout: 'all', stderr: '', cwd: 'C:\\' } })
  agent.send({ type: 'output', request_id: id, stdout: 'too late', stderr: '' })
  const done = await until(async () => { const c = await read(id); return c.status === 'done' && c })
  await pause()
  assert.equal(done.result.stdout, 'all')
  assert.equal((await read(id)).output, null)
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
  assert.equal(signedIn(await until(() => agent.inbox[0])).parameters.text, 'secret')
})

test('traceroute sans hôte : la route vers l’appareil qui envoie la commande', async (t) => {
  const { command, agent } = await scene(t)
  assert.equal((await command('traceroute', {})).status, 202)
  const received = await until(() => agent.inbox[0])
  assert.deepEqual(signedIn(received).parameters, {})
  assert.match(received.sender, /^(127\.0\.0\.1|::1)$/)
})

test('drop_file : l’agent reçoit le fichier, le serveur ne garde que sa taille', async (t) => {
  const { command, agent } = await scene(t)
  const data = Buffer.alloc(3 * 1024 * 1024, 7).toString('base64') // plus gros que l'ancienne limite de 16 Ko
  const response = await command('drop_file', { name: 'photo.jpg', data })
  assert.equal(response.status, 202)
  const created = response.body
  assert.deepEqual(created.parameters, { name: 'photo.jpg', data: '3.0 MB' })
  const received = await until(() => agent.inbox[0])
  assert.equal(signedIn(received).parameters.data, data)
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
  assert.equal((await api('/commands?agent_id=nope&cmd_id=ping', { token: app.token })).body.error.code, 'AGENT_NOT_FOUND')
})

test('débit : une rafale de commandes est freinée, par application', async (t) => {
  const { command, pair, hack, agent, agentId } = await scene(t)
  const sent = await Promise.all(Array.from({ length: 100 }, () => command('ping')))
  const refused = sent.filter(({ status }) => status === 429)
  assert.ok(refused.length >= 20 && refused.length <= 40, `${refused.length} refus`)
  assert.equal(refused[0].body.error.code, 'TOO_MANY_COMMANDS')
  const other = await pair('application')
  await hack(other, agentId)
  assert.equal((await command('ping', {}, other)).status, 202)
  await until(() => agent.inbox.length === 101 - refused.length)
})

test('mémoire : au-delà de la place prévue, les fichiers les plus anciens partent', async (t) => {
  const { command, agent, read } = await scene(t, { volatileBytesMax: 2500 })
  const ids = []
  for (let i = 0; i < 3; i++) {
    const id = (await command('file_get', { path: `${i}.bin` })).body.request_id
    agent.send({ type: 'result', request_id: id, status: 'done', result: { name: `${i}.bin`, data: Buffer.alloc(1000).toString('base64') } })
    await until(async () => (await read(id)).status === 'done')
    ids.push(id)
  }
  assert.deepEqual(await Promise.all(ids.map(async (id) => (await read(id)).result_expired)), [true, false, false])
})

test('shell : ni la ligne ni la sortie ne sont écrites en base', async (t) => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-test-'))
  const { command, agentDevice, connect, read } = await scene(t, { dbPath: path.join(folder, 'nexus.db'), backupKeep: 0 })
  // Après scene() : le serveur s'arrête d'abord, Windows refuse d'effacer une base ouverte
  t.after(() => fs.rmSync(folder, { recursive: true, force: true }))
  const agent = await connect(agentDevice.token, { hello: { commands: ['trust_phone', 'shell'] } })
  const sent = await until(async () => {
    const { status, body } = await command('shell', { command: 'echo MOT-DE-PASSE', cwd: 'C:\\DOSSIER-PRIVE' })
    return status === 202 && body
  })
  assert.equal(signedIn(await until(() => agent.inbox.at(-1))).parameters.command, 'echo MOT-DE-PASSE')
  agent.send({ type: 'result', request_id: sent.request_id, status: 'done', result: { exit_code: 0, stdout: 'SORTIE-PRIVEE', stderr: '' } })
  const done = await until(async () => { const c = await read(sent.request_id); return c.status === 'done' && c })
  assert.equal(done.result.stdout, 'SORTIE-PRIVEE')
  assert.deepEqual(done.parameters, { command: '17 characters', cwd: '16 characters' })
  const written = fs.readdirSync(folder).map((file) => fs.readFileSync(path.join(folder, file), 'latin1')).join('')
  assert.ok(written.includes(sent.request_id))
  for (const secret of ['MOT-DE-PASSE', 'DOSSIER-PRIVE', 'SORTIE-PRIVEE']) assert.ok(!written.includes(secret), secret)
})

test('LOGS : ni les relectures automatiques, ni les répétitions d’une page en direct', async (t) => {
  const { api, app, command, connect, agentDevice, status } = await scene(t)
  await connect(agentDevice.token, { hello: { commands: ['trust_phone', 'ping', 'now_playing', 'live_stats', 'process_list', 'app_list'] } })
  await until(async () => (await status()) === 'online' && (await command('now_playing')).status === 202)
  for (const id of ['ping', 'ping', 'process_list', 'process_list', 'live_stats', 'app_list', 'process_list', 'ping']) assert.equal((await command(id)).status, 202)
  const { body } = await api('/commands', { token: app.token })
  assert.deepEqual(body.commands.map((c) => c.cmd_id), ['ping', 'process_list', 'ping', 'ping'])
  const of = async (id) => (await api(`/commands?agent_id=${id}`, { token: app.token })).body.commands.length
  assert.deepEqual([await of(agentDevice.device_id), await of('nope')], [4, 0])
})
