package com.nexus.mobile.ui;

import android.app.Activity;
import android.content.Intent;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;

/**
 * Commandes qui ont leur propre écran au lieu d'un résultat en une fois : le scan du réseau
 * (network_devices), le PROFILER (profile, avec ses jauges en direct), le navigateur de
 * fichiers (file_list, pour FILES et TRANSFER vers le téléphone), les programmes ouverts
 * (process_list) et la capture d'écran (screenshot). La commande tourne sur la page où on
 * l'a touchée (avec son chargeur) ; son écran ne s'ouvre qu'une fois le résultat arrivé,
 * déjà rempli (voir ready()).
 */
final class Screens {

    /** Le résultat confié à l'écran qui s'ouvre, repris une seule fois par ready(). */
    private static Command handed;

    private Screens() {
    }

    /**
     * Ouvre l'écran avec un résultat déjà reçu : il s'affiche tout de suite, sans chargeur.
     * mode, s'il est donné, précise l'usage de l'écran (FilesActivity.MODE_GET).
     */
    static boolean open(Activity activity, Agent agent, Command result, String mode) {
        handed = result;
        boolean opened = open(activity, agent, result.cmdId, mode);
        if (!opened) handed = null;
        return opened;
    }

    /** Le résultat confié pour cette commande et ce PC, ou null (l'écran lance alors la commande). */
    static Command ready(String cmdId, String agentId) {
        Command result = handed;
        handed = null;
        if (result == null || !cmdId.equals(result.cmdId) || !agentId.equals(result.agentId)) return null;
        return result;
    }

    /** Vrai si la commande ouvre son propre écran. */
    static boolean has(String cmdId) {
        return screen(cmdId) != null;
    }

    private static Class<?> screen(String cmdId) {
        switch (cmdId) {
            case CommandIds.PROFILE:
                return ProfileActivity.class;
            case CommandIds.NETWORK_DEVICES:
                return LanActivity.class;
            case CommandIds.FILE_LIST:
                return FilesActivity.class;
            case CommandIds.PROCESS_LIST:
                return ProcessesActivity.class;
            case CommandIds.PORT_SCAN:
                return PortsActivity.class;
            case CommandIds.TRACEROUTE:
                return TraceActivity.class;
            case CommandIds.SCREEN_LIST:
                return ScreensActivity.class;
            case CommandIds.SCREENSHOT:
                return ShotActivity.class;
            case CommandIds.EAVESDROP:
                return EavesdropActivity.class;
            default:
                return null;
        }
    }

    /** Ouvre l'écran de la commande et retourne vrai, ou retourne faux si elle n'en a pas. */
    static boolean open(Activity activity, Agent agent, String cmdId, String mode) {
        Class<?> screen = screen(cmdId);
        if (screen == null) return false;
        // Tous ces écrans lisent le PC sous la même clé
        Intent intent = new Intent(activity, screen).putExtra(ProfileActivity.EXTRA_ID, agent.id);
        if (mode != null) intent.putExtra(FilesActivity.EXTRA_MODE, mode);
        activity.startActivity(intent);
        return true;
    }
}
