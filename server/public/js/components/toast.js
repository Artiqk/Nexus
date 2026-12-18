/** Message bref en bas de l'écran. */
import { h, icon, patch } from '../core/dom.js'

const box = document.getElementById('toast')
let timer

/** Les erreurs restent affichées plus longtemps. */
export function toast(message, isError = false) {
  patch(box, [icon(isError ? 'warning' : 'check_circled'), h('span', {}, message)])
  box.classList.add('visible')
  clearTimeout(timer)
  timer = setTimeout(() => box.classList.remove('visible'), isError ? 6000 : 3000)
}
