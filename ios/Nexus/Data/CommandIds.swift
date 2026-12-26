/// Les cmd_id que l'app traite à part. Toutes les autres commandes viennent du catalogue sans
/// que l'app les connaisse.
enum CommandIds {
    static let trustPhone = "trust_phone"
    static let agentUpdate = "agent_update"
    static let appList = "app_list"
    static let launchApp = "launch_app"
    static let volumeSet = "volume_set"
    static let volumeGet = "volume_get"
    static let nowPlaying = "now_playing"
    static let audioOutputs = "audio_outputs"
    static let audioOutputSet = "audio_output_set"
    static let timerStatus = "timer_status"
    static let timerAbort = "timer_abort"
    static let jammer = "jammer"
    static let jammerStatus = "jammer_status"
    static let clipboardSet = "clipboard_set"
    static let clipboardGet = "clipboard_get"
    static let dropFile = "drop_file"
    static let fileList = "file_list"
    static let fileSearch = "file_search"
    static let fileRename = "file_rename"
    static let fileDelete = "file_delete"
    static let filePreview = "file_preview"
    static let fileGet = "file_get"
    static let screenshot = "screenshot"
    static let screenList = "screen_list"
    static let shell = "shell"
    static let processList = "process_list"
    static let processKill = "process_kill"
    static let eavesdrop = "eavesdrop"
    static let cipher = "cipher"
    static let cipherWait = "cipher_wait"
    static let cipherSend = "cipher_send"
    static let cipherClose = "cipher_close"
    static let profile = "profile"
    static let networkDevices = "network_devices"
    static let portScan = "port_scan"
    static let traceroute = "traceroute"
    static let liveStats = "live_stats"
    static let eventLog = "event_log"

    /// Les pages qui montrent ce qui joue sur le PC.
    static let media: Set = ["media_previous", "media_play_pause", "media_next", "mute", volumeSet]
    /// Celles qui partent d'un toucher dans le menu.
    static let instant: Set = ["media_previous", "media_play_pause", "media_next", "mute"]
    /// Celles qu'une minuterie peut retarder.
    static let power: Set = ["shutdown", "restart", "sleep"]
}
