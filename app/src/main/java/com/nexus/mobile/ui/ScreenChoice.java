package com.nexus.mobile.ui;

import android.view.View;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.widget.ScreenPicker;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * SCREENSHOT : les hexagones numérotés des écrans, dans l'affichage simple comme dans le
 * formulaire avancé. Le nombre d'écrans connu s'affiche tout de suite, puis screen_list le
 * met à jour. Avec un seul écran (ou un agent trop ancien), rien ne s'affiche.
 */
final class ScreenChoice {

    static final String TYPE = "screens";
    static final String LIST = "screen_list";

    /** Dernière lecture des écrans de chaque PC : pas plus d'une par minute. */
    private static final java.util.Map<String, Long> READ = new java.util.HashMap<>();
    private static final long FRESH_MS = 60_000;

    private ScreenChoice() {
    }

    /** Prépare picker pour ce PC : son dernier choix, et le nombre d'écrans. */
    static void attach(final NexusActivity activity, final Agent agent, final ScreenPicker picker, final Runnable stillShown) {
        picker.setTag(agent.id);
        show(picker, Prefs.screenCount(activity, agent.id), Prefs.screens(activity, agent.id));
        picker.setListener(new ScreenPicker.Listener() {
            @Override
            public void onChange(String screens) {
                Sfx.select(activity);
                Prefs.setScreens(activity, agent.id, screens);
            }

            @Override
            public void onRefused() {
                if (stillShown != null) stillShown.run();
            }
        });
        if (!agent.commands.contains(LIST)) return;
        Long last = READ.get(agent.id);
        long now = android.os.SystemClock.elapsedRealtime();
        if (last != null && now - last < FRESH_MS && Prefs.screenCount(activity, agent.id) > 0) return;
        READ.put(agent.id, now);
        Runner.run(activity, agent.id, LIST, null, (command, error) -> {
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) return;
            if (!agent.id.equals(picker.getTag())) return;
            JSONArray screens = ((JSONObject) command.result).optJSONArray("screens");
            int count = screens == null ? 0 : screens.length();
            Prefs.setScreenCount(activity, agent.id, count);
            show(picker, count, Prefs.screens(activity, agent.id));
        });
    }

    private static void show(ScreenPicker picker, int count, String selection) {
        picker.set(count, selection);
        picker.setVisibility(count > 1 ? View.VISIBLE : View.GONE);
    }

    /** Ce qu'il faut envoyer : « 1,2 », ou rien (tous les écrans) si le choix est caché. */
    static String value(ScreenPicker picker) {
        return picker.getVisibility() == View.VISIBLE ? picker.selection() : "";
    }
}
