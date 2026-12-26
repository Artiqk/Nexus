const assert = require('node:assert/strict')
const dgram = require('node:dgram')
const { once } = require('node:events')
const test = require('node:test')
const { createDiscovery } = require('../../src/services/discovery')
const { isLocalAddress } = require('../../src/shared/address')

test('détection : le serveur répond à la bonne question, et à elle seule', async (t) => {
  const warnings = []
  const journal = { warning: (text) => warnings.push(text) }
  const discovery = createDiscovery({ journal, answer: () => ({ url: null, port: 3000 }) })
  const port = await discovery.start(0, '127.0.0.1')
  const phone = dgram.createSocket('udp4')
  t.after(() => { phone.close(); discovery.stop() })
  const answers = []
  phone.on('message', (data) => answers.push(JSON.parse(data)))
  // Une machine de test chargée peut mettre plus de 150 ms à répondre : on attend la réponse elle-même.
  const answered = once(phone, 'message', { signal: AbortSignal.timeout(5000) })
  phone.send('bonjour', port, '127.0.0.1')
  phone.send('NEXUS?1', port, '127.0.0.1')
  await answered
  // Puis on laisse à une réponse de trop le temps d'arriver.
  await new Promise((resolve) => setTimeout(resolve, 150))
  assert.equal(answers.length, 1)
  assert.equal(answers[0].nexus, 1)
  assert.equal(answers[0].port, 3000)

  // Port déjà pris : le serveur continue sans détection
  assert.equal(await createDiscovery({ journal, answer: () => ({ url: null, port: 3000 }) }).start(port, '127.0.0.1'), null)
  assert.equal(warnings.length, 1)
})

test('détection : seules les adresses privées sont servies', () => {
  for (const ip of ['127.0.0.1', '10.1.2.3', '172.16.0.1', '172.31.9.9', '192.168.1.5']) assert.ok(isLocalAddress(ip), ip)
  for (const ip of ['172.32.0.1', '172.15.0.1', '192.169.1.1', '8.8.8.8', '100.64.0.1']) assert.ok(!isLocalAddress(ip), ip)
})
