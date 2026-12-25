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

test('volume : un entier de 0 à 100', () => {
  assert.deepEqual(check('volume_set', { level: '35' }), { level: '35' })
  for (const level of ['101', '-5', '3.5', 'fort', '1000']) assert.throws(() => check('volume_set', { level }), refused)
})

test('écrans : des numéros de 1 à 9 séparés par des virgules, sans doublon, ou rien', () => {
  assert.deepEqual(check('screenshot', {}), {})
  assert.deepEqual(check('screenshot', { screens: '1,2' }), { screens: '1,2' })
  assert.deepEqual(check('screenshot', { screens: '2' }), { screens: '2' })
  for (const screens of ['0', '1,1', '1,,2', '1;2', 'all', '10', '-1']) assert.throws(() => check('screenshot', { screens }), refused)
})

test('fichier : base64 seulement, 25 Mo au plus, jamais gardé', () => {
  const data = Buffer.from('bonjour le PC').toString('base64')
  assert.deepEqual(check('drop_file', { name: 'note.txt', data }), { name: 'note.txt', data })
  assert.throws(() => check('drop_file', { name: 'note.txt', data: 'pas du base64 !' }), refused)
  assert.throws(() => check('drop_file', { name: 'note.txt', data: 'A'.repeat(36_000_000) }), refused)
  const stored = catalogue.storedParameters(catalogue.get('drop_file'), { name: 'note.txt', data })
  assert.deepEqual(stored, { name: 'note.txt', data: '13 B' })
})

test('chemin : relatif au dossier de l’utilisateur, sans lecteur, sans retour en arrière', () => {
  assert.deepEqual(check('file_list', {}), {})
  for (const path of ['Documents', 'Downloads/NEXUS', 'Downloads\\NEXUS\\note.txt', 'Mes photos/été 2026', '.config/app', 'a..b']) {
    assert.deepEqual(check('file_list', { path }), { path })
  }
  for (const path of ['..', '../Public', 'Documents/../../Windows', 'Documents\\..', 'C:\\Windows', 'C:', '/etc', '\\\\serveur\\partage', 'a\u0000b', 'a?b', 'a'.repeat(1025)]) {
    assert.throws(() => check('file_list', { path }), refused, path)
  }
  assert.throws(() => check('file_get', {}), refused)
})

test('presse-papiers : le texte va à l’agent, l’historique ne garde que sa longueur', () => {
  const text = 'mot de passe du wifi : 1234'
  assert.deepEqual(check('clipboard_set', { text }), { text })
  assert.deepEqual(catalogue.storedParameters(catalogue.get('clipboard_set'), { text }), { text: `${text.length} characters` })
  assert.throws(() => check('clipboard_set', { text: 'a'.repeat(100_001) }), refused)
})

test('application : celles que l’agent a déclarées, du menu Démarrer, ou un nom de programme seul', () => {
  for (const app_id of ['firefox', 'start:0123456789abcdef', 'run:calc.exe', 'run:Notepad++.exe']) assert.deepEqual(check('launch_app', { app_id }), { app_id })
  for (const app_id of ['C:\\Windows\\cmd.exe', 'start:nope', 'calc.exe', 'run:calc', 'run:C:\\Windows\\cmd.exe', 'run:..\\a.exe', 'run:a/b.exe', 'run:calc.exe /x', 'run:LOGOFF~1.exe', 'run:-a.exe', 'run:a.bat', `run:${'a'.repeat(70)}.exe`]) {
    assert.throws(() => check('launch_app', { app_id }), refused, app_id)
  }
})

test('lien : seulement http et https, jamais un programme ni un fichier', () => {
  assert.deepEqual(check('open_url', { url: 'https://example.com/a?b=1' }), { url: 'https://example.com/a?b=1' })
  assert.deepEqual(check('open_url', { url: '  http://192.168.1.10:8080/  ' }), { url: 'http://192.168.1.10:8080/' })
  for (const url of ['file:///C:/Windows/System32/cmd.exe', 'javascript:alert(1)', 'ms-settings:privacy', 'example.com', 'https://exa mple.com', 'https://a.com/\u0007']) {
    assert.throws(() => check('open_url', { url }), refused, url)
  }
  assert.throws(() => check('open_url', { url: `https://a.com/${'x'.repeat(2048)}` }), refused)
})

test('minuterie : de 5 à 180 minutes par pas de 5, facultative', () => {
  assert.deepEqual(check('shutdown', {}), {})
  assert.deepEqual(check('sleep', { delay: '30' }), { delay: '30' })
  assert.deepEqual(check('restart', { delay: '180' }), { delay: '180' })
  for (const delay of ['0', '3', '7', '185', '-5', '1e2', '30.0', 'soon']) {
    assert.throws(() => check('shutdown', { delay }), refused, delay)
  }
  assert.deepEqual(check('timer_status', {}), {})
  assert.throws(() => check('timer_abort', { delay: '5' }), refused)
})

test('screamer : le visage est howler, smiler, ou absent', () => {
  assert.deepEqual(check('screamer', {}), {})
  for (const face of ['howler', 'smiler']) assert.deepEqual(check('screamer', { face }), { face })
  for (const face of ['clown', 'Smiler', '../smiler']) assert.throws(() => check('screamer', { face }), refused, face)
})

test('jammer : un mode connu, une durée de minuterie', () => {
  assert.deepEqual(check('jammer', {}), {})
  for (const mode of ['blackout', 'bsod', 'update', 'off']) assert.deepEqual(check('jammer', { mode }), { mode })
  assert.deepEqual(check('jammer', { mode: 'update', duration: '30' }), { mode: 'update', duration: '30' })
  for (const mode of ['on', 'BSOD', 'updates']) assert.throws(() => check('jammer', { mode }), refused, mode)
  assert.throws(() => check('jammer', { mode: 'bsod', duration: '3' }), refused)
})

test('sortie audio : seulement un identifiant de Windows', () => {
  const id = '{0.0.0.00000000}.{6b0f3c2e-1d4a-4c55-9a51-2f1e8c7d9a01}'
  assert.deepEqual(check('audio_output_set', { id }), { id })
  for (const bad of ['speakers', '{0.0.0.00000000}', `${id};calc`, '../x']) {
    assert.throws(() => check('audio_output_set', { id: bad }), refused, bad)
  }
})

test('fichiers : recherche, renommage et suppression restent dans le dossier de l\'utilisateur', () => {
  assert.deepEqual(check('file_search', { path: 'Documents', query: 'invoice' }), { path: 'Documents', query: 'invoice' })
  assert.throws(() => check('file_search', { path: 'Documents' }), refused)
  assert.deepEqual(check('file_rename', { path: 'Downloads\\a.zip', name: 'b.zip' }), { path: 'Downloads\\a.zip', name: 'b.zip' })
  for (const path of ['..\\Windows', 'C:\\Windows', '\\Windows']) {
    assert.throws(() => check('file_delete', { path }), refused, path)
    assert.throws(() => check('file_rename', { path, name: 'x' }), refused, path)
  }
  assert.deepEqual(check('drop_file', { name: 'a.txt', data: 'QQ==', path: 'Documents' }), { name: 'a.txt', data: 'QQ==', path: 'Documents' })
})
