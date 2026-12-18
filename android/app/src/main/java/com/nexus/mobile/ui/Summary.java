package com.nexus.mobile.ui;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * Le résultat d'une commande en une ou deux lignes, pour le mode simple. Le détail complet
 * reste accessible par « Details », avec le même affichage que le mode avancé.
 */
final class Summary {

    private Summary() {
    }

    static String of(Object result, boolean expired) {
        if (expired) return "result erased";
        if (!(result instanceof JSONObject)) return result == null ? "done" : String.valueOf(result);
        JSONObject r = (JSONObject) result;

        if (r.has("mime") && r.has("data")) return "screen captured";
        if (r.has("reply")) return r.optString("reply");
        if (r.has("average_ms")) return r.optString("average_ms") + " ms · " + r.optInt("received") + "/" + r.optInt("sent") + " replies";
        if (r.optBoolean("muted", false)) return "muted";
        if (r.has("volume")) return "volume set to " + r.optInt("volume") + "%";
        if (r.has("folder") && r.has("size")) return "dropped in " + r.optString("folder") + "\n" + r.optString("name") + " · " + Format.bytes(r.optLong("size"));
        if (r.has("hops")) return count(r.optJSONArray("hops"), "hop");
        if (r.has("open")) return count(r.optJSONArray("open"), "open port");
        if (r.has("ipv4")) return r.optString("ipv4") + (r.has("interface") ? "\n" + r.optString("interface") : "");
        if (r.has("cpu") || r.has("os")) return r.optString("hostname", "") + "\n" + r.optString("os", "");
        if (r.has("user")) {
            String line = r.optString("user") + (r.optBoolean("locked", false) ? " · locked" : " · unlocked");
            return r.has("idle_seconds") ? line + "\nidle " + Format.span(r.optLong("idle_seconds") * Format.SECOND_MS) : line;
        }
        if (r.has("app_id")) return "launched";
        if (r.has("text")) return "message shown";

        // Commande inconnue : les deux premières valeurs simples
        StringBuilder text = new StringBuilder();
        int shown = 0;
        for (Iterator<String> it = r.keys(); it.hasNext() && shown < 2; ) {
            String key = it.next();
            Object value = r.opt(key);
            if (key.equals("simulated") || value instanceof JSONObject || value instanceof JSONArray) continue;
            if (shown++ > 0) text.append('\n');
            text.append(ResultView.label(key).toLowerCase(java.util.Locale.ROOT)).append(' ').append(ResultView.scalar(value));
        }
        return shown == 0 ? "done" : text.toString();
    }

    private static String count(JSONArray list, String one) {
        int n = list == null ? 0 : list.length();
        return Format.plural(n, one);
    }
}
