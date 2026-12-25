/**
 * Réponses simulées de chaque commande. Rien n'est exécuté sur la machine : « Éteindre »
 * ou « Verrouiller » répondent seulement que c'est fait.
 */
const { fakeScreen } = require('./fake-screen')
const files = require('./fake-files')

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const between = (min, max) => min + Math.random() * (max - min)
const simulated = async () => { await wait(between(80, 400)); return { simulated: true } }

/** Un échec annoncé par l'agent, avec un code lisible par les clients. */
class CommandError extends Error {
  constructor(code, message) { super(message); this.code = code }
}

/**
 * Une fonction par cmd_id. Elle reçoit les paramètres et retourne le résultat.
 * Les commandes absentes d'ici (shell, live_feed) sont celles que cet agent refuse.
 *
 * @param {{ hostname: string, os: string, ip: string }} agent
 */
function createFakeCommands(agent) {
  let volume = 50
  let load = 20
  let clipboard = 'Text copied on the PC.'
  const processes = fakeProcesses()
  /** Le lecteur imaginaire : Spotify en pause au départ, comme un PC qu'on retrouve. */
  const TRACKS = ['Midnight City', 'Wait', 'Outro']
  const media = { track: 0, title: TRACKS[0], playing: false, position: 134, duration: 243, at: Date.now() }
  const outputs = [
    { id: '{0.0.0.00000000}.{6b0f3c2e-1d4a-4c55-9a51-2f1e8c7d9a01}', name: 'Headphones', adapter: 'USB Audio', kind: 'headphones' },
    { id: '{0.0.0.00000000}.{a7c2d1e4-5b6f-4a3c-8d2e-9f0a1b2c3d4e}', name: 'Speakers', adapter: 'Realtek(R) Audio', kind: 'speakers' },
    { id: '{0.0.0.00000000}.{c3d4e5f6-0718-4a29-b3c4-d5e6f7a8b9c0}', name: 'LG ULTRAGEAR', adapter: 'NVIDIA High Definition Audio', kind: 'display' },
  ]
  let output = outputs[0].id
  /** La minuterie d'alimentation, comme l'agent : une seule, la dernière remplace la précédente. */
  let timer = /** @type {{ action: string, due: number, total: number } | null} */ (null)
  /** BSOD : l'heure d'affichage du faux écran bleu, ou null. */
  let bsodSince = /** @type {number | null} */ (null)
  const bsodState = () => ({ simulated: true, up: bsodSince !== null, elapsed_s: bsodSince === null ? 0 : Math.floor((Date.now() - bsodSince) / 1000), screens: bsodSince === null ? 0 : 2 })
  async function power(action, parameters) {
    const result = await simulated()
    if (!parameters?.delay) { timer = null; return result }
    const total = Number(parameters.delay) * 60
    timer = { action, due: Date.now() + total * 1000, total }
    return { ...result, timer: describe(timer) }
  }
  function describe({ action, due, total }) {
    return { action, due: new Date(due).toISOString(), remaining_s: Math.ceil((due - Date.now()) / 1000), total_s: total }
  }
  /** Blackout : quand les écrans ont été éteints, ou null. */
  let blackout = /** @type {number | null} */ (null)
  function describeBlackout() {
    if (!blackout) return { simulated: true, screens: 'on', woken_s: null }
    return { simulated: true, screens: 'off', since: new Date(blackout).toISOString(), elapsed_s: Math.floor((Date.now() - blackout) / 1000) }
  }
  async function networkInfo() {
    await wait(between(80, 200))
    return { simulated: true, interface: 'Ethernet', ipv4: agent.ip, gateway: '192.168.1.1', dns: '192.168.1.1' }
  }
  async function systemInfo() {
    await wait(between(80, 250))
    return { simulated: true, hostname: agent.hostname, os: agent.os, cpu: 'Simulated processor, 8 cores', memory_gb: 16, memory_used_percent: Math.round(between(30, 70)) }
  }
  async function sessionInfo() {
    await wait(between(80, 200))
    return { simulated: true, user: 'user', domain: 'HOME', locked: false, idle_seconds: Math.round(between(0, 600)), uptime_seconds: Math.round(between(3600, 5 * 86400)) }
  }
  return {
    shutdown: (parameters) => power('shutdown', parameters),
    restart: (parameters) => power('restart', parameters),
    sleep: (parameters) => power('sleep', parameters),
    async timer_status() {
      await wait(between(40, 120))
      if (timer && timer.due <= Date.now()) timer = null
      if (!timer) return { simulated: true, action: null }
      return { simulated: true, ...describe(timer) }
    },
    async timer_abort() {
      await wait(between(80, 200))
      if (timer && timer.due <= Date.now()) timer = null
      if (!timer) throw new CommandError('NO_TIMER', 'No power timer is set.')
      const aborted = timer.action
      timer = null
      return { simulated: true, aborted }
    },
    lock: simulated,
    bsod: async () => { await wait(between(80, 200)); bsodSince ??= Date.now(); return bsodState() },
    bsod_close: async () => { await wait(between(80, 200)); const closed = bsodSince !== null; bsodSince = null; return { simulated: true, closed } },
    bsod_status: async () => { await wait(between(40, 120)); return bsodState() },
    screamer: async () => { await wait(between(80, 200)); return { simulated: true, shown: true, screens: 2, sound: true } },
    async blackout() {
      await wait(between(80, 200))
      blackout = blackout ? null : Date.now()
      return describeBlackout()
    },
    async blackout_status() {
      await wait(between(40, 120))
      return describeBlackout()
    },
    media_previous: async () => { media.position = 0; media.at = Date.now(); return simulated() },
    async media_play_pause() {
      const now = Date.now()
      if (media.playing) media.position = Math.min(media.duration, media.position + (now - media.at) / 1000)
      media.playing = !media.playing
      media.at = now
      return simulated()
    },
    async media_next() {
      media.track = (media.track + 1) % TRACKS.length
      media.title = TRACKS[media.track]
      media.position = 0
      media.playing = true
      media.at = Date.now()
      return simulated()
    },
    mute: async () => ({ ...(await simulated()), muted: true }),
    async volume_set(parameters) {
      volume = Math.max(0, Math.min(100, Number(parameters?.level) || 0))
      return { ...(await simulated()), volume, muted: false }
    },
    volume_get: async () => ({ ...(await simulated()), volume, muted: false }),
    // Comme l'agent : seul le nom est gardé, rien n'est écrit par le simulateur.
    async drop_file(parameters) {
      await wait(between(200, 600))
      const name = String(parameters?.name ?? 'file').split(/[\\/]/).pop() || 'file'
      const size = Math.floor(String(parameters?.data ?? '').length / 4) * 3
      // Depuis FILES : le fichier apparaît dans le dossier ouvert du PC imaginaire
      if (parameters?.path) return { simulated: true, name: files.add(parameters.path, name, size), folder: parameters.path, size }
      return { simulated: true, name, folder: 'Downloads\\NEXUS', size }
    },
    message_box: async ({ text }) => ({ ...(await simulated()), text }),
    async clipboard_set({ text }) {
      clipboard = text
      return { ...(await simulated()), length: text.length }
    },
    async clipboard_get() {
      if (!clipboard) throw new CommandError('CLIPBOARD_EMPTY', 'The PC clipboard holds no text.')
      return { ...(await simulated()), text: clipboard, length: clipboard.length, truncated: false }
    },
    async file_list({ path } = {}) {
      await wait(between(150, 400))
      return { simulated: true, ...files.list(path) }
    },
    async file_search({ path, query }) {
      await wait(between(200, 600))
      return { simulated: true, ...files.search(path, query) }
    },
    async file_rename({ path, name }) {
      await wait(between(100, 300))
      return { simulated: true, ...files.rename(path, name) }
    },
    async file_delete({ path }) {
      await wait(between(200, 500))
      return { simulated: true, ...files.remove(path) }
    },
    async now_playing() {
      await wait(between(40, 150))
      if (!media.playing && media.position === 0) return { simulated: true, state: null }
      const now = Date.now()
      if (media.playing) media.position = Math.min(media.duration, media.position + (now - media.at) / 1000)
      media.at = now
      return { simulated: true, state: media.playing ? 'playing' : 'paused', app: 'Spotify', title: media.title, artist: 'M83', position_s: Math.round(media.position), duration_s: media.duration }
    },
    async audio_outputs() {
      await wait(between(60, 200))
      return { simulated: true, outputs: outputs.map((o) => ({ ...o, default: o.id === output })) }
    },
    async audio_output_set({ id }) {
      await wait(between(150, 400))
      const chosen = outputs.find((o) => o.id === id)
      if (!chosen) throw new CommandError('NO_SUCH_OUTPUT', 'This audio output is not connected any more.')
      output = id
      return { simulated: true, id, name: chosen.name }
    },
    async file_get({ path }) {
      await wait(between(600, 1500))
      return { simulated: true, ...files.get(path) }
    },
    async file_preview({ path }) {
      await wait(between(300, 800))
      return { simulated: true, ...files.preview(path) }
    },
    async process_list() {
      await wait(between(500, 700)) // l'agent mesure le processeur sur une demi-seconde
      for (const program of processes) program.cpu_percent = Math.round(Math.max(0, program.cpu_percent + between(-1.5, 1.5)) * 10) / 10
      return { simulated: true, processes: [...processes].sort((a, b) => b.cpu_percent - a.cpu_percent) }
    },
    async process_kill({ name }) {
      await wait(between(200, 500))
      const index = processes.findIndex((program) => program.name.toLowerCase() === name.toLowerCase())
      if (index < 0) throw new CommandError('NO_SUCH_PROCESS', `${name} is not running.`)
      if (!processes[index].killable) throw new CommandError('NOT_KILLABLE', `${name} is part of Windows.`)
      const [killed] = processes.splice(index, 1)
      return { simulated: true, name: killed.name, killed: killed.count, remaining: 0 }
    },
    app_list: async () => ({ ...(await simulated()), apps: startMenu }),
    async launch_app({ app_id }) {
      await wait(between(400, 900))
      const program = app_id.startsWith('run:') ? app_id.slice(4) : null
      if (program && !['calc.exe', 'notepad.exe', 'mspaint.exe'].includes(program.toLowerCase())) throw new CommandError('UNKNOWN_PROGRAM', `${program} was not found on this PC.`)
      return { simulated: true, app_id, name: program ?? startMenu.find((app) => app.id === app_id)?.name ?? app_id }
    },
    open_url: async ({ url }) => ({ ...(await simulated()), url }),

    async ping({ host }) {
      if (!host) return { reply: 'pong' }
      await wait(between(300, 900))
      return { simulated: true, host, sent: 4, received: 4, average_ms: Math.round(between(8, 40)) }
    },
    async traceroute({ host }) {
      if (host.startsWith('10.')) { await wait(between(2000, 4000)); throw new CommandError('HOST_UNREACHABLE', `${host} is not responding.`) }
      const hops = ['192.168.1.1', '10.12.0.1', '193.252.98.14', '81.253.184.82', host]
      await wait(between(1500, 3000))
      return { simulated: true, hops: hops.map((address, i) => ({ hop: i + 1, address, ms: Math.round((i + 1) * between(2, 6)) })) }
    },
    async port_scan() {
      await wait(between(500, 1800))
      return {
        simulated: true,
        open: [
          { port: 135, protocol: 'tcp', process: 'svchost.exe' },
          { port: 445, protocol: 'tcp', process: 'System' },
          { port: 5353, protocol: 'udp', process: 'chrome.exe' },
        ],
      }
    },
    async screenshot({ screens } = {}) {
      await wait(between(400, 900))
      const chosen = screens ? screens.split(',') : ['1', '2']
      if (chosen.some((n) => Number(n) > 2)) throw new CommandError('NO_SUCH_SCREEN', 'This PC has 2 screens.')
      return { simulated: true, mime: 'image/png', data: fakeScreen(320 * chosen.length, 180), screens: chosen.join(','), width: 2560 * chosen.length, height: 1440 }
    },
    screen_list: async () => ({
      ...(await simulated()),
      screens: [{ number: 1, x: 0, y: 0, width: 2560, height: 1440, primary: true }, { number: 2, x: 2560, y: 180, width: 1920, height: 1080, primary: false }],
    }),
    async event_log() {
      await wait(between(300, 900))
      const now = Date.now()
      const at = (hours, minutes = 0) => now - hours * 3_600_000 - minutes * 60_000
      const events = [
        { at: at(0, 12), kind: 'boot', title: 'Windows started', details: { SOURCE: 'Kernel-General · 12' } },
        { at: at(8, 21), kind: 'shutdown', title: 'power off · by antoine', details: { SOURCE: 'User32 · 1074', BY: 'Explorer.EXE' } },
        { at: at(11, 37), kind: 'crash', title: 'Discord.exe stopped', details: { SOURCE: 'Application Error · 1000', APP: 'Discord.exe 1.0.9175', MODULE: 'ntdll.dll', CODE: '0xc0000374' } },
        { at: at(15, 54), kind: 'update', title: 'KB5048685', details: { SOURCE: 'WindowsUpdateClient · 19', UPDATE: '2024-12 Cumulative Update for Windows 11 (KB5048685)' } },
        { at: at(19, 22), kind: 'sleep', title: 'woke up', details: { SOURCE: 'Power-Troubleshooter · 1', WOKE: '14:40' } },
        { at: at(21, 10), kind: 'sleep', title: 'went to sleep', details: { SOURCE: 'Kernel-Power · 42' } },
        { at: at(24, 19), kind: 'boot', title: 'Windows started', details: { SOURCE: 'Kernel-General · 12' } },
        { at: at(33, 26), kind: 'crash', title: 'unexpected shutdown', details: { SOURCE: 'Kernel-Power · 41' } },
        { at: at(47, 13), kind: 'update', title: 'NVIDIA driver 566.36', details: { SOURCE: 'WindowsUpdateClient · 19', UPDATE: 'NVIDIA - Display - 32.0.15.6636' } },
        { at: at(80), kind: 'boot', title: 'Windows started', details: { SOURCE: 'Kernel-General · 12' } },
      ]
      return { simulated: true, up_since: at(0, 12), crashes_7d: 2, pending_restart: true, pending_reason: 'Windows Update', events }
    },
    async profile() {
      const [system, session, network] = await Promise.all([systemInfo(), sessionInfo(), networkInfo()])
      for (const part of [system, session, network]) delete part.simulated
      return { simulated: true, system, session, network }
    },
    async live_stats() {
      await wait(between(30, 90))
      load = Math.max(3, Math.min(97, load + between(-12, 12)))
      return {
        simulated: true,
        cpu_percent: Math.round(load * 10) / 10,
        ram_used_mb: Math.round(between(7800, 9400)),
        ram_total_mb: 16384,
        net_rx_kbps: Math.round(between(20, 2400) * 10) / 10,
        net_tx_kbps: Math.round(between(5, 300) * 10) / 10,
        cpu_temp_c: Math.round(38 + load * 0.4),
      }
    },
    async network_devices() {
      await wait(between(1200, 2500))
      return {
        simulated: true,
        subnet: '192.168.1.0/24',
        scanned: '192.168.1.0/24',
        gateway: '192.168.1.1',
        devices: [
          { ip: '192.168.1.1', mac: '3C:A6:2F:10:22:01', name: 'router.lan', vendor: 'AVM', self: false },
          { ip: agent.ip, mac: '00:D8:61:4A:7B:12', name: agent.hostname.toLowerCase(), vendor: 'Micro-Star', self: true },
          { ip: '192.168.1.52', mac: 'F0:99:B6:31:0C:9E', name: 'iphone-de-marie', vendor: 'Apple', self: false },
          { ip: '192.168.1.60', mac: 'B8:27:EB:55:12:AA', name: 'raspberrypi', vendor: 'Raspberry Pi', self: false },
          { ip: '192.168.1.77', mac: '18:B4:30:2E:91:03', name: null, vendor: 'Nest Labs', self: false },
          { ip: '192.168.1.88', mac: 'A4:77:33:0F:EE:21', name: 'chromecast', vendor: 'Google', self: false },
        ],
        partial: false,
      }
    },
  }
}

