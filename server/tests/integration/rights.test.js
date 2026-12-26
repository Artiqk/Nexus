/** Droits : ce qu'un téléphone voit et peut faire, PC par PC. */
const assert = require('node:assert/strict')
const test = require('node:test')
const catalogue = require('../../src/catalogue')
const { scene, until, pause } = require('../helpers/scene')

/** Le décor habituel, plus un ami sans aucun droit. */
async function withFriend(t) {
  const s = await scene(t)
  const friend = await s.pair('application', 'Ami', { allPcs: false })
  const allow = (commands, agentId = s.agentId) => s.admin(`/devices/${friend.device_id}/rights/${agentId}`, { method: 'PUT', body: { commands } })
  const get = (route) => s.api(route, { token: friend.token })
  return { ...s, friend, allow, get }
}
const code = ({ status, body }) => [status, body.error?.code]
const HIDDEN = [404, 'AGENT_NOT_FOUND']

test('droits : un nouveau téléphone ne voit aucun PC, et ne peut rien demander', async (t) => {
  const { api, friend, agentId, agent, command, get } = await withFriend(t)
  assert.deepEqual((await get('/agents')).body.agents, [])
  assert.deepEqual(code(await get(`/agents/${agentId}`)), HIDDEN)
  assert.deepEqual(code(await get(`/routines?agent_id=${agentId}`)), HIDDEN)
  assert.deepEqual(code(await get(`/commands?agent_id=${agentId}&cmd_id=ping`)), HIDDEN)
  for (const [route, method] of [['/unlock/challenge', 'POST'], ['/unlock', 'POST'], ['/unlock/lock', 'PUT']]) {
    assert.deepEqual(code(await api(route, { method, token: friend.token, body: { agent_id: agentId, on: true } })), HIDDEN, route)
  }
  for (const id of ['ping', 'trust_phone']) assert.deepEqual(code(await command(id, {}, friend)), HIDDEN, id)
  await pause()
  assert.deepEqual(agent.inbox, [])
})

test('droits : seules les commandes accordées, avec celles qui les servent', async (t) => {
  const { friend, agentId, allow, get, hack, command } = await withFriend(t)
  assert.equal((await allow(['ping', 'volume_set'])).status, 200)
  const [seen] = (await get('/agents')).body.agents
  assert.deepEqual(seen.commands, ['trust_phone', 'ping', 'volume_set'])
  assert.deepEqual([seen.apps, seen.update], [[], null])
  await hack(friend, agentId)
  assert.equal((await command('ping', {}, friend)).status, 202)
  assert.equal((await command('trust_phone', {}, friend)).status, 202)
  for (const id of ['screenshot', 'shutdown', 'file_get', 'inconnue']) assert.deepEqual(code(await command(id, {}, friend)), [409, 'COMMAND_NOT_ALLOWED'], id)

  await allow('all')
  assert.equal((await command('screenshot', {}, friend)).status, 202)
  assert.deepEqual((await get('/agents')).body.agents[0].apps, [{ id: 'firefox', name: 'Firefox' }])
})

test('droits : retirés, ils ferment aussi ce qui était déjà envoyé', async (t) => {
  const { friend, agentId, agent, allow, get, hack, command } = await withFriend(t)
  await allow(['ping', 'screenshot'])
  await hack(friend, agentId)
  const { body: { request_id: id } } = await command('screenshot', {}, friend)
  await until(() => agent.inbox.length)
  agent.send({ type: 'result', request_id: id, status: 'done', result: { data: 'secret' } })
  await until(async () => (await get(`/commands/${id}`)).body.status === 'done')
  await allow(['ping'])
  assert.deepEqual(code(await get(`/commands/${id}`)), [409, 'COMMAND_NOT_ALLOWED'])
  assert.deepEqual(code(await get(`/commands?agent_id=${agentId}&cmd_id=screenshot`)), [409, 'COMMAND_NOT_ALLOWED'])
  assert.equal((await get('/commands')).body.commands.length, 1)
  await allow([])
  assert.deepEqual((await get('/commands')).body.commands, [])
  assert.deepEqual((await get('/agents')).body.agents, [])
})

test('droits : un fichier en route est coupé, sauf si le droit reste', async (t) => {
  const { apiUrl, friend, agentId, agent, agentDevice, allow, hack, command, get } = await withFriend(t)
  await allow(['drop_file', 'file_list', 'ping'])
  await hack(friend, agentId)
  const { body: { request_id: id } } = await command('file_get', { path: 'a.zip' }, friend)
  await until(() => agent.inbox.some((message) => message.type === 'command'))
  agent.send({ type: 'result', request_id: id, status: 'done', result: { name: 'a.zip', size: 1000, stream: true } })
  await until(async () => (await get(`/commands/${id}`)).body.status === 'done')
  const response = fetch(`${apiUrl}/api/v1/commands/${id}/file`, { headers: { authorization: `Bearer ${friend.token}` } })
  const upload = await until(() => agent.inbox.find((message) => message.type === 'upload'))
  let feed
  const body = new ReadableStream({ start(controller) { feed = controller; feed.enqueue(Buffer.alloc(10)) } })
  fetch(`${apiUrl}/api/v1/uploads/${upload.transfer_id}`, {
    method: 'PUT', duplex: 'half', body, headers: { authorization: `Bearer ${agentDevice.token}`, 'content-length': '1000' },
  }).catch(() => {})
  const reader = (await response).body.getReader()
  assert.equal((await reader.read()).value.length, 10)
  await allow(['drop_file', 'file_list']) // ping retiré : le fichier continue
  feed.enqueue(Buffer.alloc(10))
  assert.equal((await reader.read()).value.length, 10)
  await allow(['ping'])
  await assert.rejects(reader.read())
})

