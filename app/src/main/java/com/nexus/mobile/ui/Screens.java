package com.nexus.mobile.ui;

import android.app.Activity;
import android.content.Intent;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Command;

/**
 * Commandes qui ont leur propre écran au lieu d'un résultat en une fois : le scan du
 * réseau (network_devices) et le PROFILER (profile, avec ses jauges en direct).
 * La commande tourne sur la page où on l'a touchée (avec son chargeur) ; son écran ne
 * s'ouvre qu'une fois le résultat arrivé, déjà rempli (voir ready()).
 */
final class Screens {

    /** Le résultat confié à l'écran qui s'ouvre, repris une seule fois par ready(). */
    private static Command handed;

    private Screens() {
    }

    /** Ouvre l'écran avec un résultat déjà reçu : il s'affiche tout de suite, sans chargeur. */
    static boolean open(Activity activity, Agent agent, Command result) {
        handed = result;
        boolean opened = open(activity, agent, result.cmdId);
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
        return Profiler.COMMAND.equals(cmdId) || "network_devices".equals(cmdId);
    }

    /** Ouvre l'écran de la commande et retourne vrai, ou retourne faux si elle n'en a pas. */
    static boolean open(Activity activity, Agent agent, String cmdId) {
        Class<?> screen;
        String extra;
        if (Profiler.COMMAND.equals(cmdId)) {
            screen = ProfileActivity.class;
            extra = ProfileActivity.EXTRA_ID;
        } else if ("network_devices".equals(cmdId)) {
            screen = LanActivity.class;
            extra = LanActivity.EXTRA_ID;
        } else {
            return false;
        }
        Intent intent = new Intent(activity, screen);
        intent.putExtra(extra, agent.id);
        activity.startActivity(intent);
        return true;
    }
}
