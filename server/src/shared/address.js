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

/**
 * L'adresse du client d'une requête « Upgrade », qui ne passe pas par Express. Même règle que
 * « trust proxy: loopback » : l'en-tête ajouté par Caddy n'est cru que s'il vient de cette machine.
 *
 * @param {import('node:http').IncomingMessage} req
 * @returns {string}
 */
function upgradeAddress(req) {
  const direct = clientAddress(req.socket.remoteAddress) ?? 'unknown'
  const forwarded = req.headers['x-forwarded-for']
  if (!forwarded || !(direct === '::1' || direct.startsWith('127.'))) return direct
  return clientAddress(String(forwarded).split(',').at(-1)?.trim()) ?? direct
}

/** Joignable depuis cette machine seulement. */
const LOOPBACK = new Set(['127.0.0.1', 'localhost', '::1'])

/** Vrai pour une adresse IPv4 de cette machine ou d'un réseau privé. @param {string} ip */
const isLocalAddress = (ip) => /^(127|10|192\.168|172\.(1[6-9]|2\d|3[01]))\./.test(ip)

module.exports = { clientAddress, upgradeAddress, isLocalAddress, LOOPBACK }
