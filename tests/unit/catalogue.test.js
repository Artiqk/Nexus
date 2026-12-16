const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const test = require('node:test')
const catalogue = require('../../src/catalogue')

const ICONS = path.join(__dirname, '..', '..', 'public', 'icons')
const agent = { hostname: null, os: null, agent_version: null, commands: [], apps: [{ id: 'firefox', name: 'Firefox' }] }
const check = (cmdId, parameters) => catalogue.checkParameters(catalogue.get(cmdId), parameters, agent)
const refused = { code: 'INVALID_PARAMETER' }

test('chaque commande a un identifiant unique, une catégorie connue et une icône qui existe', () => {
  const ids = catalogue.commands.map((command) => command.cmd_id)
  assert.equal(new Set(ids).size, ids.length)
  const categories = new Set(catalogue.categories.map((category) => category.id))
  for (const { cmd_id, category } of catalogue.commands) assert.ok(categories.has(category), cmd_id)
  for (const { icon } of [...catalogue.commands, ...catalogue.categories]) {
    assert.ok(fs.existsSync(path.join(ICONS, `${icon}.png`)), icon)
  }
})

test('adresses : acceptées si elles ressemblent à une adresse, refusées si elles cachent une option ou une commande', () => {
  for (const host of ['1.1.1.1', 'exemple.fr', '::1', 'pc-salon', ' 1.1.1.1 ']) assert.equal(check('ping', { host }).host, host.trim())
  for (const host of ['-n', '1.1.1.1 & calc', '$(id)', 'a b', 'é.fr', 'a'.repeat(254), 42, ['1.1.1.1']]) {
    assert.throws(() => check('ping', { host }), refused, String(host))
  }
})

test('paramètres : facultatif absent, obligatoire absent, en trop, trop long', () => {
  assert.deepEqual(check('ping', {}), {})
  assert.deepEqual(check('ping', { host: '  ' }), {})
  assert.throws(() => check('traceroute', {}), refused) // aucune adresse d'expéditeur connue
  assert.deepEqual(catalogue.checkParameters(catalogue.get('traceroute'), {}, agent, '192.168.1.52'), { host: '192.168.1.52' })
  assert.deepEqual(catalogue.checkParameters(catalogue.get('traceroute'), { host: '1.1.1.1' }, agent, '192.168.1.52'), { host: '1.1.1.1' })
  assert.throws(() => check('lock', { force: 'oui' }), refused)
  assert.throws(() => check('message_box', { text: 'a'.repeat(501) }), refused)
  for (const input of [null, [], 'texte']) assert.throws(() => check('ping', input), refused)
})

test('application : seulement celles que l’agent a déclarées', () => {
  assert.deepEqual(check('launch_app', { app_id: 'firefox' }), { app_id: 'firefox' })
  assert.throws(() => check('launch_app', { app_id: 'C:\\Windows\\cmd.exe' }), refused)
})
