/** Les gros fichiers passent du PC au téléphone sans être gardés par le serveur. */
const assert = require('node:assert/strict')
const crypto = require('node:crypto')
const http = require('node:http')
const { once } = require('node:events')
const test = require('node:test')
const { scene, until, pause } = require('../helpers/scene')

const MB = 1024 * 1024
const CONTENT = crypto.randomBytes(3 * MB)

/** Un fichier annoncé par l'agent, et de quoi le demander puis l'envoyer. */
async function offered(t, overrides, content = CONTENT) {
  const s = await scene(t, overrides)
  const id = (await s.command('file_get', { path: 'Videos/film.mkv' })).body.request_id
  assert.equal((await until(() => s.agent.inbox.find((m) => m.type === 'command'))).stream, true)
  s.agent.send({ type: 'result', request_id: id, status: 'done', result: { name: 'film.mkv', size: content.length, mime: 'video/x-matroska', stream: true } })
  const done = await until(async () => { const c = await s.read(id); return c.status === 'done' && c })

  const download = (headers = {}, token = s.app.token) => fetch(`${s.apiUrl}/api/v1/commands/${id}/file`, { headers: { authorization: `Bearer ${token}`, ...headers } })
  const asked = (n = 0) => until(() => s.agent.inbox.filter((m) => m.type === 'upload')[n])
  const upload = (ask, body = content.subarray(ask.offset), token = s.agentDevice.token) => fetch(`${s.apiUrl}/api/v1/uploads/${ask.transfer_id}`, { method: 'PUT', headers: { authorization: `Bearer ${token}`, 'content-type': 'application/octet-stream' }, body })
  /** Envoie le début, sans finir. */
  const start = async (ask, bytes) => {
    const req = http.request(`${s.apiUrl}/api/v1/uploads/${ask.transfer_id}`, { method: 'PUT', headers: { authorization: `Bearer ${s.agentDevice.token}`, 'content-length': content.length - ask.offset } })
    req.on('error', () => {})
    req.gone = new Promise((resolve) => req.on('close', resolve))
    req.write(content.subarray(ask.offset, ask.offset + bytes))
    return req
  }
  // Refusé, un envoi est coupé sans lire son corps : sous Windows, l'agent peut perdre la réponse.
  // Sans corps, elle arrive toujours, et le droit d'envoyer est vérifié avant la taille.
  const refused = async (ask, token) => (await upload(ask, Buffer.alloc(0), token)).status
  return { ...s, id, done, download, asked, upload, refused, start }
}

test('gros fichier : décrit en JSON, servi en octets, et l’agent sait quand tout est passé', async (t) => {
  const { done, id, download, asked, upload, refused } = await offered(t)
  assert.deepEqual(done.result, { name: 'film.mkv', size: CONTENT.length, mime: 'video/x-matroska', download: true })
  const waiting = download()
  const ask = await asked()
  assert.deepEqual([ask.request_id, ask.offset], [id, 0])
  const sent = upload(ask)
  const response = await waiting
  assert.equal(response.status, 200)
  assert.equal(Number(response.headers.get('content-length')), CONTENT.length)
  assert.equal(response.headers.get('accept-ranges'), 'bytes')
  assert.ok(Buffer.from(await response.arrayBuffer()).equals(CONTENT))
  assert.equal((await sent).status, 204)
  assert.equal(await refused(ask), 404) // une demande ne sert qu'une fois
})

test('gros fichier : reprend où il en était, sauf si le téléphone parle d’un autre fichier', async (t) => {
  const { id, download, asked, upload } = await offered(t)
  const resumed = download({ range: 'bytes=1000000-', 'if-range': `"${id}"` })
  const ask = await asked()
  assert.equal(ask.offset, 1_000_000)
  upload(ask)
  const response = await resumed
  assert.equal(response.status, 206)
  assert.equal(response.headers.get('content-range'), `bytes 1000000-${CONTENT.length - 1}/${CONTENT.length}`)
  assert.ok(Buffer.from(await response.arrayBuffer()).equals(CONTENT.subarray(1_000_000)))

  const other = download({ range: 'bytes=1000000-', 'if-range': '"autre"' })
  upload(await asked(1))
  assert.equal((await other).status, 200)
  assert.equal((await (await other).arrayBuffer()).byteLength, CONTENT.length)
})

