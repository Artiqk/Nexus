const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { setup } = require('../helpers/scene')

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
