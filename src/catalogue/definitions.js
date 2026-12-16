/**
 * La liste fermée des commandes. C'est le fichier à modifier pour en ajouter une.
 *
 * Seuls cmd_id, category, label et icon sont obligatoires : index.js complète le
 * reste avec des valeurs par défaut. Le sens de chaque champ est décrit dans
 * CommandDefinition (types.d.ts).
 */

/** @import { Category, CommandDefinition, ParameterDefinition } from '../types' */

const SECOND = 1000
/** 25 Mo une fois décodés, soit 4 caractères base64 pour 3 octets. */
const FILE_BYTES_MAX = 25 * 1024 * 1024
const FILE_BASE64_MAX = Math.ceil(FILE_BYTES_MAX / 3) * 4

/** @type {Pick<ParameterDefinition, 'name' | 'type' | 'label' | 'placeholder' | 'max'>} */
const HOST = { name: 'host', type: 'host', label: 'Host', placeholder: '192.168.1.1 or example.com', max: 253 }

/** @type {Category[]} */
const categories = [
  { id: 'power', label: 'Power', icon: 'power' },
  { id: 'screen', label: 'Screen', icon: 'screen' },
  { id: 'network', label: 'Network', icon: 'spider' },
  { id: 'intel', label: 'Intel', icon: 'profiler' },
  { id: 'media', label: 'Media', icon: 'play' },
]

/** @type {(Pick<CommandDefinition, 'cmd_id' | 'category' | 'label' | 'icon'> & Partial<CommandDefinition>)[]} */
const commands = [
  { cmd_id: 'shutdown', category: 'power', label: 'Shut down', icon: 'power', confirm: true },
  { cmd_id: 'restart', category: 'power', label: 'Restart', icon: 'reboot', confirm: true },
  { cmd_id: 'sleep', category: 'power', label: 'Sleep', icon: 'sleep', confirm: true },
  { cmd_id: 'lock', category: 'power', label: 'Lock', icon: 'lock' },

  // Sans « screens » : tous les écrans. Avec : seulement ceux-là, assemblés côte à côte.
  {
    cmd_id: 'screenshot', category: 'screen', label: 'Screenshot', icon: 'screenshot', timeout: 20 * SECOND, volatile: true,
    parameters: [{ name: 'screens', type: 'screens', label: 'Screens', required: false, placeholder: 'all, or 1,2', max: 17 }],
  },
  // Les écrans du PC, pour choisir lesquels capturer. Cachée.
  { cmd_id: 'screen_list', category: 'screen', label: 'List screens', icon: 'screen', timeout: 5 * SECOND, hidden: true },
  { cmd_id: 'live_feed', category: 'screen', label: 'Live screen', icon: 'live_desktop', planned: true },

  // Appareils du réseau local du PC (son propre sous-réseau privé seulement), sans sonder de port.
  { cmd_id: 'network_devices', category: 'network', label: 'Network scan', icon: 'spider', timeout: 30 * SECOND },

  {
    cmd_id: 'ping', category: 'network', label: 'Ping', icon: 'ping', timeout: 15 * SECOND,
    parameters: [{ ...HOST, required: false, hint: 'Empty: only checks that the agent responds.' }],
  },
  {
    cmd_id: 'traceroute', category: 'network', label: 'Traceroute', icon: 'traceroute', timeout: 90 * SECOND,
    // Sans hôte : la route jusqu'à l'appareil qui envoie la commande (le téléphone, le navigateur).
    parameters: [{ ...HOST, required: false, fallback: 'sender', hint: 'Empty: traces the route back to this device.' }],
  },
  // Liste les ports ouverts du PC lui-même : l'agent ne sonde aucune autre machine.
  { cmd_id: 'port_scan', category: 'network', label: 'Port scan', icon: 'spying', timeout: 20 * SECOND },

  // L'ordre du fichier est celui des menus : les pistes d'abord (une rangée), puis le son.
  { cmd_id: 'media_previous', category: 'media', label: 'Previous track', icon: 'provisoires/media_previous' },
  { cmd_id: 'media_play_pause', category: 'media', label: 'Play or pause', icon: 'provisoires/media_play_pause' },
  { cmd_id: 'media_next', category: 'media', label: 'Next track', icon: 'provisoires/media_next' },
  { cmd_id: 'mute', category: 'media', label: 'Mute', icon: 'audio_mute' },
  // Un niveau exact, de 0 à 100 : un seul envoi au lieu d'un appui par tranche de 5 %.
  {
    cmd_id: 'volume_set', category: 'media', label: 'Volume', icon: 'audio_high',
    parameters: [{ name: 'level', type: 'percent', label: 'Level', required: true, max: 3 }],
  },
  // Lit le niveau actuel, pour placer le curseur de l'application. Cachée.
  { cmd_id: 'volume_get', category: 'media', label: 'Read volume', icon: 'audio_high', hidden: true },

  // Tout le profil d'un coup : système, session et réseau.
  { cmd_id: 'profile', category: 'intel', label: 'Profiler', icon: 'profiler', timeout: 15 * SECOND },
  // Mesures instantanées pour les jauges en direct du Profiler, interrogée toutes les secondes.
  // Cachée : elle n'apparaît pas comme une commande dans les menus.
  { cmd_id: 'live_stats', category: 'intel', label: 'Live stats', icon: 'hud', timeout: 5 * SECOND, hidden: true },

  {
    cmd_id: 'message_box', category: 'intel', label: 'Whisper', icon: 'popup',
    parameters: [{ name: 'text', type: 'string', label: 'Message', required: true, max: 500 }],
  },

  // Un fichier du téléphone, enregistré dans Téléchargements\NEXUS du PC. Son contenu n'est
  // jamais écrit sur le disque du serveur : voir « Fichiers » dans docs/PROTOCOLE.md.
  {
    cmd_id: 'drop_file', category: 'intel', label: 'Drop', icon: 'transfer', timeout: 120 * SECOND,
    parameters: [
      { name: 'name', type: 'string', label: 'File name', required: true, max: 200 },
      { name: 'data', type: 'file', label: 'File', required: true, max: FILE_BASE64_MAX },
    ],
  },

  // Désactivée par défaut côté agent : voir « Règles pour l'agent » dans docs/PROTOCOLE.md.
  {
    cmd_id: 'shell', category: 'intel', label: 'Shell command', icon: 'cmd', timeout: 60 * SECOND, confirm: true,
    parameters: [{ name: 'command', type: 'string', label: 'Command', required: true, max: 2000 }],
  },

  {
    cmd_id: 'launch_app', category: 'media', label: 'Launch an app', icon: 'provisoires/apps', timeout: 20 * SECOND,
    parameters: [{ name: 'app_id', type: 'app', label: 'Application', required: true }],
  },
]

module.exports = { categories, commands, FILE_BYTES_MAX }
