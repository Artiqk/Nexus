/** Mise en forme du résultat d'une commande. */
import { h } from '../../core/dom.js'

/** Libellés des champs connus. */
const LABELS = {
  reply: 'Reply', host: 'Host', sent: 'Sent', received: 'Received', average_ms: 'Average (ms)', hops: 'Hops', hop: '#',
  address: 'Address', ms: 'ms', open: 'Open ports', port: 'Port', protocol: 'Protocol', process: 'Process', service: 'Service', interface: 'Interface', ipv4: 'IPv4',
  gateway: 'Gateway', dns: 'DNS', hostname: 'Hostname', os: 'System', cpu: 'Processor', memory_gb: 'Memory (GB)',
  memory_used_percent: 'Memory used (%)', user: 'User', locked: 'Locked', idle_seconds: 'Idle (s)',
  muted: 'Muted', volume: 'Volume', text: 'Message', app_id: 'Application',
  system: 'System', session: 'Session', network: 'Network', cores: 'Cores', domain: 'Domain', uptime_seconds: 'Uptime (s)',
  mac: 'MAC', speed_mbps: 'Speed (Mbit/s)', description: 'Card',
}
const label = (key) => LABELS[key] ?? key.replaceAll('_', ' ')
const scalar = (value) => (value === true ? 'yes' : value === false ? 'no' : value === null ? 'none' : typeof value === 'object' ? JSON.stringify(value) : String(value))

/** Une liste d'objets devient un tableau. */
function table(rows) {
  const keys = [...new Set(rows.flatMap(Object.keys))]
  return h('table', {}, h('thead', {}, h('tr', {}, keys.map((key) => h('th', {}, label(key))))),
    h('tbody', {}, rows.map((row) => h('tr', {}, keys.map((key) => h('td', {}, scalar(row[key] ?? null)))))))
}

/**
 * Affiche n'importe quel résultat : les images en image, les listes en tableau, le reste en
 * fiche. Une nouvelle commande s'affiche donc sans rien changer ici ; ajouter ses champs à
 * LABELS leur donne seulement un libellé lisible.
 */
export function resultView(result) {
  if (result === null || result === undefined) return h('p', {}, 'Done, no data returned.')
  if (typeof result !== 'object') return h('pre', {}, String(result))
  const { simulated, mime, data, ...rest } = result
  const isImage = ['image/png', 'image/jpeg'].includes(mime) && typeof data === 'string'
  const lists = Object.entries(rest).filter(([, value]) => Array.isArray(value) && value.every((item) => item && typeof item === 'object'))
  // Un objet imbriqué (par exemple les trois parties de « profile ») devient sa propre fiche
  const groups = Object.entries(rest).filter(([, value]) => value && typeof value === 'object' && !Array.isArray(value))
  const values = Object.entries(rest).filter(([key]) => !lists.some(([name]) => name === key) && !groups.some(([name]) => name === key))
  return [
    isImage ? h('a', { href: `data:${mime};base64,${data}`, download: `screenshot.${mime.slice(6)}`, title: 'Download screenshot' },
      h('img', { class: 'capture', src: `data:${mime};base64,${data}`, alt: 'Screenshot of the agent’s screen' })) : null,
    values.length ? h('dl', {}, values.map(([key, value]) => [h('dt', {}, label(key)), h('dd', {}, scalar(value))])) : null,
    groups.map(([key, group]) => [h('h4', {}, label(key)), h('dl', {}, Object.entries(group).map(([name, value]) => [h('dt', {}, label(name)), h('dd', {}, scalar(value))]))]),
    lists.map(([key, rows]) => [h('h4', {}, label(key)), rows.length ? table(rows) : h('p', {}, 'None')]),
    simulated ? h('p', { class: 'note' }, 'Simulator response: nothing was run on a real PC.') : null,
  ]
}
