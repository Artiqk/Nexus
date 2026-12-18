package com.nexus.mobile.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Un envoi précis d'une commande, identifié par son request_id. */
public final class Command {

    public final String requestId;
    public final String cmdId;
    public final String agentId;
    public final JSONObject parameters;
    /** « waiting », « running », « done » ou « failed » */
    public final String status;
    public final String errorCode;
    public final String errorMessage;
    public final long createdAt;
    public final long startedAt;
    public final long finishedAt;
    /** Le résultat, seulement dans GET /commands/:id. JSONObject, ou autre valeur JSON. */
    public final Object result;
    /** Le résultat était temporaire (capture d'écran) et a déjà été effacé. */
    public final boolean resultExpired;

    public Command(JSONObject json) {
        requestId = json.optString("request_id");
        cmdId = json.optString("cmd_id");
        agentId = json.optString("agent_id");
        JSONObject params = json.optJSONObject("parameters");
        parameters = params == null ? new JSONObject() : params;
        status = json.optString("status", "waiting");
        JSONObject error = json.optJSONObject("error");
        errorCode = error == null ? null : error.optString("code");
        errorMessage = error == null ? null : error.optString("message");
        createdAt = json.optLong("created_at", 0);
        startedAt = json.isNull("started_at") ? 0 : json.optLong("started_at", 0);
        finishedAt = json.isNull("finished_at") ? 0 : json.optLong("finished_at", 0);
        result = json.isNull("result") ? null : json.opt("result");
        resultExpired = json.optBoolean("result_expired", false);
    }

    public boolean isFinished() {
        return "done".equals(status) || "failed".equals(status);
    }

    public boolean isFailed() {
        return "failed".equals(status);
    }

    /**
     * Rien n'est revenu de l'agent : c'est le serveur qui a conclu. Sert à dessiner le
     * trajet réel du paquet de réponse.
     */
    public boolean endedOnServer() {
        return "TIMEOUT".equals(errorCode) || "AGENT_DISCONNECTED".equals(errorCode)
                || "SEND_FAILED".equals(errorCode) || "SERVER_RESTARTED".equals(errorCode);
    }

    /** Durée totale, ou 0 si la commande n'est pas finie. */
    public long took() {
        return finishedAt > 0 && createdAt > 0 ? finishedAt - createdAt : 0;
    }

    public static List<Command> list(JSONObject body) {
        List<Command> commands = new ArrayList<>();
        JSONArray list = body.optJSONArray("commands");
        for (int i = 0; list != null && i < list.length(); i++) commands.add(new Command(list.optJSONObject(i)));
        return commands;
    }
}
