package com.nexus.mobile.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Un PC, tel que le serveur le décrit (AgentView dans types.d.ts). */
public final class Agent {

    /** Une application lançable. Le chemin réel reste sur le PC. */
    public static final class App {
        public final String id;
        public final String name;

        App(JSONObject json) {
            id = json.optString("id");
            name = json.optString("name", id);
        }
    }

    public final String id;
    public final String name;
    /** « offline », « online » ou « busy ». « busy » est une information, pas un verrou. */
    public final String status;
    public final int activeCommands;
    /** -1 si inconnue */
    public final long latencyMs;
    /** 0 si inconnu */
    public final long connectedSince;
    public final long lastSeen;
    /** HACK demande l'empreinte ou le code sur ce téléphone ; faux si son verrou est coupé (LockSettingsActivity). */
    public boolean lock;
    public final String hostname;
    public final String os;
    public final String version;
    /** Ce que ce PC accepte d'exécuter. */
    public final Set<String> commands = new HashSet<>();
    public final List<App> apps = new ArrayList<>();

    public Agent(JSONObject json) {
        id = json.optString("device_id");
        name = json.optString("name", id);
        status = json.optString("status", "offline");
        activeCommands = json.optInt("active_commands", 0);
        latencyMs = json.isNull("latency_ms") ? -1 : json.optLong("latency_ms", -1);
        connectedSince = json.isNull("connected_since") ? 0 : json.optLong("connected_since", 0);
        lastSeen = json.isNull("last_seen") ? 0 : json.optLong("last_seen", 0);
        lock = json.optBoolean("lock", true);
        hostname = text(json, "hostname");
        os = text(json, "os");
        version = text(json, "agent_version");
        JSONArray list = json.optJSONArray("commands");
        for (int i = 0; list != null && i < list.length(); i++) commands.add(list.optString(i));
        list = json.optJSONArray("apps");
        for (int i = 0; list != null && i < list.length(); i++) apps.add(new App(list.optJSONObject(i)));
    }

    public boolean isOnline() {
        return !"offline".equals(status);
    }

    private static String text(JSONObject json, String key) {
        return json.isNull(key) ? null : json.optString(key, null);
    }

    public static List<Agent> list(JSONObject body) {
        List<Agent> agents = new ArrayList<>();
        JSONArray list = body.optJSONArray("agents");
        for (int i = 0; list != null && i < list.length(); i++) agents.add(new Agent(list.optJSONObject(i)));
        return agents;
    }
}
