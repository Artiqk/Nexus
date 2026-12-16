package com.nexus.mobile.ui;

import com.nexus.mobile.data.Agent;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * La fiche profil d'un PC (écran cible) : nom d'hôte, système, processeur, mémoire, temps
 * allumé, adresse IP, utilisateur, et un niveau de menace pour rire. Les informations
 * viennent de system_info, session_info et network_info, lancées ensemble.
 */
final class Profiler {

    static final String[] COMMANDS = {"system_info", "session_info", "network_info"};

    /** Une ligne de la fiche ; alert = valeur en rouge. */
    static final class Fact {
        final String key;
        final String value;
        final boolean alert;

        Fact(String key, String value, boolean alert) {
            this.key = key;
            this.value = value;
            this.alert = alert;
        }
    }

    private Profiler() {
    }

    /** r = résultats de COMMANDS, dans l'ordre ; null si absents. */
    static List<Fact> facts(Agent agent, JSONObject[] r) {
        JSONObject system = r[0] == null ? new JSONObject() : r[0];
        JSONObject session = r[1] == null ? new JSONObject() : r[1];
        JSONObject network = r[2] == null ? new JSONObject() : r[2];
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("HOST", text(system, "hostname", agent.hostname), false));
        facts.add(new Fact("OS", text(system, "os", agent.os), false));
        String cpu = text(system, "cpu", null);
        if (!"unknown".equals(cpu) && system.has("cores")) cpu += " · " + system.optInt("cores") + " cores";
        facts.add(new Fact("CPU", cpu, false));
        int used = system.optInt("memory_used_percent", -1);
        String ram = system.has("memory_gb") ? trim(system.optDouble("memory_gb")) + " GB" : "unknown";
        if (used >= 0) ram += " · " + used + " % used";
        facts.add(new Fact("RAM", ram, used >= 90));
        long uptime = session.optLong("uptime_seconds", -1);
        facts.add(new Fact("UPTIME", uptime < 0 ? "unknown" : Format.span(uptime * 1000), false));
        facts.add(new Fact("IP", text(network, "ipv4", "unknown"), false));
        String user = text(session, "user", "unknown");
        if (session.optBoolean("locked", false)) user += " · locked";
        facts.add(new Fact("USER", user, false));
        if (!agent.isOnline()) {
            facts.add(new Fact("THREAT LEVEL", "DORMANT · offline", false));
        } else {
            String threat = threat(system, session, uptime, used);
            facts.add(new Fact("THREAT LEVEL", threat, threat.startsWith("HIGH") || threat.startsWith("CRITICAL")));
        }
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
        return value == null || value.isEmpty() ? (fallback == null || fallback.isEmpty() ? "unknown" : fallback) : value;
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
    }
}
