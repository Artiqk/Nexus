/**
 * Un dossier d'utilisateur imaginaire, pour FILES et TRANSFER. Rien n'est lu sur le disque :
 * les contenus sont fabriqués à la demande.
 */
const { fakeScreen } = require('./fake-screen')

const MB = 1024 * 1024
const DAY = 24 * 60 * 60 * 1000
const NOW = Date.parse('2026-12-14T18:30:00Z')
/** Mêmes limites que l'agent. */
const STREAM_BYTES_MAX = 1024 * MB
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
  folder('Videos', [file('holidays.mp4', 1_000_000_000, 40)], 40),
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

/** Comme l'agent : le fichier est décrit, ses octets partent quand le serveur les demande. */
function get(path) {
  const entry = mustBeFile(path)
  if (entry.size > STREAM_BYTES_MAX) throw new FileError('FILE_TOO_BIG', `${entry.name} is larger than 1 GB.`)
  const mime = IMAGE.test(entry.name) ? 'image/png' : 'application/octet-stream'
  return { name: entry.name, size: entry.size, mime, modified: entry.modified, stream: true }
}

/** Des octets de la bonne taille, depuis offset : une vraie image complétée par des points, ou des points. */
function* contentOf({ name, size }, offset) {
  const start = IMAGE.test(name) ? Buffer.from(fakeScreen(640, 400), 'base64').subarray(offset, size) : Buffer.alloc(0)
  if (start.length) yield start
  const dots = Buffer.alloc(128 * 1024, 0x2e)
  for (let left = size - offset - start.length; left > 0; left -= dots.length) yield dots.subarray(0, left)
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

/** Comme l'agent : les noms qui contiennent query, en largeur d'abord, 50 au plus. */
function search(path, query) {
  const root = find(path)
  if (!root.children) throw new FileError('NOT_A_FOLDER', `${root.name} is a file.`)
  const results = []
  const queue = [[root, path ? String(path).split(/[\\/]/).filter(Boolean).join('\\') : '']]
  while (queue.length && results.length < 50) {
    const [folder, at] = /** @type {[any, string]} */ (queue.shift())
    for (const child of [...folder.children].sort((a, b) => a.name.localeCompare(b.name))) {
      const where = at ? `${at}\\${child.name}` : child.name
      if (child.children) queue.push([child, where])
      if (child.name.startsWith('.') || !child.name.toLowerCase().includes(String(query).toLowerCase())) continue
      if (results.length < 50) results.push({ path: where, name: child.name, kind: kindOf(child), size: child.children ? null : child.size })
    }
  }
  return { path: path ?? '', query, results, truncated: false, elapsed_ms: 12 }
}

/** Le dossier parent et l'élément visé ; jamais le dossier de l'utilisateur lui-même. */
function parentOf(path) {
  const parts = String(path ?? '').split(/[\\/]/).filter(Boolean)
  if (!parts.length) throw new FileError('OUTSIDE_USER_FOLDER', 'Your user folder itself cannot be changed.')
  const parent = find(parts.slice(0, -1).join('\\'))
  const entry = find(parts.join('\\'))
  return { parent, entry, parts }
}

function rename(path, name) {
  const { parent, entry, parts } = parentOf(path)
  if (/[\\/]/.test(name)) throw new FileError('INVALID_PARAMETER', 'name must not contain a folder.')
  if (parent.children.some((child) => child !== entry && child.name.toLowerCase() === name.toLowerCase())) {
    throw new FileError('ALREADY_EXISTS', `${name} already exists here.`)
  }
  entry.name = name
  return { path: [...parts.slice(0, -1), name].join('\\'), name }
}

/** Comme la Corbeille : l'élément disparaît du dossier. */
function remove(path) {
  const { parent, entry } = parentOf(path)
  parent.children.splice(parent.children.indexOf(entry), 1)
  return { path, recycled: true }
}

/** TRANSFER vers un dossier de FILES : un fichier de cette taille apparaît, sans écraser. */
function add(path, name, size) {
  const folder = find(path)
  if (!folder.children) throw new FileError('NOT_A_FOLDER', `${folder.name} is a file.`)
  const dot = name.lastIndexOf('.')
  const stem = dot > 0 ? name.slice(0, dot) : name
  const extension = dot > 0 ? name.slice(dot) : ''
  let free = name
  for (let i = 2; folder.children.some((child) => child.name.toLowerCase() === free.toLowerCase()); i++) free = `${stem} (${i})${extension}`
  folder.children.push(file(free, size, 0))
  return free
}

module.exports = { list, get, contentOf, preview, search, rename, remove, add }
