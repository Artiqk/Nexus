/** Mise en forme des dates, des durées et des nombres. */

let offset = 0 // écart entre l'horloge du serveur et celle du navigateur
/** À appeler avec l'heure du serveur : le VPS et le navigateur n'ont pas la même horloge. */
export const syncClock = (serverNow) => { offset = serverNow - Date.now() }
/** L'heure qu'il est côté serveur. */
export const now = () => Date.now() + offset

/** « 42 s », « 3 min », « 2 h 05 min », « 1 d 4 h », comme dans l'application */
export function span(ms) {
  const s = Math.max(0, Math.floor(ms / 1000))
  if (s < 60) return `${s} s`
  if (s < 3600) return `${Math.floor(s / 60)} min`
  if (s < 86400) return `${Math.floor(s / 3600)} h ${String(Math.floor(s / 60) % 60).padStart(2, '0')} min`
  return `${Math.floor(s / 86400)} d ${Math.floor((s % 86400) / 3600)} h`
}
/** « 3 min ago » */
export const ago = (at) => (!at ? 'never' : now() - at < 5000 ? 'just now' : `${span(now() - at)} ago`)
/** « 143 ms », « 1.5 s » */
export const duration = (ms) => (ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(1)} s`)
/** L'heure seule pour aujourd'hui, sinon précédée du jour. */
export function clock(at) {
  const date = new Date(at)
  const time = date.toLocaleTimeString('en-GB')
  return date.toDateString() === new Date().toDateString() ? time : `${date.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' })} ${time}`
}
/** « 16/12 05:33:12 », toujours la même largeur : pour les logs. */
export const stamp = (at) => {
  const [, month, day] = new Date(at - new Date(at).getTimezoneOffset() * 60_000).toISOString().slice(0, 10).split('-')
  return [`${day}/${month}`, new Date(at).toLocaleTimeString('en-GB')]
}

/** Une latence locale s'arrondit à 0 : « < 1 » est plus honnête. */
export const latencyText = (ms) => (ms < 1 ? '< 1' : String(ms))

/** « 1 agent », « 3 agents » */
export const plural = (n, one, many = `${one}s`) => `${n} ${n > 1 ? many : one}`
