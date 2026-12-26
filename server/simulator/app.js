/**
 * Joue le rôle de l'application Android.
 *
 *   npm run app CODE                            échange le code contre un jeton
 *   npm run app                                 liste les agents
 *   npm run app AGENT-001 ping                  envoie une commande et attend le résultat
 *   npm run app AGENT-001 ping host=1.1.1.1     avec un paramètre
 */
const { call, identity } = require('./lib/client')
const { unlock, signCommand } = require('./lib/phone-key')

async function main([first, cmdId, ...rest]) {
  const pairing = first && !first.startsWith('AGENT-')
  const { token, name, device_id, private_key } = await identity('application', pairing ? first : undefined)

  if (!cmdId) {
    console.log(`\n  ${name} (${device_id})\n`)
    const { agents } = await call('/agents', { token })
    if (!agents.length) console.log('  This phone sees no PC yet: give it rights in the dashboard.')
    for (const agent of agents) console.log(`  ${agent.device_id}  ${agent.status.padEnd(8)} ${agent.name}`)
    return
  }

  const parameters = Object.fromEntries(rest.map((pair) => {
    const split = pair.indexOf('=')
    return [pair.slice(0, split), pair.slice(split + 1)]
  }))
  await unlock((route, body) => call(route, { token, method: 'POST', body }), { device_id, private_key }, first)
  const send = (cmd_id, parameters) => call('/commands', { token, method: 'POST', body: signCommand(private_key, { agent_id: first, cmd_id, parameters }) })
  // L'agent simulé approuve tout de suite ; un vrai PC ouvre sa fenêtre.
  await send('trust_phone', { name })
  let command = await send(cmdId, parameters)
  console.log(`  ${command.request_id}  ${command.status}`)

  while (command.status === 'waiting' || command.status === 'running') {
    await new Promise((resolve) => setTimeout(resolve, 300))
    command = await call(`/commands/${command.request_id}`, { token })
  }
  if (command.result?.data) command.result.data = `(${command.result.data.length} Base64 characters)`
  console.log(`  ${command.status} in ${command.finished_at - command.created_at} ms`)
  console.log(command.status === 'done' ? command.result : command.error)
}

main(process.argv.slice(2)).catch((error) => {
  console.error(error.message)
  process.exit(1)
})
