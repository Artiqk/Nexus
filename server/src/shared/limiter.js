/** Les deux freins du serveur : contre les essais ratés, et contre les envois trop rapprochés. */

/**
 * Compte les échecs par clé (une adresse IP) sur une fenêtre de temps fixe.
 * @param {{ max: number, window: number }} options
 */
function createFailures({ max, window }) {
  /** @type {Map<string, { count: number, resetAt: number }>} */
  const counters = new Map()

  /** @param {string} key */
  function current(key) {
    const counter = counters.get(key)
    return counter && counter.resetAt >= Date.now() ? counter : null
  }

  return {
    /** @param {string} key */
    blocked: (key) => (current(key)?.count ?? 0) >= max,

    /** Retourne vrai si cet échec est celui qui bloque la clé. @param {string} key */
    add(key) {
      let counter = current(key)
      if (!counter) counters.set(key, (counter = { count: 0, resetAt: Date.now() + window }))
      return ++counter.count === max
    },

    /** Oublie les fenêtres terminées. */
    sweep() {
      const now = Date.now()
      for (const [key, counter] of counters) if (counter.resetAt < now) counters.delete(key)
    },
  }
}

/**
 * Laisse passer « burst » demandes d'un coup, puis « perSecond » par seconde, pour chaque clé.
 * @param {{ burst: number, perSecond: number }} options
 */
function createThrottle({ burst, perSecond }) {
  /** @type {Map<string, { left: number, at: number }>} une entrée par appareil appairé, jamais plus */
  const buckets = new Map()

  /** Retourne faux s'il faut refuser. @param {string} key */
  return function take(key) {
    const now = Date.now()
    const bucket = buckets.get(key) ?? { left: burst, at: now }
    const left = Math.min(burst, bucket.left + ((now - bucket.at) / 1000) * perSecond)
    buckets.set(key, { left: left >= 1 ? left - 1 : left, at: now })
    return left >= 1
  }
}

module.exports = { createFailures, createThrottle }
