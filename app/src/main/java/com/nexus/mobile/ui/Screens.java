package com.nexus.mobile.ui;

import android.app.Activity;
import android.content.Intent;

import com.nexus.mobile.data.Agent;

/**
 * Commandes qui ont leur propre écran au lieu d'un résultat en une fois : le scan du
 * réseau (network_devices) et le PROFILER (profile, avec ses jauges en direct).
 */
final class Screens {

    private Screens() {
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
