/** Point d'entrée : « npm start ». Démarre le serveur et l'arrête proprement. */

const config = require('./config')
const { createNexus } = require('./nexus')

const LOOPBACK = new Set(['127.0.0.1', 'localhost', '::1'])

async function main() {
  const nexus = createNexus()
  const { adminUrl, publicUrl } = await nexus.start()
  const exposed = !LOOPBACK.has(config.host)
  console.log(`
  Nexus is running

  Dashboard   ${adminUrl}
  API         ${publicUrl}/api/v1
  Access      API from ${exposed ? `the network (${config.host})` : 'this machine only'}, dashboard from this machine only
  Database    ${config.dbPath}
`)
  // Le téléphone et les agents utilisent l'adresse publique : une adresse locale ne
  // marcherait que depuis cette machine.
  if (exposed && LOOPBACK.has(new URL(publicUrl).hostname)) {
    console.warn('  Warning: HOST exposes the API but PUBLIC_URL is still local. Set PUBLIC_URL to an address your devices can reach.\n')
  }

  for (const signal of ['SIGINT', 'SIGTERM']) {
    process.once(signal, async () => {
      await nexus.stop()
      process.exit(0)
    })
  }
}

main().catch((error) => {
  if (error.code === 'EADDRINUSE') console.error(`Port ${error.port} is already in use. Change PORT or ADMIN_PORT in .env.`)
  else console.error(error)
  process.exit(1)
})
