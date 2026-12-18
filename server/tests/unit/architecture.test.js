/**
 * Fait respecter l'organisation décrite dans docs/ARCHITECTURE.md : quel dossier a le
 * droit d'utiliser quel autre. Si ce test échoue, le code est probablement au mauvais
 * endroit. Si la règle doit vraiment changer, la modifier ici et dans la documentation.
 */
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const test = require('node:test')

const ROOT = path.join(__dirname, '..', '..')

// Pour chaque dossier de src/ : les autres dossiers qu'il peut importer.
// Les fichiers à la racine de src/ assemblent le tout et ne sont pas limités.
const SERVER = {
  shared: [],
  database: [],
  catalogue: ['shared'],
  services: ['catalogue', 'shared'],
  websocket: ['shared'],
  http: ['catalogue', 'shared'],
}

// Un module externe et le seul dossier qui a le droit de l'utiliser.
const RESERVED = { 'node:sqlite': 'database', express: 'http', ws: 'websocket' }

const FRONT = { core: [], components: ['core'], views: ['components', 'core'] }

/** Les imports d'un fichier, sans ceux des commentaires de types. */
function importsOf(file) {
  const code = fs.readFileSync(file, 'utf8').replace(/\/\*[\s\S]*?\*\//g, '')
  return [...code.matchAll(/(?:require\(|from |^import )'([^']+)'/gm)].map((match) => match[1])
}

function check(root, rules) {
  const folders = fs.readdirSync(root, { withFileTypes: true }).filter((entry) => entry.isDirectory()).map((entry) => entry.name)
  assert.deepEqual(folders.sort(), Object.keys(rules).sort(), 'chaque dossier doit avoir sa règle')

  for (const folder of folders) {
    for (const name of fs.readdirSync(path.join(root, folder), { recursive: true }).filter((item) => item.endsWith('.js'))) {
      const file = path.join(root, folder, name)
      for (const target of importsOf(file)) {
        const label = `${path.relative(ROOT, file)} importe ${target}`
        if (target.startsWith('.')) {
          const [destination] = path.relative(root, path.resolve(path.dirname(file), target)).split(path.sep)
          const allowed = destination === folder || destination === '..' || rules[folder].includes(destination)
          assert.ok(allowed, `${label}, ce que le dossier ${folder}/ n’a pas le droit de faire`)
        } else if (RESERVED[target]) {
          assert.equal(folder, RESERVED[target], `${label}, réservé à ${RESERVED[target]}/`)
        }
      }
    }
  }
}

test('serveur : chaque dossier de src/ ne dépend que de ceux autorisés', () => check(path.join(ROOT, 'src'), SERVER))
test('tableau de bord : chaque dossier de public/js/ ne dépend que de ceux autorisés', () => check(path.join(ROOT, 'public', 'js'), FRONT))
