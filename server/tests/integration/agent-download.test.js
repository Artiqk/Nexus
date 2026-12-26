const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { setup } = require('../helpers/scene')

/** Lit la fin ajoutée par le serveur, comme le fait l'agent (Embedded.cs). */
function readTrailer(bytes) {
  assert.equal(bytes.subarray(-8).toString('ascii'), 'NEXUSCFG')
  const length = bytes.readUInt32LE(bytes.length - 12)
  return { exe: bytes.subarray(0, bytes.length - 12 - length), settings: JSON.parse(bytes.subarray(bytes.length - 12 - length, bytes.length - 12).toString('utf8')) }
}

function fakeExe(t) {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-agent-'))
  t.after(() => fs.rmSync(folder, { recursive: true, force: true }))
  const file = path.join(folder, 'NexusAgent.exe')
  fs.writeFileSync(file, Buffer.from('MZ fake agent'))
  return file
}

test('agent : téléchargé avec l’adresse publique, et le code s’il est donné', async (t) => {
  const { adminUrl } = await setup(t, { agentExe: fakeExe(t), publicUrl: 'https://nexus.example.com' })

  const plain = await fetch(`${adminUrl}/api/agent/download`)
  assert.equal(plain.status, 200)
  assert.match(plain.headers.get('content-disposition') ?? '', /NexusAgent\.exe/)
  const first = readTrailer(Buffer.from(await plain.arrayBuffer()))
  assert.equal(first.exe.toString(), 'MZ fake agent')
  assert.deepEqual(first.settings, { server: 'https://nexus.example.com' })

  const withCode = await fetch(`${adminUrl}/api/agent/download?code=k7qf-2m9x`)
  assert.deepEqual(readTrailer(Buffer.from(await withCode.arrayBuffer())).settings, { server: 'https://nexus.example.com', code: 'K7QF-2M9X' })

  assert.equal((await fetch(`${adminUrl}/api/agent/download?code=nope`)).status, 400)
})

test('app iPhone : servie telle quelle au tableau de bord seulement, 404 tant qu’elle n’est pas là', async (t) => {
  const agentExe = fakeExe(t)
  const { adminUrl, apiUrl } = await setup(t, { agentExe })
  assert.equal((await fetch(`${adminUrl}/api/agent/ios-app`)).status, 404)

  fs.writeFileSync(path.join(path.dirname(agentExe), 'Nexus.ipa'), 'PK fake app')
  const response = await fetch(`${adminUrl}/api/agent/ios-app`)
  assert.equal(response.status, 200)
  assert.match(response.headers.get('content-disposition') ?? '', /Nexus\.ipa/)
  assert.equal(await response.text(), 'PK fake app')
  assert.notEqual((await fetch(`${apiUrl}/api/agent/ios-app`)).status, 200)
})

test('agent : 404 tant que l’exécutable n’est pas déposé', async (t) => {
  const { adminUrl } = await setup(t, { agentExe: path.join(os.tmpdir(), 'absent', 'NexusAgent.exe') })
  const response = await fetch(`${adminUrl}/api/agent/download`)
  assert.equal(response.status, 404)
  assert.equal((await response.json()).error.code, 'NOT_FOUND')
})
