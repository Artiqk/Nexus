/** Lance les vrais programmes, comme « npm start », « npm run agent » et « npm run app ». */
const assert = require('node:assert/strict')
const { spawn } = require('node:child_process')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { until } = require('../helpers/scene')

const root = path.join(__dirname, '..', '..')

test('serveur, agent et application simulés dialoguent de bout en bout', async (t) => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-programs-'))
  const running = []
  const env = { ...process.env, HOST: '127.0.0.1', PORT: '0', ADMIN_PORT: '0', PUBLIC_URL: '', DB_PATH: path.join(folder, 'nexus.db'), NEXUS_SIM_DIR: path.join(folder, 'sim') }

  const run = (file, ...args) => {
    const child = spawn(process.execPath, ['--disable-warning=ExperimentalWarning', path.join(root, file), ...args], { env })
    const program = { output: '', exited: new Promise((resolve) => child.on('exit', resolve)), child }
    for (const stream of [child.stdout, child.stderr]) stream.on('data', (data) => { program.output += data })
    running.push(program)
    return program
  }
  t.after(async () => {
    for (const { child } of running) child.kill()
    await Promise.all(running.map(({ exited }) => exited))
    fs.rmSync(folder, { recursive: true, force: true, maxRetries: 5 })
  })

  const server = run('src/server.js')
  const [, adminUrl, apiUrl] = await until(() => server.output.match(/Dashboard\s+(\S+)\s+API\s+(\S+)\/api\/v1/), server.output)
  env.NEXUS_URL = apiUrl
  assert.deepEqual(await (await fetch(`${apiUrl}/health`)).json(), { status: 'ok', version: require('../../package.json').version })
  assert.match(await (await fetch(adminUrl)).text(), /<title>\\\\NEXUS<\/title>/)

  const code = async (type) => (await (await fetch(`${adminUrl}/api/pairing-codes`, {
    method: 'POST', headers: { 'content-type': 'application/json', 'x-nexus-admin': '1' }, body: JSON.stringify({ type, name: 'Essai' }),
  })).json()).code

  const agent = run('simulator/agent.js', await code('agent'))
  await until(() => agent.output.includes('Connected'))

  const paired = run('simulator/app.js', await code('application'))
  assert.equal(await paired.exited, 0, paired.output)
  assert.match(paired.output, /sees no PC/)
  await fetch(`${adminUrl}/api/devices/APP-001/rights/AGENT-001`, {
    method: 'PUT', headers: { 'content-type': 'application/json', 'x-nexus-admin': '1' }, body: JSON.stringify({ commands: ['ping'] }),
  })
  const list = run('simulator/app.js')
  assert.equal(await list.exited, 0, list.output)
  assert.match(list.output, /AGENT-001\s+online/)

  const ping = run('simulator/app.js', 'AGENT-001', 'ping')
  assert.equal(await ping.exited, 0, ping.output)
  assert.match(ping.output, /pong/)
})
