/**
 * Un dossier d'utilisateur imaginaire, pour FILES et TRANSFER. Rien n'est lu sur le disque :
 * les contenus sont fabriqués à la demande.
 */
const { fakeScreen } = require('./fake-screen')

const MB = 1024 * 1024
const DAY = 24 * 60 * 60 * 1000
const NOW = Date.parse('2026-12-14T18:30:00Z')
/** Mêmes limites que l'agent. */
const FILE_BYTES_MAX = 25 * MB
const IMAGE_PREVIEW_BYTES_MAX = 10 * MB
const TEXT_PREVIEW_CHARS_MAX = MB

const file = (name, size, daysAgo) => ({ name, size, modified: NOW - daysAgo * DAY, created: NOW - (daysAgo + 30) * DAY })
const folder = (name, children, daysAgo = 3) => ({ name, children, modified: NOW - daysAgo * DAY, created: NOW - 400 * DAY })

const TREE = folder('', [
  folder('Desktop', [file('todo.txt', 812, 0), file('setup-notes.md', 4_301, 2)], 0),
  folder('Documents', [
    folder('Invoices', [file('invoice-2026-11.pdf', 182_044, 20), file('invoice-2026-12.pdf', 190_210, 1)]),
    file('.env', 214, 2),
    file('notes.txt', 2_048, 1),
    file('budget.csv', 14_220, 6),
    file('report-final.docx', 1_340_112, 9),
  ], 1),
  folder('Downloads', [
    folder('NEXUS', [file('photo.jpg', 2_411_520, 2)], 2),
    file('installer.exe', 84_000_000, 12),
    file('wallpaper.png', 3_145_728, 4),
    file('readme.txt', 1_204, 30),
  ], 0),
  folder('Music', [file('track01.mp3', 7_340_032, 90)], 90),
  folder('Pictures', [file('screenshot-01.png', 1_048_576, 3), file('cat.jpg', 2_202_009, 15)], 3),
  folder('Videos', [], 120),
])

const IMAGE = /\.(png|jpe?g|gif|bmp|webp)$/i
const TEXT = /\.(txt|md|log|csv|json|xml|ini|cfg|ya?ml|js|ts|java|py|cs|c|cpp|h|html|css|bat|ps1|sh)$/i
const kindOf = (entry) => (entry.children ? 'folder' : IMAGE.test(entry.name) ? 'image' : TEXT.test(entry.name) ? 'text' : 'other')

class FileError extends Error {
  constructor(code, message) { super(message); this.code = code }
}

/** @param {string} path relatif au dossier de l'utilisateur, « / » ou « \ » */
function find(path = '') {
  let entry = TREE
  for (const part of path.split(/[\\/]/).filter(Boolean)) {
    entry = entry.children?.find((child) => child.name.toLowerCase() === part.toLowerCase())
    if (!entry) throw new FileError('FILE_NOT_FOUND', `${part} does not exist.`)
  }
  return entry
}

function list(path) {
  const entry = find(path)
  if (!entry.children) throw new FileError('NOT_A_FOLDER', `${entry.name} is a file.`)
  const entries = entry.children
    .map((child) => ({
      name: child.name,
      kind: kindOf(child),
      ...(child.children ? { items: child.children.length } : { size: child.size }),
      modified: child.modified,
      created: child.created,
    }))
    .sort((a, b) => (a.kind === 'folder') !== (b.kind === 'folder') ? (a.kind === 'folder' ? -1 : 1) : a.name.localeCompare(b.name))
  return { path: path ?? '', entries, truncated: false }
}

function mustBeFile(path) {
  const entry = find(path)
  if (entry.children) throw new FileError('NOT_A_FILE', `${entry.name} is a folder.`)
  return entry
}

/** Des octets de la bonne taille : une vraie image complétée par des zéros, ou des points. */
function contentOf(entry) {
  if (!IMAGE.test(entry.name)) return Buffer.alloc(entry.size, 0x2e).toString('base64')
  const image = Buffer.from(fakeScreen(640, 400), 'base64')
  return Buffer.concat([image, Buffer.alloc(Math.max(0, entry.size - image.length))]).toString('base64')
}

function get(path) {
  const entry = mustBeFile(path)
  if (entry.size > FILE_BYTES_MAX) throw new FileError('FILE_TOO_BIG', `${entry.name} is larger than 25 MB.`)
  const mime = IMAGE.test(entry.name) ? 'image/png' : 'application/octet-stream'
  return { name: entry.name, size: entry.size, mime, modified: entry.modified, data: contentOf(entry) }
}

function sampleText(name) {
  const lines = [`# ${name}`, '', 'Simulated file, nothing was read from a disk.', '']
  for (let i = 1; i <= 120; i++) lines.push(`${String(i).padStart(3, '0')}  lorem ipsum dolor sit amet, consectetur adipiscing elit ${i % 7 === 0 ? '— a longer line that goes well past the edge of a phone screen, to try the horizontal scroll' : ''}`)
  return lines.join('\n').slice(0, TEXT_PREVIEW_CHARS_MAX)
}

function preview(path) {
  const entry = mustBeFile(path)
  const kind = kindOf(entry)
  // Comme l'agent : un nom muet (.env, sans extension) est jugé sur son contenu, ici du texte
  const looksText = kind === 'other' && (entry.name.startsWith('.') || !entry.name.includes('.'))
  if (kind === 'text' || looksText) return { kind: 'text', name: entry.name, size: entry.size, text: sampleText(entry.name), truncated: false }
  if (kind === 'text') return { kind, name: entry.name, size: entry.size, text: sampleText(entry.name), truncated: false }
  if (kind !== 'image') throw new FileError('NOT_PREVIEWABLE', `${entry.name} is neither text nor an image.`)
  if (entry.size > IMAGE_PREVIEW_BYTES_MAX) throw new FileError('FILE_TOO_BIG', `${entry.name} is larger than 10 MB.`)
  return { kind, name: entry.name, size: entry.size, mime: 'image/png', data: fakeScreen(640, 400) }
}

module.exports = { list, get, preview }
