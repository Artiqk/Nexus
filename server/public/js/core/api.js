/** Appels à l'API du tableau de bord. */

/**
 * @param {string} method
 * @param {string} route sans le préfixe /api
 * @param {object} [body]
 * @returns {Promise<any>} la réponse, ou une erreur dont le message peut être affiché tel quel
 */
export async function request(method, route, body) {
  const response = await fetch(`/api${route}`, {
    method,
    headers: { 'X-Nexus-Admin': '1', ...(body && { 'Content-Type': 'application/json' }) },
    body: body && JSON.stringify(body),
  }).catch(() => { throw new Error('The server is not responding.') })
  const data = response.status === 204 ? null : await response.json()
  if (!response.ok) throw new Error(data.error.message)
  return data
}
