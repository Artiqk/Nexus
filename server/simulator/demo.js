/**
 * npm run demo : le serveur, trois agents et deux apps simulés qui vivent tout seuls.
 * Utilise une base temporaire, la vraie n'est pas touchée.
 */
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const { DatabaseSync } = require('node:sqlite')
const { createNexus } = require('../src/nexus')
const { startFakeAgent } = require('./lib/fake-agent')
const { createKey, unlock, signCommand } = require('./lib/phone-key')

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const pick = (list) => list[Math.floor(Math.random() * list.length)]

async function main() {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-demo-'))
  // Un agent plus récent attend sur le serveur : le PC de bureau a une version de retard.
  const agentExe = path.join(folder, 'NexusAgent.exe')
  fs.writeFileSync(`${agentExe}.json`, JSON.stringify({ version: '1.6.0' }))
  const nexus = createNexus({ dbPath: path.join(folder, 'demo.db'), heartbeatInterval: 3000, agentExe })
  const { apiUrl, adminUrl } = await nexus.start()
  // Un téléphone appairé ici voit tous les PC, sans passer par le tableau de bord : les tests de l'iPhone en ont besoin.
  const db = new DatabaseSync(path.join(folder, 'demo.db'))
  db.exec("CREATE TRIGGER demo_rights AFTER INSERT ON devices WHEN NEW.type = 'application' BEGIN UPDATE devices SET all_pcs = 1 WHERE device_id = NEW.device_id; END")
  db.close()

  const request = async (url, body, headers = {}) => {
    const response = await fetch(url, { method: 'POST', headers: { 'content-type': 'application/json', ...headers }, body: JSON.stringify(body) })
    return response.json()
  }
  // Même parcours qu'un vrai appareil : un code, puis un jeton.
  const pair = async (type, name) => {
    const { code } = await request(`${adminUrl}/api/pairing-codes`, { type, name }, { 'x-nexus-admin': '1' })
    const key = createKey()
    const device = await request(`${apiUrl}/api/v1/pairing`, { code, unlock_key: key.publicKey })
    if (type === 'application') {
      await fetch(`${adminUrl}/api/devices/${device.device_id}/all-pcs`, { method: 'PUT', headers: { 'content-type': 'application/json', 'x-nexus-admin': '1' }, body: '{"on":true}' })
    }
    return { ...device, private_key: key.privateKey }
  }

  const agents = []
  for (const [name, ip, version] of [['Desktop PC', '192.168.1.24', '1.5.0'], ['Laptop', '192.168.1.31'], ['Living Room PC', '192.168.1.40']]) {
    const device = await pair('agent', name)
    agents.push({ ...device, link: startFakeAgent({ url: apiUrl, token: device.token, hostname: name.toUpperCase().replaceAll(' ', '-'), ip, version }) })
  }
  const apps = [await pair('application', 'Phone'), await pair('application', 'Tablet')]
  // shortcut: déverrouillés une fois ; un PC laissé 5 min sans commande par une app le resterait. Les tirages ci-dessous l'évitent presque toujours.
  for (const app of apps) {
    const post = (route, body) => request(`${apiUrl}/api/v1${route}`, body, { authorization: `Bearer ${app.token}` })
    for (const agent of agents) await unlock(post, app, agent.device_id)
  }

  // Deux routines toutes faites sur le PC de bureau, une fois qu'il s'est présenté.
  await wait(500)
  const send = (app, body) => request(`${apiUrl}/api/v1/commands`, signCommand(app.private_key, body), { authorization: `Bearer ${app.token}` })
  // Les PC simulés approuvent les téléphones tout de suite.
  for (const app of apps) for (const { device_id: agent_id } of agents) await send(app, { agent_id, cmd_id: 'trust_phone', parameters: { name: app.name } })
  const speakers = '{0.0.0.00000000}.{a7c2d1e4-5b6f-4a3c-8d2e-9f0a1b2c3d4e}'
  for (const routine of [
    { name: 'Movie', steps: [['volume_set', { level: '30' }, '30 %'], ['launch_app', { app_id: 'spotify' }, 'Spotify'], ['audio_output_set', { id: speakers }, 'Speakers']] },
    { name: 'Leaving', wait_between: true, steps: [['mute'], ['media_play_pause'], ['lock'], ['shutdown']] },
  ]) {
    const steps = routine.steps.map(([cmd_id, parameters = {}, note]) => ({ cmd_id, parameters, note }))
    await request(`${apiUrl}/api/v1/routines`, { ...routine, steps, agent_id: agents[0].device_id }, { authorization: `Bearer ${apps[0].token}` })
  }

  console.log(`
  Demo running, Ctrl+C to stop

  Open ${adminUrl}
`)

  const scenarios = [
    ['ping'], ['ping'], ['ping', { host: '1.1.1.1' }], ['profile'],
    ['volume_set', { level: '35' }], ['mute'], ['media_play_pause'], ['media_next'], ['lock'], ['screenshot'],
    ['launch_app', { app_id: 'spotify' }], ['message_box', { text: 'Dinner is ready' }],
    ['traceroute', { host: 'example.com' }], ['traceroute'], ['traceroute', { host: '10.0.0.9' }], ['port_scan'], ['live_stats'], ['network_devices'],
  ]

  let running = true
  process.once('SIGINT', async () => {
    running = false
    for (const agent of agents) agent.link.stop()
    await nexus.stop()
    fs.rmSync(folder, { recursive: true, force: true })
    process.exit(0)
  })

  // Une coupure réseau de temps en temps, sur le PC du salon.
  setInterval(() => agents[2].link.drop(), 55_000)
  // Une vraie panne de temps en temps sur le portable : assez longue pour une alerte.
  setInterval(() => agents[1].link.drop(35_000), 150_000)
  // Quelqu'un verrouille et déverrouille le PC de bureau.
  let locked = false
  setInterval(() => { locked = !locked; agents[0].link.session(locked ? 'lock' : 'unlock') }, 45_000)

  while (running) {
    await wait(700 + Math.random() * 2600)
    const [cmd_id, parameters] = pick(scenarios)
    const body = { cmd_id, parameters, agent_id: pick(agents).device_id }
    await send(pick(apps), body).catch(() => {})
  }
}

main().catch((error) => {
  console.error(error.code === 'EADDRINUSE' ? `Port ${error.port} is already in use. Stop “npm start” first.` : error)
  process.exit(1)
})
