/** Tâches périodiques : expirations chaque seconde, historique ancien et sauvegarde chaque heure. */

const SECOND = 1000
const HOUR = 60 * 60 * SECOND

/**
 * @param {{
 *   devices: import('./devices').Devices,
 *   pairing: import('./pairing').Pairing,
 *   commands: import('./commands').Commands,
 *   unlocks: import('./unlocks').Unlocks,
 *   journal: import('./journal').Journal,
 *   alerts: import('./alerts').Alerts,
 *   backups: import('./backups').Backups | null,
 *   retention: number,
 * }} deps
 * @returns {() => void} à appeler pour tout arrêter
 */
function startMaintenance({ devices, pairing, commands, unlocks, journal, alerts, backups, retention }) {
  const sweep = () => {
    commands.sweep()
    pairing.sweep()
    devices.sweep()
    unlocks.sweep()
  }
  const purge = () => {
    const date = Date.now() - retention
    commands.purge(date)
    journal.purge(date)
    alerts.purge(date)
  }

  const hourly = () => {
    purge()
    backups?.run()
  }

  hourly()
  const timers = [setInterval(sweep, SECOND), setInterval(hourly, HOUR)]
  return () => timers.forEach((timer) => clearInterval(timer))
}

module.exports = { startMaintenance }
