const { test } = require('node:test')
const assert = require('node:assert/strict')
const { scene } = require('../helpers/scene')

const MOVIE = {
  name: 'Movie',
  steps: [{ cmd_id: 'volume_set', parameters: { level: '30' } }, { cmd_id: 'launch_app', parameters: { app_id: 'firefox' }, note: 'Firefox' }],
}

test('une routine se crée, se lit, se modifie et se supprime', async (t) => {
  const s = await scene(t)
  const create = await s.api('/routines', { method: 'POST', token: s.app.token, body: { agent_id: s.agentId, ...MOVIE } })
  assert.equal(create.status, 201)
  assert.equal(create.body.name, 'Movie')
  assert.equal(create.body.held, false)
  assert.equal(create.body.stop_on_failure, true)
  assert.equal(create.body.wait_between, false)
  assert.equal(create.body.steps[1].note, 'Firefox')

  const list = await s.api(`/routines?agent_id=${s.agentId}`, { token: s.app.token })
  assert.deepEqual(list.body.routines.map((r) => r.name), ['Movie'])

  // Une étape tenue rend toute la routine tenue
  const leaving = { name: 'Leaving', wait_between: true, steps: [...MOVIE.steps, { cmd_id: 'shutdown', parameters: {} }] }
  const update = await s.api(`/routines/${create.body.id}`, { method: 'PUT', token: s.app.token, body: leaving })
  assert.equal(update.status, 200)
  assert.equal(update.body.held, true)
  assert.equal(update.body.wait_between, true)
  assert.equal(update.body.steps.length, 3)

  assert.equal((await s.api(`/routines/${create.body.id}`, { method: 'DELETE', token: s.app.token })).status, 204)
  assert.equal((await s.api(`/routines/${create.body.id}`, { token: s.app.token })).body.error.code, 'ROUTINE_NOT_FOUND')
})

test('une routine refuse les étapes qui ont une page de résultat ou des paramètres faux', async (t) => {
  const s = await scene(t)
  const post = (body) => s.api('/routines', { method: 'POST', token: s.app.token, body: { agent_id: s.agentId, name: 'X', ...body } })

  assert.equal((await post({ steps: [{ cmd_id: 'ping', parameters: {} }] })).body.error.code, 'INVALID_PARAMETER')
  assert.equal((await post({ steps: [{ cmd_id: 'volume_set', parameters: { level: '300' } }] })).body.error.code, 'INVALID_PARAMETER')
  assert.equal((await post({ steps: [{ cmd_id: 'launch_app', parameters: { app_id: 'nope' } }] })).body.error.code, 'INVALID_PARAMETER')
  assert.equal((await post({ steps: [{ cmd_id: 'nothing' }] })).body.error.code, 'UNKNOWN_COMMAND')
  assert.equal((await post({ steps: [{ cmd_id: 'lock' }] })).body.error.code, 'COMMAND_NOT_ALLOWED') // l'agent du test ne l'accepte pas
  assert.equal((await post({ steps: [] })).body.error.code, 'INVALID_PARAMETER')
  assert.equal((await post({ name: '', steps: MOVIE.steps })).body.error.code, 'INVALID_NAME')
  assert.equal((await s.api('/routines', { method: 'POST', token: s.app.token, body: { agent_id: 'AGENT-404', ...MOVIE } })).body.error.code, 'AGENT_NOT_FOUND')
})

test('les routines demandent un jeton d’application', async (t) => {
  const s = await scene(t)
  assert.equal((await s.api(`/routines?agent_id=${s.agentId}`)).status, 401)
  assert.equal((await s.api(`/routines?agent_id=${s.agentId}`, { token: s.agentDevice.token })).status, 403)
})
