const assert = require('node:assert/strict')
const crypto = require('node:crypto')
const test = require('node:test')
const { startFakeAgent } = require('../../simulator/lib/fake-agent')
const { lineKeys, transcript, seal, open, createKeys, spki } = require('../../simulator/lib/fake-cipher')
const { setup, until } = require('../helpers/scene')
const { signCommand } = require('../../simulator/lib/phone-key')

test('cipher : les deux côtés se comprennent, le serveur ne garde que des longueurs', async (t) => {
  const { api, apiUrl, pair, hack } = await setup(t)
  const pc = await pair('agent', 'PC')
  const app = await pair('application', 'Téléphone')
  const agent = startFakeAgent({ url: apiUrl, token: pc.token })
  t.after(() => agent.stop())
  await until(async () => (await api(`/agents/${pc.device_id}`, { token: app.token })).body.status === 'online')
  await hack(app, pc.device_id)
  const run = async (cmd_id, parameters) => {
    const signed = signCommand(app.private_key, { agent_id: pc.device_id, cmd_id, parameters })
    const { status, body } = await api('/commands', { method: 'POST', token: app.token, body: signed })
    assert.equal(status, 202, JSON.stringify(body))
    const done = await until(async () => {
      const { body: command } = await api(`/commands/${body.request_id}`, { token: app.token })
      return ['done', 'failed'].includes(command.status) && command
    })
    return { ...done, phone: signed.key }
  }
  await run('trust_phone', { name: 'Téléphone' })

  const mine = createKeys()
  const offer = spki(mine.publicKey)
  const { result, phone } = await run('cipher', { offer })
  const text = transcript({ agentId: pc.device_id, phone, offer, ...result })
  assert.ok(crypto.verify('sha256', Buffer.from(text), { key: Buffer.from(result.key, 'base64'), format: 'der', type: 'spki' }, Buffer.from(result.signature, 'base64')))

  const keys = lineKeys(mine.privateKey, result.ephemeral, text)
  const { chat } = result
  const sealed = seal(keys.phone, 1, 'Knock knock.')
  const sent = await run('cipher_send', { chat, n: '1', sealed })
  assert.equal(sent.parameters.sealed, `${sealed.length} characters`)
  await run('cipher_send', { chat, n: '1', sealed }) // Renvoyé après une coupure : une seule réponse
  const { result: { messages, closed } } = await run('cipher_wait', { chat, after: '0' })
  assert.equal(closed, false)
  assert.deepEqual(messages.map(({ n, sealed: answer }) => open(keys.pc, n, answer)), ['You said: Knock knock.'])

  assert.equal((await run('cipher_close', { chat })).status, 'done')
  assert.equal((await run('cipher_wait', { chat, after: '1' })).error.code, 'CHAT_CLOSED')
  // LOGS : une seule ligne pour toute la discussion
  const { body } = await api('/commands', { token: app.token })
  assert.deepEqual(body.commands.map((command) => command.cmd_id), ['cipher'])
})
