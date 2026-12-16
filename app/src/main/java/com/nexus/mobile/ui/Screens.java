package com.nexus.mobile.ui;

import android.app.Activity;
import android.content.Intent;

import com.nexus.mobile.data.Agent;

/**
 * Commandes qui ont leur propre écran au lieu d'un résultat en une fois : le Live HUD
 * (live_stats, mesuré en continu), le scan du réseau (network_devices) et le PROFILER
 * (profile, en trois blocs).
 */
final class Screens {

    private Screens() {
    }

    /** Ouvre l'écran de la commande et retourne vrai, ou retourne faux si elle n'en a pas. */
    static boolean open(Activity activity, Agent agent, String cmdId) {
        Class<?> screen;
        String extra;
        if ("live_stats".equals(cmdId)) {
            screen = HudActivity.class;
            extra = HudActivity.EXTRA_ID;
        } else if (Profiler.COMMAND.equals(cmdId)) {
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
