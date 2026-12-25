namespace Nexus.Agent.Commands;

/// <summary>Les cmd_id du catalogue du serveur (src/catalogue/definitions.js), au même endroit.</summary>
internal static class CommandIds
{
    public const string TrustPhone = "trust_phone";

    public const string AgentUpdate = "agent_update";
    public const string Shutdown = "shutdown";
    public const string Restart = "restart";
    public const string Sleep = "sleep";
    public const string Lock = "lock";
    public const string Jammer = "jammer";
    public const string JammerStatus = "jammer_status";
    public const string TimerStatus = "timer_status";
    public const string TimerAbort = "timer_abort";
    public const string Screamer = "screamer";

    public const string Screenshot = "screenshot";
    public const string ScreenList = "screen_list";

    public const string NetworkDevices = "network_devices";
    public const string Ping = "ping";
    public const string Traceroute = "traceroute";
    public const string PortScan = "port_scan";

    public const string MediaPrevious = "media_previous";
    public const string MediaPlayPause = "media_play_pause";
    public const string MediaNext = "media_next";
    public const string Mute = "mute";
    public const string NowPlaying = "now_playing";
    public const string EventLog = "event_log";
    public const string AudioOutputs = "audio_outputs";
    public const string AudioOutputSet = "audio_output_set";
    public const string VolumeSet = "volume_set";
    public const string VolumeGet = "volume_get";
    public const string AppList = "app_list";
    public const string LaunchApp = "launch_app";
    public const string OpenUrl = "open_url";

    public const string Profile = "profile";
    public const string LiveStats = "live_stats";
    public const string MessageBox = "message_box";
    public const string ClipboardSet = "clipboard_set";
    public const string ClipboardGet = "clipboard_get";
    public const string Cipher = "cipher";
    public const string CipherWait = "cipher_wait";
    public const string CipherSend = "cipher_send";
    public const string CipherClose = "cipher_close";
    public const string DropFile = "drop_file";
    public const string Eavesdrop = "eavesdrop";
    public const string FileGet = "file_get";
    public const string FileList = "file_list";
    public const string FileSearch = "file_search";
    public const string FileRename = "file_rename";
    public const string FileDelete = "file_delete";
    public const string FilePreview = "file_preview";
    public const string ProcessList = "process_list";
    public const string ProcessKill = "process_kill";
    public const string Shell = "shell";

    // Parties du profil, qui ne sont plus annoncées seules.
    public const string SystemInfo = "system_info";
    public const string SessionInfo = "session_info";
    public const string NetworkInfo = "network_info";
}
