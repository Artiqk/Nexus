/** Ce que les simulateurs ont en commun : les appels à l'API et les jetons, gardés dans .sim/. */
const fs = require('node:fs')
const path = require('node:path')
const { createKey } = require('./phone-key')

const folder = process.env.NEXUS_SIM_DIR ?? path.join(__dirname, '..', '..', '.sim')
const url = process.env.NEXUS_URL ?? 'http://127.0.0.1:3000'

/** Appelle l'API et retourne sa réponse, ou lève une erreur lisible. */
async function call(route, { token, method = 'GET', body } = {}) {
  const response = await fetch(`${url}/api/v1${route}`, {
    method,
    headers: { 'content-type': 'application/json', ...(token && { authorization: `Bearer ${token}` }) },
    body: body && JSON.stringify(body),
  }).catch(() => { throw new Error(`Server unreachable at ${url}. Run “npm start” in another terminal.`) })
  const data = await response.json()
  if (!response.ok) throw new Error(`${data.error.message} (${data.error.code})`)
  return data
}

/**
 * Trouve sous quelle identité se connecter.
 *
 * Sans argument : le dernier appareil utilisé. Avec « AGENT-001 » : celui-là.
 * Avec autre chose : c'est un code d'appairage, échangé contre un jeton.
 *
 * @param {'agent' | 'application'} type
 * @param {string} [argument]
 */
async function identity(type, argument) {
  const prefix = type === 'agent' ? 'AGENT' : 'APP'
  const saved = fs.existsSync(folder)
    ? fs.readdirSync(folder).filter((file) => file.startsWith(prefix)).map((file) => path.join(folder, file))
    : []

  if (argument && !new RegExp(`^${prefix}-\\d+$`).test(argument)) {
    const key = type === 'application' ? createKey() : null
    const device = await call('/pairing', { method: 'POST', body: { code: argument, unlock_key: key?.publicKey } })
    if (key) device.private_key = key.privateKey
    if (device.type !== type) throw new Error(`This code was meant for a device of type “${device.type}”. It has now been used: generate another one.`)
    fs.mkdirSync(folder, { recursive: true })
    fs.writeFileSync(path.join(folder, `${device.device_id}.json`), JSON.stringify(device, null, 2), { mode: 0o600 })
    return device
  }

  const file = argument
    ? saved.find((item) => path.basename(item) === `${argument}.json`)
    : saved.sort((a, b) => fs.statSync(b).mtimeMs - fs.statSync(a).mtimeMs)[0]
  if (!file) throw new Error(`No saved token. Create a code in the dashboard, then: npm run ${type === 'agent' ? 'agent' : 'app'} YOUR-CODE`)
  return JSON.parse(fs.readFileSync(file, 'utf8'))
}

module.exports = { url, call, identity }