test('gros fichier : fichier vide', async (t) => {
  const { download, asked, upload } = await offered(t, {}, Buffer.alloc(0))
  const waiting = download()
  assert.equal((await upload(await asked(), Buffer.alloc(0))).status, 204)
  assert.equal((await (await waiting).arrayBuffer()).byteLength, 0)
})

test('gros fichier : le PC coupé en route coupe le téléphone, jamais un fichier tronqué pris pour complet', async (t) => {
  const { download, asked, start } = await offered(t)
  const waiting = download()
  const req = await start(await asked(), MB)
  const response = await waiting
  setTimeout(() => req.destroy(), 50)
  await assert.rejects(response.arrayBuffer())
})

test('gros fichier : le téléphone parti, le PC arrête d’envoyer', async (t) => {
  const { apiUrl, app, id, asked, start } = await offered(t)
  const phone = http.get(`${apiUrl}/api/v1/commands/${id}/file`, { headers: { authorization: `Bearer ${app.token}` } })
  phone.on('error', () => {})
  const req = await start(await asked(), MB)
  const [response] = await once(phone, 'response')
  response.on('error', () => {})
  phone.destroy()
  await req.gone
})

test('gros fichier : sans un octet de plus, tout est coupé', async (t) => {
  const { download, asked, start } = await offered(t, { transferStallMax: 100 })
  const waiting = download()
  const req = await start(await asked(), MB)
  await assert.rejects((await waiting).arrayBuffer())
  await req.gone
})

test('gros fichier : refus de l’agent, taille fausse, silence et PC absent', async (t) => {
  const { agent, download, asked, upload } = await offered(t, { transferArrivalMax: 300 })
  const code = async (waiting) => { const r = await waiting; return [r.status, (await r.json()).error.code] }

  const refused = download()
  agent.send({ type: 'upload_failed', transfer_id: (await asked()).transfer_id, message: 'film.mkv has changed.' })
  assert.deepEqual((await (await refused).json()).error, { code: 'FILE_NOT_AVAILABLE', message: 'film.mkv has changed.' })

  const wrong = download()
  assert.equal((await upload(await asked(1), Buffer.alloc(10))).status, 404)
  assert.deepEqual(await code(wrong), [404, 'FILE_NOT_AVAILABLE'])
  assert.deepEqual(await code(download()), [404, 'FILE_NOT_AVAILABLE'])
})

test('gros fichier : un PC qui se reconnecte est redemandé', async (t) => {
  const { agent, agentDevice, connect, download, upload } = await offered(t)
  agent.ws.terminate()
  await pause()
  const waiting = download()
  await pause()
  const back = await connect(agentDevice.token)
  upload(await until(() => back.inbox.find((m) => m.type === 'upload')))
  assert.equal((await (await waiting).arrayBuffer()).byteLength, CONTENT.length)
})

test('gros fichier : ni un autre PC, ni un téléphone ne peuvent l’envoyer, ni un autre téléphone le lire', async (t) => {
  const { app, pair, download, asked, upload, refused } = await offered(t)
  const waiting = download()
  const ask = await asked()
  assert.equal(await refused(ask, (await pair('agent', 'Autre')).token), 404)
  assert.equal(await refused(ask, app.token), 403)
  assert.equal((await download({}, (await pair('application', 'Autre')).token)).status, 404)
  const sent = upload(ask)
  assert.equal((await (await waiting).arrayBuffer()).byteLength, CONTENT.length)
  assert.equal((await sent).status, 204)
})

test('gros fichier : révoquer le téléphone coupe l’envoi en cours', async (t) => {
  const { admin, app, download, asked, start } = await offered(t)
  const waiting = download()
  const req = await start(await asked(), MB)
  const response = await waiting
  await admin(`/devices/${app.device_id}/revoke`, { method: 'POST' })
  await assert.rejects(response.arrayBuffer())
  await req.gone
})

test('gros fichier : reprendre remplace l’ancienne connexion', async (t) => {
  const { download, asked, start, upload } = await offered(t)
  const first = download()
  await start(await asked(), MB)
  const old = (await first).arrayBuffer()
  const second = download()
  await assert.rejects(old)
  upload(await asked(1))
  assert.equal((await (await second).arrayBuffer()).byteLength, CONTENT.length)
})
