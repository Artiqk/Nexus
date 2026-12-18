/** Tâches périodiques : expirations chaque seconde, historique ancien chaque heure. */

const SECOND = 1000
const HOUR = 60 * 60 * SECOND

/**
 * @param {{
 *   pairing: import('./pairing').Pairing,
 *   commands: import('./commands').Commands,
 *   journal: import('./journal').Journal,
 *   alerts: import('./alerts').Alerts,
 *   retention: number,
 * }} deps
 * @returns {() => void} à appeler pour tout arrêter
 */
function startMaintenance({ pairing, commands, journal, alerts, retention }) {
  const sweep = () => {
    commands.sweep()
    pairing.sweep()
  }
  const purge = () => {
    const date = Date.now() - retention
    commands.purge(date)
    journal.purge(date)
    alerts.purge(date)
  }

  purge()
  const timers = [setInterval(sweep, SECOND), setInterval(purge, HOUR)]
  return () => timers.forEach((timer) => clearInterval(timer))
}

module.exports = { startMaintenance }