test('droits : une routine n’apparaît que si chaque étape est permise', async (t) => {
  const { api, app, friend, agentId, allow, get, hack } = await withFriend(t)
  const step = (cmd_id, parameters = {}) => ({ cmd_id, parameters })
  const create = (phone, name, steps) => api('/routines', { method: 'POST', token: phone.token, body: { agent_id: agentId, name, steps } })
  const quiet = (await create(app, 'Quiet', [step('volume_set', { level: '10' })])).body
  const leaving = (await create(app, 'Leaving', [step('volume_set', { level: '0' }), step('shutdown')])).body
  await allow(['volume_set'])
  await hack(friend, agentId)
  assert.deepEqual((await get(`/routines?agent_id=${agentId}`)).body.routines.map((routine) => routine.id), [quiet.id])
  for (const method of ['GET', 'PUT', 'DELETE']) {
    assert.deepEqual(code(await api(`/routines/${leaving.id}`, { method, token: friend.token, ...(method === 'PUT' && { body: {} }) })), [404, 'ROUTINE_NOT_FOUND'], method)
  }
  assert.deepEqual(code(await create(friend, 'Bad', [step('shutdown')])), [409, 'COMMAND_NOT_ALLOWED'])
  assert.deepEqual(code(await api(`/routines/${quiet.id}`, { method: 'PUT', token: friend.token, body: { name: 'Bad', steps: [step('shutdown')] } })), [409, 'COMMAND_NOT_ALLOWED'])
  assert.equal((await create(friend, 'Good', [step('volume_set', { level: '20' })])).status, 201)
})

test('droits : les alertes des autres PC ne passent pas, mais le curseur avance', async (t) => {
  const { friend, agent, app, api, allow, get, pair, connect } = await withFriend(t)
  const other = await pair('agent', 'PC ami')
  await allow(['ping'], other.device_id)
  const { cursor } = (await get('/alerts')).body
  const waiting = get(`/alerts?after=${cursor}&wait=5`)
  await pause()
  for (let i = 0; i < 3; i++) agent.send({ type: 'session_event', event: 'unlock', user: 'antoine' })
  await until(async () => (await api(`/alerts?after=${cursor}`, { token: app.token })).body.alerts.length === 3)
  const pc = await connect(other.token)
  const { body } = await waiting
  assert.deepEqual(body.alerts.map((alert) => [alert.kind, alert.agent_id]), [['online', other.device_id]])
  // Rien à entendre : le curseur passe quand même l'alerte
  agent.send({ type: 'session_event', event: 'lock', user: 'antoine' })
  await until(async () => (await get(`/alerts?after=${body.cursor}`)).body.cursor > body.cursor)
  await pair('application', 'Autre')
  assert.deepEqual((await get(`/alerts?after=${body.cursor}`)).body.alerts, [])
  pc.send({ type: 'session_event', event: 'lock' })
  await until(async () => (await get(`/alerts?after=${body.cursor}`)).body.alerts.length === 1)
  assert.ok(friend)
})

test('droits : réglages refusés s’ils sont faux, et réservés au tableau de bord', async (t) => {
  const { api, admin, friend, app, agentId, allow } = await withFriend(t)
  for (const commands of [undefined, null, 'none', ['inconnue'], ['file_get'], ['trust_phone'], [42]]) {
    assert.deepEqual(code(await allow(commands)), [400, 'INVALID_PARAMETER'], String(commands))
  }
  assert.deepEqual(code(await allow(['ping'], 'AGENT-999')), [404, 'DEVICE_NOT_FOUND'])
  assert.deepEqual(code(await admin(`/devices/${agentId}/all-pcs`, { method: 'PUT', body: { on: true } })), [404, 'DEVICE_NOT_FOUND'])
  assert.deepEqual(code(await admin(`/devices/${friend.device_id}/all-pcs`, { method: 'PUT', body: { on: 'yes' } })), [400, 'INVALID_PARAMETER'])
  assert.equal((await api(`/devices/${friend.device_id}/all-pcs`, { method: 'PUT', token: app.token, body: { on: true } })).status, 404)
  const { body } = await allow(['ping'])
  assert.deepEqual([body.all_pcs, body.rights], [false, { [agentId]: ['ping'] }])
})

test('catalogue : chaque commande cachée suit des commandes qui se cochent', () => {
  const grantable = catalogue.commands.filter((command) => command.rights.includes(command.cmd_id) && !command.planned).map((command) => command.cmd_id)
  for (const { cmd_id, rights, inside, planned } of catalogue.commands) {
    if (planned) continue
    if (cmd_id === 'trust_phone') assert.deepEqual(rights, [])
    else assert.ok(rights.length && rights.every((right) => grantable.includes(right)), cmd_id)
    if (inside) assert.ok(grantable.includes(inside), cmd_id)
  }
  // Une nouvelle commande cachée doit dire qui elle sert, ou être ajoutée ici : elle se cochera.
  const hidden = catalogue.commands.filter((command) => command.hidden && grantable.includes(command.cmd_id)).map((command) => command.cmd_id)
  assert.deepEqual(hidden, ['agent_update', 'cipher', 'drop_file'])
})
