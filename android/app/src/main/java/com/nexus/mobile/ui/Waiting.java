package com.nexus.mobile.ui;

import com.nexus.mobile.data.Catalogue;

import org.json.JSONObject;

import java.util.Iterator;

/** Les mots de la barre-minuteur : ce qui se passe (« SCANNING... ») et la légende. */
final class Waiting {

    private static final String DOTS = "...";
    private static final String SEPARATOR = " · ";
    /** Une cible trop longue (chemin, texte) est coupée dans la légende. */
    private static final int MAX_TARGET = 28;

    private Waiting() {
    }

    /** Le grand mot : selon la commande ; TRANSFERRING pendant l'envoi d'un fichier. */
    static String word(Catalogue.Command def, boolean uploading) {
        if (uploading) return "TRANSFERRING";
        String id = def == null ? "" : def.id;
        switch (id) {
            case "port_scan":
            case "network_devices":
                return "SCANNING" + DOTS;
            case "traceroute":
                return "TRACING" + DOTS;
            case "ping":
                return "PINGING" + DOTS;
            case "drop_file":
            case "file_get":
                return "TRANSFERRING";
            case "screenshot":
            case "screen_list":
                return "CAPTURING" + DOTS;
            case "profile":
            case "live_stats":
            case "event_log":
                return "PROFILING" + DOTS;
            case "process_list":
            case "file_list":
                return "LISTING" + DOTS;
            case "file_search":
                return "SEARCHING" + DOTS;
            default:
                return "RUNNING" + DOTS;
        }
    }

    /** « SMAP · 192.168.1.24 · RUNNING » : l'étiquette, la première valeur saisie, l'étape. */
    static String legend(Catalogue.Command def, JSONObject params, String phase) {
        StringBuilder out = new StringBuilder(def == null ? "" : def.tag);
        String target = firstValue(params);
        if (!target.isEmpty()) {
            if (target.length() > MAX_TARGET) target = target.substring(0, MAX_TARGET - 1) + "…";
            out.append(SEPARATOR).append(target);
        }
        if (phase != null && !phase.isEmpty()) out.append(SEPARATOR).append(phase);
        return out.toString();
    }

    private static String firstValue(JSONObject params) {
        if (params == null) return "";
        Iterator<String> keys = params.keys();
        while (keys.hasNext()) {
            Object value = params.opt(keys.next());
            if (value instanceof String && !((String) value).trim().isEmpty()) return ((String) value).trim();
            if (value instanceof Number) return value.toString();
        }
        return "";
    }
}
