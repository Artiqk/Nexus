/**
 * La liste fermée des commandes. C'est le fichier à modifier pour en ajouter une.
 *
 * Seuls cmd_id, category, label et icon sont obligatoires : index.js complète le
 * reste avec des valeurs par défaut. Le sens de chaque champ est décrit dans
 * CommandDefinition (types.d.ts).
 */

/** @import { Category, CommandDefinition, ParameterDefinition } from '../types' */

const { SECOND, FILE_BASE64_MAX, CIPHER_SEALED_MAX, CLIPBOARD_CHARS_MAX, PATH_CHARS_MAX, PROCESS_NAME_CHARS_MAX } = require('../shared/limits')

/** @type {Pick<ParameterDefinition, 'name' | 'type' | 'label' | 'placeholder' | 'max'>} */
const HOST = { name: 'host', type: 'host', label: 'Host', placeholder: '192.168.1.1 or example.com', max: 253 }
/** @type {Pick<ParameterDefinition, 'name' | 'type' | 'max'>} */
const PATH = { name: 'path', type: 'path', max: PATH_CHARS_MAX }

/** @type {ParameterDefinition} */
const CHAT = { name: 'chat', type: 'string', label: 'Chat', required: true, max: 40 }
/** Le rang d'un message de SEC_CHAT. @type {Omit<ParameterDefinition, 'name'>} */
const COUNT = { type: 'string', label: 'Number', required: true, max: 9 }

/** @type {Category[]} */
const categories = [
  { id: 'power', label: 'Power', icon: 'standby' },
  { id: 'network', label: 'Network', icon: 'router' },
  { id: 'intel', label: 'Intel', icon: 'spider' },
  { id: 'media', label: 'Media', icon: 'play' },
  { id: 'prank', label: 'Prank', icon: 'prank' },
]

/**
 * Minuterie d'alimentation : vide, la commande agit tout de suite ; sinon dans ce nombre de minutes.
 * @type {ParameterDefinition}
 */
const DELAY = { name: 'delay', type: 'minutes', label: 'Delay', required: false, max: 3, hint: 'Minutes, 5 to 180. Empty: right now.' }

