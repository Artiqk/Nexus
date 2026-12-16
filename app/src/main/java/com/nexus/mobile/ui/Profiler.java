package com.nexus.mobile.ui;

import android.view.View;
import android.widget.FrameLayout;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.widget.ProfilerView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * À l'ouverture d'un PC : balayage animé, puis sa fiche profil (nom, système, processeur,
 * mémoire, temps allumé, adresse IP, utilisateur, et un niveau de menace pour rire).
 * Les informations viennent de system_info, session_info et network_info, lancées ensemble.
 * Un toucher referme la fiche. Désactivable dans les réglages.
 */
final class Profiler {

    private static final String[] COMMANDS = {"system_info", "session_info", "network_info"};

    private Profiler() {
    }

    /** Affiche la fiche par-dessus l'écran, si le réglage le permet et que le PC est en ligne. */
    static void show(final NexusActivity activity, final FrameLayout root, final Agent agent) {
        if (!Prefs.profiler(activity) || agent == null || !agent.isOnline()) return;
        final ProfilerView view = new ProfilerView(activity, agent.name, Ui.pixel(activity), Ui.mono(activity));
        view.setOnClickListener(v -> {
            if (view.revealed()) root.removeView(view);
        });
        root.addView(view, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        final JSONObject[] results = new JSONObject[COMMANDS.length];
        final int[] pending = {0};
        for (String cmd : COMMANDS) if (agent.commands.contains(cmd)) pending[0]++;
        if (pending[0] == 0) {
            view.reveal(agent.name, facts(agent, results), "this PC shares nothing · tap to continue");
            return;
        }
        for (int i = 0; i < COMMANDS.length; i++) {
            if (!agent.commands.contains(COMMANDS[i])) continue;
            final int slot = i;
            Runner.run(activity, agent.id, COMMANDS[i], null, (Command command, ApiException error) -> {
                if (error != null && activity.handleRevoked(error)) return;
                if (command != null && !command.isFailed() && command.result instanceof JSONObject) results[slot] = (JSONObject) command.result;
                if (--pending[0] == 0 && view.getParent() != null) {
                    boolean partial = false;
                    for (int j = 0; j < COMMANDS.length; j++) if (agent.commands.contains(COMMANDS[j]) && results[j] == null) partial = true;
                    view.reveal(agent.name, facts(agent, results), partial ? "scan incomplete · tap to continue" : null);
                }
            });
        }
    }

    private static List<ProfilerView.Fact> facts(Agent agent, JSONObject[] r) {
        JSONObject system = r[0] == null ? new JSONObject() : r[0];
        JSONObject session = r[1] == null ? new JSONObject() : r[1];
        JSONObject network = r[2] == null ? new JSONObject() : r[2];
        List<ProfilerView.Fact> facts = new ArrayList<>();
        facts.add(new ProfilerView.Fact("HOST", text(system, "hostname", agent.hostname), false));
        facts.add(new ProfilerView.Fact("OS", text(system, "os", agent.os), false));
        String cpu = text(system, "cpu", null);
        if (cpu != null && system.has("cores")) cpu += " · " + system.optInt("cores") + " cores";
        facts.add(new ProfilerView.Fact("CPU", cpu == null ? "unknown" : cpu, false));
        int used = system.optInt("memory_used_percent", -1);
        String ram = system.has("memory_gb") ? trim(system.optDouble("memory_gb")) + " GB" : "unknown";
        if (used >= 0) ram += " · " + used + " % used";
        facts.add(new ProfilerView.Fact("RAM", ram, used >= 90));
        long uptime = session.optLong("uptime_seconds", -1);
        facts.add(new ProfilerView.Fact("UPTIME", uptime < 0 ? "unknown" : Format.span(uptime * 1000), false));
        facts.add(new ProfilerView.Fact("IP", text(network, "ipv4", "unknown"), false));
        String user = text(session, "user", "unknown");
        if (session.optBoolean("locked", false)) user += " · locked";
        facts.add(new ProfilerView.Fact("USER", user, false));
        String threat = threat(system, session, uptime, used);
        facts.add(new ProfilerView.Fact("THREAT LEVEL", threat, threat.startsWith("HIGH") || threat.startsWith("CRITICAL")));
        return facts;
    }

    /** Pour rire : déduit d'indices sans importance. */
    private static String threat(JSONObject system, JSONObject session, long uptime, int memoryUsed) {
        long idle = session.optLong("idle_seconds", -1);
        if (uptime > 14 * 86_400) return "CRITICAL · never reboots (" + uptime / 86_400 + " days)";
        if (memoryUsed >= 85) return "HIGH · hoards RAM like a dragon";
        if (uptime > 3 * 86_400) return "ELEVATED · " + uptime / 86_400 + " days without a reboot";
        if (idle > 3600) return "LOW · nobody home";
        if (system.optInt("cores", 0) >= 16) return "MODERATE · suspiciously powerful";
        return "MINIMAL · behaves itself";
    }

    private static String text(JSONObject json, String key, String fallback) {
        String value = json.isNull(key) ? null : json.optString(key, null);
        return value == null || value.isEmpty() ? (fallback == null ? "unknown" : fallback) : value;
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
    }

    /** La fiche est-elle à l'écran ? Le bouton retour la referme d'abord. */
    static boolean dismiss(FrameLayout root) {
        for (int i = root.getChildCount() - 1; i >= 0; i--) {
            View child = root.getChildAt(i);
            if (child instanceof ProfilerView) {
                root.removeView(child);
                return true;
            }
        }
        return false;
    }
}