/** Ce que app_list répond : les applications annoncées par fake-agent.js, puis un menu Démarrer plausible. */
const startMenu = [
  { id: 'firefox', name: 'Firefox' }, { id: 'vscode', name: 'VS Code' }, { id: 'spotify', name: 'Spotify' },
  ...['7-Zip File Manager', 'Audacity', 'Calculator', 'Discord', 'File Explorer', 'Google Chrome', 'LibreOffice Calc', 'Notepad', 'OBS Studio', 'Paint', 'Photos', 'Settings', 'Snipping Tool', 'Steam', 'Sticky Notes', 'VLC media player']
    .map((name, index) => ({ id: `start:${index.toString(16).padStart(16, '0')}`, name })),
].sort((a, b) => a.name.localeCompare(b.name))

/** Des programmes plausibles, regroupés par nom comme le fait l'agent. */
function fakeProcesses() {
  const program = (name, count, cpu_percent, ram_mb, path, killable = true) => ({ name, count, cpu_percent, ram_mb, path, killable })
  const apps = 'C:\\Program Files'
  const windows = 'C:\\Windows\\System32'
  return [
    program('chrome.exe', 14, 12.4, 1830.5, `${apps}\\Google\\Chrome\\Application\\chrome.exe`),
    program('Spotify.exe', 3, 6.1, 412.8, 'C:\\Users\\user\\AppData\\Roaming\\Spotify\\Spotify.exe'),
    program('Code.exe', 9, 3.2, 960.1, 'C:\\Users\\user\\AppData\\Local\\Programs\\Microsoft VS Code\\Code.exe'),
    program('Discord.exe', 6, 1.8, 388.0, 'C:\\Users\\user\\AppData\\Local\\Discord\\app-1.0.9200\\Discord.exe'),
    program('explorer.exe', 1, 1.1, 142.3, 'C:\\Windows\\explorer.exe'),
    program('steam.exe', 1, 0.6, 210.7, 'C:\\Program Files (x86)\\Steam\\steam.exe'),
    program('svchost.exe', 71, 2.3, 980.4, `${windows}\\svchost.exe`, false),
    program('dwm.exe', 1, 1.9, 120.5, `${windows}\\dwm.exe`, false),
    program('MsMpEng.exe', 1, 0.8, 260.2, 'C:\\ProgramData\\Microsoft\\Windows Defender\\Platform\\MsMpEng.exe', false),
    program('csrss.exe', 2, 0.2, 6.1, `${windows}\\csrss.exe`, false),
  ]
}

module.exports = { createFakeCommands }