/** @type {(Pick<CommandDefinition, 'cmd_id' | 'category' | 'label' | 'icon'> & Partial<CommandDefinition>)[]} */
const commands = [
  { cmd_id: 'shutdown', routine: true, category: 'power', label: 'Shut down', icon: 'power', confirm: true, parameters: [DELAY] },
  { cmd_id: 'restart', routine: true, category: 'power', label: 'Restart', icon: 'reboot', confirm: true, parameters: [DELAY] },
  { cmd_id: 'sleep', routine: true, category: 'power', label: 'Sleep', icon: 'sleep', confirm: true, parameters: [DELAY] },
  // La minuterie en cours (une seule par PC) et son annulation. Cachées : l'application les
  // appelle depuis les cartes d'alimentation.
  { cmd_id: 'timer_status', rights: ['shutdown', 'restart', 'sleep'], category: 'power', label: 'Power timer', icon: 'power', timeout: 5 * SECOND, volatile: true, hidden: true },
  { cmd_id: 'timer_abort', rights: ['shutdown', 'restart', 'sleep'], category: 'power', label: 'Abort the power timer', icon: 'power', hidden: true },
  { cmd_id: 'lock', routine: true, category: 'power', label: 'Lock', icon: 'lock' },
  // Une fenêtre de l'agent couvre tous les écrans : noir, faux écran bleu ou fausse mise à jour. Tenue
  // pour lancer ; « off » l'arrête, jammer_status (cachée) dit ce qui est affiché.
  {
    cmd_id: 'jammer', category: 'power', label: 'Jammer', icon: 'jammer', confirm: true,
    parameters: [
      { name: 'duration', type: 'minutes', label: 'Duration', required: false, max: 3, hint: 'Minutes, 5 to 180. Empty: until you stop it.' },
      { name: 'mode', type: 'jam', label: 'Mode', required: false, hint: 'blackout, bsod, update or off. Empty: blackout, or off if it is on.' },
    ],
  },
  { cmd_id: 'jammer_status', rights: ['jammer'], category: 'power', label: 'Jammer status', icon: 'jammer', timeout: 5 * SECOND, volatile: true, hidden: true },

  // Remplace l'agent par la version signée déposée sur le serveur. Cachée : l'application ne la montre
  // que si le PC a une version de retard (« update » dans /agents). La version est celle vue sur le téléphone.
  {
    cmd_id: 'agent_update', category: 'power', label: 'Update', icon: 'update', confirm: true, timeout: 600 * SECOND, hidden: true,
    parameters: [{ name: 'version', type: 'string', label: 'Version', required: true, max: 20 }],
  },

  // Les écrans du PC, pour choisir lesquels capturer. Cachée : plus de catégorie Screen.
  { cmd_id: 'screen_list', rights: ['screenshot'], category: 'intel', label: 'Screens', icon: 'screen', timeout: 5 * SECOND, hidden: true },
  // Pas encore disponible : cachée tant qu'elle n'existe pas.
  { cmd_id: 'live_feed', category: 'intel', label: 'Live screen', icon: 'live_desktop', planned: true, hidden: true },

  // Appareils du réseau local du PC (son propre sous-réseau privé seulement), sans sonder de port.
  { cmd_id: 'network_devices', category: 'network', label: 'Network scan', tag: 'DISCOVER', icon: 'devices', timeout: 30 * SECOND },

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
  { cmd_id: 'port_scan', category: 'network', label: 'Port scan', tag: 'SMAP', icon: 'spying', timeout: 20 * SECOND },

  // SEC_CHAT : une discussion chiffrée de bout en bout entre le téléphone et la personne au PC. Le serveur
  // ne fait que passer des messages qu'il ne peut pas lire (« Discussion chiffrée » dans docs/PROTOCOLE.md).
  // Cachée : l'application iPhone la montre elle-même, Android n'a pas de page pour elle.
  {
    cmd_id: 'cipher', category: 'network', label: 'Secure chat', tag: 'SEC_CHAT', icon: 'cipher', volatile: true, hidden: true,
    parameters: [{ name: 'offer', type: 'string', label: 'Key', required: true, max: 200 }],
  },
  // Répond dès que le PC a écrit, ou au bout de 20 s sans rien.
  {
    cmd_id: 'cipher_wait', rights: ['cipher'], category: 'network', label: 'Secure chat, waiting', icon: 'cipher', timeout: 30 * SECOND, volatile: true, hidden: true,
    parameters: [CHAT, { ...COUNT, name: 'after' }],
  },
  {
    cmd_id: 'cipher_send', rights: ['cipher'], category: 'network', label: 'Secure chat, message', icon: 'cipher', volatile: true, hidden: true,
    parameters: [CHAT, { ...COUNT, name: 'n' }, { name: 'sealed', type: 'string', label: 'Message', required: true, max: CIPHER_SEALED_MAX, private: true }],
  },
  { cmd_id: 'cipher_close', rights: ['cipher'], category: 'network', label: 'Secure chat, line cut', icon: 'cipher', volatile: true, hidden: true, parameters: [CHAT] },

  // L'ordre du fichier est celui des menus : les pistes d'abord (une rangée), puis le son.
  { cmd_id: 'media_previous', routine: true, category: 'media', label: 'Previous track', tag: 'PREVIOUS', icon: 'media_previous' },
  { cmd_id: 'media_play_pause', routine: true, category: 'media', label: 'Play or pause', tag: 'PLAY_PAUSE', icon: 'media_play_pause' },
  { cmd_id: 'media_next', routine: true, category: 'media', label: 'Next track', tag: 'NEXT', icon: 'media_next' },
  { cmd_id: 'mute', routine: true, category: 'media', label: 'Mute', icon: 'audio_mute' },
  // Un niveau exact, de 0 à 100 : un seul envoi au lieu d'un appui par tranche de 5 %.
  {
    cmd_id: 'volume_set', routine: true, category: 'media', label: 'Volume', icon: 'audio_high',
    parameters: [{ name: 'level', type: 'percent', label: 'Level', required: true, max: 3 }],
  },
  // Lit le niveau actuel, pour placer le curseur de l'application. Cachée.
  { cmd_id: 'volume_get', rights: ['volume_set', 'mute'], category: 'media', label: 'Read volume', icon: 'audio_high', hidden: true },
  // Ce que Windows montre dans ses contrôles média, pour le bandeau de l'onglet Media. Cachée.
  { cmd_id: 'now_playing', rights: ['media_previous', 'media_play_pause', 'media_next'], category: 'media', label: 'Now playing', icon: 'audio_high', timeout: 5 * SECOND, volatile: true, hidden: true },
  // Les sorties audio du PC, puis le choix de celle par défaut (la carte OUTPUT de l'application).
  { cmd_id: 'audio_outputs', rights: ['audio_output_set'], category: 'media', label: 'Audio outputs', icon: 'audio_output', timeout: 5 * SECOND, volatile: true, hidden: true },
  {
    cmd_id: 'audio_output_set', routine: true, category: 'media', label: 'Audio output', tag: 'OUTPUT', icon: 'audio_output', timeout: 10 * SECOND,
    parameters: [{ name: 'id', type: 'audio_device', label: 'Output', required: true, max: 200 }],
  },

  // Tout le profil d'un coup : système, session et réseau.
  { cmd_id: 'profile', category: 'intel', label: 'Profiler', icon: 'profiler', timeout: 15 * SECOND },
  // Les 7 derniers jours du PC (démarrages, arrêts, veilles, plantages, mises à jour), pour la
  // page \\LOGS du Profiler. Cachée ; jamais écrite sur le disque (noms de programmes, utilisateur).
  { cmd_id: 'event_log', rights: ['profile'], category: 'intel', label: 'Event log', icon: 'logs', timeout: 15 * SECOND, volatile: true, hidden: true },
  // Mesures instantanées pour les jauges en direct du Profiler, interrogée toutes les secondes.
  // Cachée : elle n'apparaît pas comme une commande dans les menus.
  { cmd_id: 'live_stats', rights: ['profile'], category: 'intel', label: 'Live stats', icon: 'hud', timeout: 5 * SECOND, hidden: true },

  // Écoute en direct du micro du PC, interrogée en continu par l'application (comme live_stats) :
  // chaque appel rend un court extrait. volatile : l'audio n'est jamais écrit dans l'historique
  // du serveur.
  {
    cmd_id: 'eavesdrop', sensitive: true, category: 'intel', label: 'Eavesdrop', icon: 'microphone', timeout: 10 * SECOND, volatile: true,
  },

  // Le presse-papiers, dans les deux sens. Le texte n'est jamais gardé : seule sa longueur
  // va dans l'historique, et la lecture reste en mémoire.
  {
    cmd_id: 'clipboard_set', sensitive: true, routine: true, category: 'intel', label: 'Clipboard', icon: 'clipboard',
    parameters: [{ name: 'text', type: 'string', label: 'Text', required: true, max: CLIPBOARD_CHARS_MAX, private: true }],
  },
  { cmd_id: 'clipboard_get', rights: ['clipboard_set'], category: 'intel', label: 'Read clipboard', icon: 'clipboard', volatile: true, hidden: true },

  // TRANSFER, du téléphone vers le PC : le fichier est enregistré dans Téléchargements\NEXUS.
  // Son contenu n'est jamais écrit sur le disque du serveur : voir « Fichiers » dans docs/PROTOCOLE.md.
  {
    cmd_id: 'drop_file', sensitive: true, inside: 'file_list', category: 'intel', label: 'Transfer', icon: 'transfer', timeout: 120 * SECOND, hidden: true,
    parameters: [
      { name: 'name', type: 'string', label: 'File name', required: true, max: 200 },
      { name: 'data', type: 'file', label: 'File', required: true, max: FILE_BASE64_MAX },
      // Depuis FILES : le dossier ouvert ; vide, Téléchargements\NEXUS
      { ...PATH, label: 'Folder', required: false },
    ],
  },
  // TRANSFER, du PC vers le téléphone : l'application télécharge les octets à part (download).
  {
    cmd_id: 'file_get', rights: ['drop_file'], category: 'intel', label: 'Get a file', icon: 'transfer', timeout: 300 * SECOND, volatile: true, download: true, hidden: true,
    parameters: [{ ...PATH, label: 'File', required: true }],
  },

  // Navigateur de fichiers, limité au dossier de l'utilisateur. Les noms ne sont jamais gardés.
  {
    cmd_id: 'file_list', sensitive: true, category: 'intel', label: 'Files', icon: 'files', timeout: 15 * SECOND, volatile: true,
    parameters: [{ ...PATH, label: 'Folder', required: false, placeholder: 'empty for your user folder' }],
  },
  // Recherche par nom dans un dossier et ses sous-dossiers (50 résultats, 8 s au plus).
  {
    cmd_id: 'file_search', rights: ['file_list'], category: 'intel', label: 'Search files', icon: 'files', timeout: 15 * SECOND, volatile: true, hidden: true,
    parameters: [{ ...PATH, label: 'Folder', required: false }, { name: 'query', type: 'string', label: 'Name', required: true, max: 100 }],
  },
  {
    cmd_id: 'file_rename', rights: ['file_list'], category: 'intel', label: 'Rename a file', icon: 'files', timeout: 15 * SECOND, volatile: true, hidden: true,
    parameters: [{ ...PATH, label: 'File', required: true }, { name: 'name', type: 'string', label: 'New name', required: true, max: 200 }],
  },
  // Vers la Corbeille, jamais d'effacement définitif.
  {
    cmd_id: 'file_delete', rights: ['file_list'], category: 'intel', label: 'Delete a file', icon: 'files', timeout: 30 * SECOND, volatile: true, hidden: true,
    parameters: [{ ...PATH, label: 'File', required: true }],
  },
  // Le contenu d'un fichier, pour le lire sans l'enregistrer : début d'un texte, ou image.
  {
    cmd_id: 'file_preview', rights: ['file_list'], category: 'intel', label: 'Open a file', icon: 'files', timeout: 60 * SECOND, volatile: true, download: true, hidden: true,
    parameters: [{ ...PATH, label: 'File', required: true }],
  },

  // Le PC connaît-il ce téléphone ? Avec « name », l'agent ouvre sa fenêtre d'approbation (2 min
  // au plus) et répond une fois le choix fait. La seule commande acceptée d'un téléphone inconnu.
  {
    cmd_id: 'trust_phone', rights: [], category: 'intel', label: 'Approve this phone', icon: 'phone', timeout: 130 * SECOND, hidden: true,
    parameters: [{ name: 'name', type: 'string', label: 'Phone name', required: false, max: 60 }],
  },

  // Les programmes ouverts, regroupés par nom. Fermer un programme les ferme tous.
  { cmd_id: 'process_list', sensitive: true, inside: 'profile', category: 'intel', label: 'Processes', icon: 'processes', timeout: 15 * SECOND },
  {
    cmd_id: 'process_kill', rights: ['process_list'], category: 'intel', label: 'Kill a process', icon: 'processes', timeout: 15 * SECOND, hidden: true,
    parameters: [{ name: 'name', type: 'string', label: 'Program', required: true, max: PROCESS_NAME_CHARS_MAX }],
  },

  // Ni la ligne tapée ni sa sortie ne sont écrites en base (volatile, private).
  // L'agent l'arrête lui-même au bout de 10 minutes.
  // Désactivée par défaut côté agent : voir « Règles pour l'agent » dans docs/PROTOCOLE.md.
  {
    cmd_id: 'shell', sensitive: true, category: 'intel', label: 'Shell command', tag: 'SHELL', icon: 'cmd', timeout: 610 * SECOND, confirm: true, volatile: true,
    parameters: [
      { name: 'command', type: 'string', label: 'Command', required: true, max: 2000, private: true },
      // Console (app 0.16) : le dossier gardé entre deux commandes ; l'agent renvoie le nouveau dans « cwd »
      { name: 'cwd', type: 'string', label: 'Folder', required: false, max: 260, private: true },
      { name: 'shell', type: 'shell', label: 'Shell', required: false, hint: 'cmd or powershell. Empty: cmd.' },
    ],
  },

  // Dans Intel depuis 0.9.0. Sans « screens » : tous les écrans. Avec : seulement ceux-là, assemblés côte à côte.
  {
    cmd_id: 'screenshot', sensitive: true, category: 'intel', label: 'Screenshot', icon: 'screenshot', timeout: 20 * SECOND, volatile: true,
    parameters: [{ name: 'screens', type: 'screens', label: 'Screens', required: false, placeholder: 'all, or 1,2', max: 17 }],
  },
  // Les applications du menu Démarrer, pour la page LAUNCH de l'iPhone. Cachée ; jamais écrite sur le disque.
  { cmd_id: 'app_list', rights: ['launch_app'], category: 'intel', label: 'Apps', icon: 'media_launch', timeout: 15 * SECOND, volatile: true, hidden: true },
  // Dans Intel depuis 0.19.0, avec les autres commandes qui agissent sur la session du PC
  {
    cmd_id: 'launch_app', sensitive: true, routine: true, category: 'intel', label: 'Launch an app', tag: 'LAUNCH', icon: 'media_launch', timeout: 20 * SECOND,
    parameters: [{ name: 'app_id', type: 'app', label: 'Application', required: true, max: 70 }],
  },

  // PRANK, depuis 1.3.0 : ce qui se montre à la personne devant le PC. Un menu trié
  // sur l'iPhone les y range aussi (CardOrder.adoptPrank).
  {
    cmd_id: 'message_box', routine: true, category: 'prank', label: 'Whisper', icon: 'popup',
    parameters: [{ name: 'text', type: 'string', label: 'Message', required: true, max: 500 }],
  },
  {
    cmd_id: 'open_url', routine: true, category: 'prank', label: 'Open a link', tag: 'OPEN_URL', icon: 'open_url', timeout: 15 * SECOND,
    parameters: [{ name: 'url', type: 'url', label: 'Link', required: true, placeholder: 'https://…', max: 2048 }],
  },
  // Un visage et un cri sur tous les écrans, 2,6 s : se ferme seul, rien à suivre.
  {
    cmd_id: 'screamer', category: 'prank', label: 'Screamer', icon: 'screamer', confirm: true,
    parameters: [{ name: 'face', type: 'face', label: 'Face', required: false, hint: 'Empty: howler.' }],
  },
]

module.exports = { categories, commands }
