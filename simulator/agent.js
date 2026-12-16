/**
 * Lance un agent simulé.
 *
 *   npm run agent CODE        échange le code contre un jeton, puis se connecte
 *   npm run agent             reconnecte le dernier agent utilisé
 *   npm run agent AGENT-001   reconnecte cet agent
 */
const { url, identity } = require('./lib/client')
const { startFakeAgent } = require('./lib/fake-agent')

identity('agent', process.argv[2]).then((device) => {
  console.log(`\n  ${device.name} (${device.device_id}), Ctrl+C to stop\n`)
  const agent = startFakeAgent({ url, token: device.token, hostname: device.name, onLog: (line) => console.log(`  ${line}`) })
  process.once('SIGINT', () => { agent.stop(); process.exit(0) })
}).catch((error) => {
  console.error(error.message)
  process.exit(1)
})
