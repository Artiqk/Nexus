package com.nexus.mobile.data;

/**
 * Les cmd_id du catalogue du serveur que l'application traite à part, au même endroit.
 * Toutes les autres commandes viennent du catalogue sans que l'application les connaisse.
 */
public final class CommandIds {

    public static final String PROFILE = "profile";
    public static final String EVENT_LOG = "event_log";
    public static final String LIVE_STATS = "live_stats";
    public static final String NETWORK_DEVICES = "network_devices";
    public static final String SCREEN_LIST = "screen_list";
    public static final String SCREENSHOT = "screenshot";
    public static final String EAVESDROP = "eavesdrop";
    public static final String PORT_SCAN = "port_scan";
    public static final String TRACEROUTE = "traceroute";
    public static final String VOLUME_GET = "volume_get";
    public static final String LAUNCH_APP = "launch_app";
    public static final String SHELL = "shell";
    public static final String NOW_PLAYING = "now_playing";
    public static final String AUDIO_OUTPUTS = "audio_outputs";
    public static final String AUDIO_OUTPUT_SET = "audio_output_set";
    public static final String VOLUME_SET = "volume_set";
    public static final String FILE_SEARCH = "file_search";
    public static final String FILE_RENAME = "file_rename";
    public static final String FILE_DELETE = "file_delete";
    /** La minuterie d'alimentation (shutdown, restart, sleep avec « delay »). */
    public static final String TIMER_STATUS = "timer_status";
    public static final String TIMER_ABORT = "timer_abort";
    /** BSOD : le faux écran bleu, sa fermeture et son état. */
    public static final String BSOD = "bsod";
    public static final String BSOD_CLOSE = "bsod_close";
    public static final String BSOD_STATUS = "bsod_status";
    /** SCREAMER : un visage et un cri sur le PC, qui se ferme seul. */
    public static final String SCREAMER = "screamer";
    /** BLACKOUT : la bascule des écrans du PC, et leur état. */
    public static final String BLACKOUT = "blackout";
    public static final String BLACKOUT_STATUS = "blackout_status";

    /** Demande au PC s'il connaît ce téléphone ; avec « name », ouvre sa fenêtre d'approbation. */
    public static final String TRUST_PHONE = "trust_phone";
    /** CLIPBOARD : du téléphone vers le PC (la tuile), et l'inverse. */
    public static final String CLIPBOARD_SET = "clipboard_set";
    public static final String CLIPBOARD_GET = "clipboard_get";
    /** TRANSFER : du téléphone vers le PC (la tuile). L'inverse passe par le navigateur. */
    public static final String DROP_FILE = "drop_file";
    public static final String FILE_GET = "file_get";
    /** FILES : le navigateur du dossier de l'utilisateur, et l'ouverture d'un fichier. */
    public static final String FILE_LIST = "file_list";
    public static final String FILE_PREVIEW = "file_preview";
    /** PROCESSES : la liste des programmes, et leur fermeture. */
    public static final String PROCESS_LIST = "process_list";
    public static final String PROCESS_KILL = "process_kill";

    /** La catégorie des commandes qui coupent le PC (une phrase de plus à la confirmation). */
    public static final String POWER_CATEGORY = "power";

    private CommandIds() {
    }
}
