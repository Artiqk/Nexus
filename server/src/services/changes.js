/**
 * Diffusion des changements. Les services publient, les intéressés s'abonnent
 * (le flux du tableau de bord, par exemple). Personne n'a besoin de se connaître.
 */

/** @import { ChangeMap } from '../types' */

/** @typedef {<T extends keyof ChangeMap>(type: T, data: ChangeMap[T]) => void} ChangeListener */

function createChanges() {
  /** @type {Set<ChangeListener>} */
  const listeners = new Set()

  return {
    /** @type {ChangeListener} */
    publish(type, data) {
      for (const listener of [...listeners]) listener(type, data)
    },

    /** @param {ChangeListener} listener @returns {() => void} à appeler pour se désabonner */
    subscribe(listener) {
      listeners.add(listener)
      return () => { listeners.delete(listener) }
    },
  }
}

/** @typedef {ReturnType<typeof createChanges>} Changes */

module.exports = { createChanges }
