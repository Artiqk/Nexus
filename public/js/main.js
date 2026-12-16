/** Point d'entrée du tableau de bord : branche le flux du serveur sur les vues. */
import { state, on, changed, isActive } from './core/state.js'
import { connect } from './core/stream.js'
import { renderActivity } from './views/activity.js'
import { renderHeader } from './views/header.js'
import { renderInspector } from './views/inspector/index.js'
import { renderMap } from './views/map.js'
import { renderPairing } from './views/pairing.js'
import { renderTerminal } from './views/terminal.js'

on('change', () => {
  renderHeader()
  renderMap()
  renderActivity()
  renderTerminal()
  renderInspector()
  renderPairing()
})

// Fait avancer les durées affichées, plus souvent tant qu'une commande est en cours.
setInterval(changed, 1000)
setInterval(() => { if (state.commands.some(isActive)) changed() }, 100)

renderHeader()
connect()
