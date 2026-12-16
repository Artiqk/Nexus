/** Petits morceaux communs aux trois contenus du panneau. */
import { h } from '../../core/dom.js'
import { openSheet } from '../../core/state.js'

/** Une ligne de la fiche. Rien ne s'affiche si la valeur est inconnue. */
export const fact = (label, value) => (value ? [h('dt', {}, label), h('dd', {}, value)] : [])

/** Les actions possibles sur n'importe quel appareil. */
export const manage = () => h('div', { class: 'manage' },
  h('button', { onclick: () => openSheet({ kind: 'rename' }) }, 'Rename'),
  h('button', { onclick: () => openSheet({ kind: 'revoke' }) }, 'Revoke'))
