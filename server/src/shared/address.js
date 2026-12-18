/** Adresses IP des clients, telles qu'Express les donne. */

/**
 * L'adresse IPv4 sans son préfixe IPv6 (« ::ffff:192.168.1.5 » → « 192.168.1.5 »).
 * undefined si Express n'en connaît pas.
 *
 * @param {string | undefined} ip
 * @returns {string | undefined}
 */
function clientAddress(ip) {
  if (!ip) return undefined
  return ip.startsWith('::ffff:') ? ip.slice(7) : ip
}

module.exports = { clientAddress }
