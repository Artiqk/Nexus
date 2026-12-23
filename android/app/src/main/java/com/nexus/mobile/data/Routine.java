package com.nexus.mobile.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Une routine d'un PC : une suite de commandes jouée par le téléphone, l'une après l'autre
 * (docs/PROTOCOLE.md, « Routines »). Elle est gardée sur le serveur.
 */
public final class Routine {

    public static final String PATH = "/api/v1/routines";
    public static final int NAME_MAX = 24;
    public static final int STEPS_MAX = 12;

    /** Une étape : la commande, ses paramètres, et le texte montré à côté (« Speakers »). */
    public static final class Step {
        public final String cmdId;
        public final JSONObject parameters;
        public final String note;

        public Step(String cmdId, JSONObject parameters, String note) {
            this.cmdId = cmdId;
            this.parameters = parameters == null ? new JSONObject() : parameters;
            this.note = note == null ? "" : note;
        }

        Step(JSONObject json) {
            this(json.optString("cmd_id"), json.optJSONObject("parameters"), json.optString("note", ""));
        }

        public JSONObject toJson() {
            JSONObject json = new JSONObject();
            try {
                json.put("cmd_id", cmdId);
                json.put("parameters", parameters);
                if (!note.isEmpty()) json.put("note", note);
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
            return json;
        }

        /** Le texte à droite de l'étape : sa note, sinon la valeur de son premier paramètre. */
        public String value() {
            if (!note.isEmpty()) return note;
            java.util.Iterator<String> keys = parameters.keys();
            return keys.hasNext() ? parameters.optString(keys.next()) : "";
        }
    }

    /** 0 : pas encore enregistrée. */
    public final long id;
    public final String agentId;
    public String name;
    public final List<Step> steps = new ArrayList<>();
    public boolean stopOnFailure = true;
    public boolean waitBetween;

    public Routine(String agentId) {
        this.id = 0;
        this.agentId = agentId;
        this.name = "";
    }

    public Routine(JSONObject json) {
        id = json.optLong("id");
        agentId = json.optString("agent_id");
        name = json.optString("name");
        stopOnFailure = json.optBoolean("stop_on_failure", true);
        waitBetween = json.optBoolean("wait_between", false);
        JSONArray list = json.optJSONArray("steps");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject step = list.optJSONObject(i);
            if (step != null) steps.add(new Step(step));
        }
    }

    public static List<Routine> list(JSONObject body) {
        List<Routine> routines = new ArrayList<>();
        JSONArray list = body.optJSONArray("routines");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject json = list.optJSONObject(i);
            if (json != null) routines.add(new Routine(json));
        }
        return routines;
    }

    /** Ce qu'on envoie au serveur pour la créer ou la remplacer. */
    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            if (id > 0) json.put("id", id);
            json.put("agent_id", agentId);
            json.put("name", name);
            JSONArray list = new JSONArray();
            for (Step step : steps) list.put(step.toJson());
            json.put("steps", list);
            json.put("stop_on_failure", stopOnFailure);
            json.put("wait_between", waitBetween);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return json;
    }

    /**
     * Ce que la routine fait, pour voir si elle a changé ailleurs. Les paramètres y sont rangés et
     * nettoyés comme le serveur les garde ; les notes n'y sont pas, elles ne font rien.
     */
    public String fingerprint() {
        JSONArray all = new JSONArray().put(agentId).put(name.trim()).put(stopOnFailure).put(waitBetween);
        for (Step step : steps) {
            java.util.TreeMap<String, String> values = new java.util.TreeMap<>();
            java.util.Iterator<String> keys = step.parameters.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                String value = step.parameters.optString(key).trim();
                if (!value.isEmpty()) values.put(key, value);
            }
            all.put(step.cmdId).put(new JSONObject(values));
        }
        return all.toString();
    }

    /** Vraie si une étape se lance en maintenant (réglage HOLD TO RUN du téléphone). */
    public boolean held(android.content.Context context, Catalogue catalogue) {
        for (Step step : steps) {
            Catalogue.Command def = catalogue == null ? null : catalogue.command(step.cmdId);
            if (def != null && Prefs.holdToRun(context, def)) return true;
        }
        return false;
    }
}
