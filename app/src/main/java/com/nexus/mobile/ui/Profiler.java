package com.nexus.mobile.ui;

import com.nexus.mobile.data.Agent;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * La fiche profil d'un PC (écran cible) : nom d'hôte, système, processeur, mémoire, temps
 * allumé, adresse IP, utilisateur, et un niveau de menace pour rire. Tout vient d'une
 * seule commande, « profile » : { system, session, network }. Sert aussi à l'écran
 * PROFILER, en trois blocs.
 */
final class Profiler {

    /** Mémoire presque pleine : la valeur passe en rouge. */
    private static final int RAM_ALERT_PERCENT = 90;
    /** Les seuils de la menace « pour rire ». */
    private static final long NEVER_REBOOTS_DAYS = 14;
    private static final int HOARDS_RAM_PERCENT = 85;
    private static final long NO_REBOOT_DAYS = 3;
    private static final long NOBODY_HOME_S = Format.HOUR_S;
    private static final int POWERFUL_CORES = 16;
    /** En deçà, la session est active. */
    private static final long ACTIVE_IDLE_S = Format.MINUTE_S;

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

    /** Un bloc de l'écran PROFILER. */
    static final class Section {
        final String title;
        final List<Fact> facts;

        Section(String title, List<Fact> facts) {
            this.title = title;
            this.facts = facts;
        }
    }

    private static JSONObject part(JSONObject profile, String key) {
        JSONObject value = profile == null ? null : profile.optJSONObject(key);
        return value == null ? new JSONObject() : value;
    }

    /** La fiche courte de l'écran cible. profile = résultat de « profile », ou null. */
    static List<Fact> facts(Agent agent, JSONObject profile) {
        JSONObject system = part(profile, "system");
        JSONObject session = part(profile, "session");
        JSONObject network = part(profile, "network");
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("HOST", text(system, "hostname", agent.hostname), false));
        facts.add(new Fact("OS", text(system, "os", agent.os), false));
        String cpu = text(system, "cpu", null);
        if (!"unknown".equals(cpu) && system.has("cores")) cpu += " · " + system.optInt("cores") + " cores";
        facts.add(new Fact("CPU", cpu, false));
        int used = system.optInt("memory_used_percent", -1);
        String ram = system.has("memory_gb") ? trim(system.optDouble("memory_gb")) + " GB" : "unknown";
        if (used >= 0) ram += " · " + used + " % used";
        facts.add(new Fact("RAM", ram, used >= RAM_ALERT_PERCENT));
        long uptime = session.optLong("uptime_seconds", -1);
        facts.add(new Fact("UPTIME", uptime < 0 ? "unknown" : Format.span(uptime * Format.SECOND_MS), false));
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

    /** Le profil complet, en trois blocs : système, session, réseau. */
    static List<Section> sections(Agent agent, JSONObject profile) {
        JSONObject system = part(profile, "system");
        JSONObject session = part(profile, "session");
        JSONObject network = part(profile, "network");
        List<Section> sections = new ArrayList<>();

        List<Fact> s = new ArrayList<>();
        s.add(new Fact("HOST", text(system, "hostname", agent.hostname), false));
        s.add(new Fact("OS", text(system, "os", agent.os), false));
        s.add(new Fact("CPU", text(system, "cpu", null), false));
        if (system.has("cores")) s.add(new Fact("CORES", String.valueOf(system.optInt("cores")), false));
        int used = system.optInt("memory_used_percent", -1);
        String ram = system.has("memory_gb") ? trim(system.optDouble("memory_gb")) + " GB" : "unknown";
        if (used >= 0) ram += " · " + used + " % used";
        s.add(new Fact("RAM", ram, used >= RAM_ALERT_PERCENT));
        s.add(new Fact("AGENT", agent.version == null || agent.version.isEmpty() ? "unknown" : agent.version, false));
        sections.add(new Section("SYSTEM", s));

        List<Fact> u = new ArrayList<>();
        String user = text(session, "user", "unknown");
        if (session.has("domain") && !session.isNull("domain")) user += " @ " + session.optString("domain");
        u.add(new Fact("USER", user, false));
        boolean locked = session.optBoolean("locked", false);
        u.add(new Fact("STATE", !session.has("locked") ? "unknown" : locked ? "locked" : "unlocked", false));
        long idle = session.optLong("idle_seconds", -1);
        u.add(new Fact("IDLE", idle < 0 ? "unknown" : idle < ACTIVE_IDLE_S ? "active now" : Format.span(idle * Format.SECOND_MS), false));
        long uptime = session.optLong("uptime_seconds", -1);
        u.add(new Fact("UPTIME", uptime < 0 ? "unknown" : Format.span(uptime * Format.SECOND_MS), false));
        String threat = agent.isOnline() ? threat(system, session, uptime, used) : "DORMANT · offline";
        u.add(new Fact("THREAT LEVEL", threat, threat.startsWith("HIGH") || threat.startsWith("CRITICAL")));
        sections.add(new Section("SESSION", u));

        List<Fact> n = new ArrayList<>();
        n.add(new Fact("IP", text(network, "ipv4", "unknown"), false));
        n.add(new Fact("MAC", text(network, "mac", "unknown"), false));
        n.add(new Fact("GATEWAY", text(network, "gateway", "unknown"), false));
        n.add(new Fact("DNS", text(network, "dns", "unknown"), false));
        String card = text(network, "interface", "unknown");
        if (network.has("speed_mbps") && !network.isNull("speed_mbps")) card += " · " + network.optLong("speed_mbps") + " Mbit/s";
        n.add(new Fact("CARD", card, false));
        sections.add(new Section("NETWORK", n));
        return sections;
    }

    /** Pour rire : déduit d'indices sans importance. */
    private static String threat(JSONObject system, JSONObject session, long uptime, int memoryUsed) {
        long idle = session.optLong("idle_seconds", -1);
        if (uptime > NEVER_REBOOTS_DAYS * Format.DAY_S) return "CRITICAL · never reboots (" + uptime / Format.DAY_S + " days)";
        if (memoryUsed >= HOARDS_RAM_PERCENT) return "HIGH · hoards RAM like a dragon";
        if (uptime > NO_REBOOT_DAYS * Format.DAY_S) return "ELEVATED · " + uptime / Format.DAY_S + " days without a reboot";
        if (idle > NOBODY_HOME_S) return "LOW · nobody home";
        if (system.optInt("cores", 0) >= POWERFUL_CORES) return "MODERATE · suspiciously powerful";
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
