/** Vérifie que docs/PROTOCOLE.md suit le code : c'est la référence pour l'agent et l'application. */
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const test = require('node:test')
const catalogue = require('../../src/catalogue')
const { HTTP_STATUS } = require('../../src/http/middleware/errors')

const root = path.join(__dirname, '..', '..')
const protocol = fs.readFileSync(path.join(root, 'docs', 'PROTOCOLE.md'), 'utf8')

/** Les lignes de tableau d'un titre, sous forme de cellules. */
function tableUnder(title) {
  const section = protocol.split(/^#+ /m).find((part) => part.startsWith(title))
  assert.ok(section, `la section « ${title} » a disparu`)
  return section.split('\n').filter((line) => line.startsWith('|')).slice(2).map((line) => line.split('|').slice(1, -1).map((cell) => cell.trim()))
}
const codesIn = (cell) => [...cell.matchAll(/`([^`]+)`/g)].map((match) => match[1])

test('chaque commande du catalogue est documentée, avec son délai', () => {
  const documented = new Map(tableUnder('4. Commandes').flatMap(([ids, , delay]) => codesIn(ids).map((id) => [id, delay])))
  assert.deepEqual([...documented.keys()].sort(), catalogue.commands.map((command) => command.cmd_id).sort())
  for (const { cmd_id, timeout, planned } of catalogue.commands) {
    if (!planned) assert.equal(documented.get(cmd_id), `${timeout / 1000} s`, cmd_id)
  }
})

test('chaque code d’erreur est documenté, avec son statut HTTP', () => {
  const documented = Object.fromEntries(tableUnder('Erreurs').flatMap(([status, codes]) => codesIn(codes).map((code) => [code, Number(status)])))
  assert.deepEqual(documented, HTTP_STATUS)
})

test('les fichiers cités dans la documentation existent', () => {
  for (const name of ['README.md', 'docs/ARCHITECTURE.md', 'docs/PROTOCOLE.md', 'docs/DEPLOIEMENT.md']) {
    const text = fs.readFileSync(path.join(root, name), 'utf8')
    for (const [, target] of text.matchAll(/`((?:src|public|simulator|tests|docs|\.github)\/[\w./-]*)`/g)) {
      assert.ok(fs.existsSync(path.join(root, target)), `${name} cite ${target}`)
    }
    for (const [, target] of text.matchAll(/\]\((?!http|#)([^)#]+)[^)]*\)/g)) {
      assert.ok(fs.existsSync(path.join(root, path.dirname(name), target)), `${name} renvoie vers ${target}`)
    }
  }
})
