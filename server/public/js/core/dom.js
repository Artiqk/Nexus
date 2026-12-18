/**
 * Création et mise à jour du DOM, sans framework.
 *
 * Chaque vue reconstruit sa description complète avec h(), puis patch() la compare à ce
 * qui est affiché et ne touche qu'aux différences. Le focus, la saisie en cours et la
 * sélection de texte survivent donc aux mises à jour en direct.
 */

/**
 * Fabrique un élément.
 *
 * @param {string} tag
 * @param {object} [props] attributs, gestionnaires (« onclick »…) et « style » sous forme d'objet
 * @param {...any} children textes, éléments, listes ; null et false sont ignorés
 */
export function h(tag, props = {}, ...children) {
  const element = document.createElement(tag)
  for (const [name, value] of Object.entries(props ?? {})) {
    if (value === null || value === undefined || value === false) continue
    if (name.startsWith('on')) element[name] = value
    else if (name === 'style') for (const [key, v] of Object.entries(value)) element.style.setProperty(key, v)
    else element.setAttribute(name, value === true ? '' : value)
  }
  // Les textes passent toujours par des nœuds texte : ce qu'un agent envoie
  // ne peut jamais être interprété comme du HTML.
  element.append(...children.flat(Infinity).filter((child) => child !== null && child !== undefined && child !== false))
  return element
}

const HANDLERS = ['onclick', 'onsubmit', 'oninput', 'onchange', 'onkeydown']

/** Rend un élément existant identique à un autre, sans le remplacer. */
function morph(from, to) {
  for (const { name } of [...from.attributes]) if (!to.hasAttribute(name)) from.removeAttribute(name)
  for (const { name, value } of to.attributes) {
    if (name !== 'style' && from.getAttribute(name) !== value) from.setAttribute(name, value)
  }
  if (from.style.cssText !== to.style.cssText) from.style.cssText = to.style.cssText
  for (const handler of HANDLERS) if (from[handler] !== to[handler]) from[handler] = to[handler]
  patch(from, [...to.childNodes])
}

const reusable = (a, b) => a.nodeType === b.nodeType && a.nodeName === b.nodeName
  && keyOf(a) === keyOf(b)

const keyOf = (node) => (node.nodeType === 1 ? node.getAttribute('data-key') : null)

/**
 * Remplace le contenu de « parent » par « next » en réutilisant ce qui peut l'être.
 * Dans une liste, « data-key » identifie une ligne d'une mise à jour à l'autre.
 */
export function patch(parent, next) {
  next = [next].flat(Infinity).filter(Boolean)
  // Retirer d'abord les lignes disparues garde les suivantes alignées avec leur élément.
  const kept = new Set(next.map(keyOf))
  for (const node of [...parent.childNodes]) if (keyOf(node) !== null && !kept.has(keyOf(node))) node.remove()

  const current = [...parent.childNodes]
  next.forEach((node, i) => {
    const old = current[i]
    if (!old) parent.append(node)
    else if (!reusable(old, node)) old.replaceWith(node)
    else if (node.nodeType === 1) morph(old, node)
    else if (old.data !== node.data) old.data = node.data
  })
  for (const extra of current.slice(next.length)) extra.remove()
}

/** Icône en pixels. Elles font 16×16 : on ne les agrandit que par multiples entiers (« scale »). */
export const icon = (name, scale = 2, className = '') =>
  h('img', { class: `icon ${className}`, src: `/icons/${name}.png`, width: 16 * scale, height: 16 * scale, alt: '' })
