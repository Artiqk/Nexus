/**
 * La liste fermée des commandes. C'est le fichier à modifier pour en ajouter une.
 *
 * Seuls cmd_id, category, label et icon sont obligatoires : index.js complète le
 * reste avec des valeurs par défaut. Le sens de chaque champ est décrit dans
 * CommandDefinition (types.d.ts).
 */

/** @import { Category, CommandDefinition, ParameterDefinition } from '../types' */

const SECOND = 1000

/** @type {Pick<ParameterDefinition, 'name' | 'type' | 'label' | 'placeholder' | 'max'>} */
const HOST = { name: 'host', type: 'host', label: 'Host', placeholder: '192.168.1.1 or example.com', max: 253 }

/** @type {Category[]} */
const categories = [
  { id: 'power', label: 'Power', icon: 'power' },
  { id: 'desktop', label: 'Desktop', icon: 'computer' },
  { id: 'network', label: 'Network', icon: 'discovery' },
  { id: 'diagnostics', label: 'Diagnostics', icon: 'diagnostics' },
  { id: 'audio', label: 'Audio', icon: 'audio_high' },
  { id: 'profiler', label: 'Profile', icon: 'profiler' },
  { id: 'message', label: 'Message', icon: 'message' },
  { id: 'terminal', label: 'Terminal', icon: 'shell' },
  { id: 'lock', label: 'Lock', icon: 'lock' },
  { id: 'media', label: 'Media', icon: 'provisoires/media' },
  { id: 'applications', label: 'Applications', icon: 'provisoires/apps' },
]

/** @type {(Pick<CommandDefinition, 'cmd_id' | 'category' | 'label' | 'icon'> & Partial<CommandDefinition>)[]} */
const commands = [
  { cmd_id: 'shutdown', category: 'power', label: 'Shut down', icon: 'power', confirm: true },
  { cmd_id: 'restart', category: 'power', label: 'Restart', icon: 'reboot', confirm: true },
  { cmd_id: 'sleep', category: 'power', label: 'Sleep', icon: 'sleep', confirm: true },

  { cmd_id: 'screenshot', category: 'desktop', label: 'Screenshot', icon: 'screenshot', timeout: 20 * SECOND, volatile: true },
  { cmd_id: 'live_feed', category: 'desktop', label: 'Live screen', icon: 'live_desktop', planned: true },

  // Appareils du réseau local du PC (son propre sous-réseau privé seulement), sans sonder de port.
  { cmd_id: 'network_devices', category: 'network', label: 'Network scan', icon: 'spider', timeout: 30 * SECOND },

  {
    cmd_id: 'ping', category: 'diagnostics', label: 'Ping', icon: 'ping', timeout: 15 * SECOND,
    parameters: [{ ...HOST, required: false, hint: 'Empty: only checks that the agent responds.' }],
  },
  {
    cmd_id: 'traceroute', category: 'diagnostics', label: 'Traceroute', icon: 'traceroute', timeout: 90 * SECOND,
    // Sans hôte : la route jusqu'à l'appareil qui envoie la commande (le téléphone, le navigateur).
    parameters: [{ ...HOST, required: false, fallback: 'sender', hint: 'Empty: traces the route back to this device.' }],
  },
  // Liste les ports ouverts du PC lui-même : l'agent ne sonde aucune autre machine.
  { cmd_id: 'port_scan', category: 'diagnostics', label: 'Port scan', icon: 'spying', timeout: 20 * SECOND },

  { cmd_id: 'mute', category: 'audio', label: 'Mute', icon: 'audio_mute' },
  { cmd_id: 'volume_down', category: 'audio', label: 'Volume down', icon: 'audio_low' },
  { cmd_id: 'volume_up', category: 'audio', label: 'Volume up', icon: 'audio_high' },

  // Tout le profil d'un coup : système, session et réseau.
  { cmd_id: 'profile', category: 'profiler', label: 'Profiler', icon: 'profiler', timeout: 15 * SECOND },
  // Mesures instantanées pour les jauges de l'application, interrogée toutes les secondes.
  { cmd_id: 'live_stats', category: 'profiler', label: 'Live HUD', icon: 'hud', timeout: 5 * SECOND },

  {
    cmd_id: 'message_box', category: 'message', label: 'Show a message', icon: 'popup',
    parameters: [{ name: 'text', type: 'string', label: 'Message', required: true, max: 500 }],
  },

  // Désactivée par défaut côté agent : voir « Règles pour l'agent » dans docs/PROTOCOLE.md.
  {
    cmd_id: 'shell', category: 'terminal', label: 'Shell command', icon: 'cmd', timeout: 60 * SECOND, confirm: true,
    parameters: [{ name: 'command', type: 'string', label: 'Command', required: true, max: 2000 }],
  },

  { cmd_id: 'lock', category: 'lock', label: 'Lock', icon: 'lock' },

  { cmd_id: 'media_previous', category: 'media', label: 'Previous track', icon: 'provisoires/media_previous' },
  { cmd_id: 'media_play_pause', category: 'media', label: 'Play or pause', icon: 'provisoires/media_play_pause' },
  { cmd_id: 'media_next', category: 'media', label: 'Next track', icon: 'provisoires/media_next' },

  {
    cmd_id: 'launch_app', category: 'applications', label: 'Launch an app', icon: 'provisoires/apps', timeout: 20 * SECOND,
    parameters: [{ name: 'app_id', type: 'app', label: 'Application', required: true }],
  },
]

module.exports = { categories, commands }
