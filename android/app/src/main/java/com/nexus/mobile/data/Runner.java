package com.nexus.mobile.data;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;

import com.nexus.mobile.widget.Timing;

/**
 * Envoie une commande et attend sa fin (protocole : POST puis lecture toutes les 400 ms).
 * Pour les écrans qui affichent un résultat sans passer par la fiche de commande :
 * profil, jauges, carte du réseau local.
 */
public final class Runner {

    public interface Done {
        /** Appelé une fois, sur le fil principal, si l'écran est encore ouvert (toujours, si owner est null). */
        void finished(Command command, ApiException error);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Runner() {
    }

    public static void run(final Activity owner, String agentId, String cmdId, JSONObject parameters, final Done done) {
        JSONObject body = new JSONObject();
        try {
            body.put("agent_id", agentId);
            body.put("cmd_id", cmdId);
            body.put("parameters", parameters == null ? new JSONObject() : parameters);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        Catalogue catalogue = Session.catalogue();
        Catalogue.Command def = catalogue == null ? null : catalogue.command(cmdId);
        final long deadline = SystemClock.elapsedRealtime() + (def == null ? Catalogue.DEFAULT_TIMEOUT_MS : def.timeout) + Timing.FOLLOW_GRACE_MS;
        // Gardé pour toute la commande : l'appairage peut être oublié entre deux lectures
        final Api api = Session.api();
        api.post(owner, "/api/v1/commands", body, new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                poll(api, owner, new Command(json).requestId, deadline, done);
            }

            @Override
            public void failed(ApiException error) {
                done.finished(null, error);
            }
        });
    }

    /** Pourquoi une commande a échoué, en une ligne : « CODE · message ». */
    public static String why(Command command, ApiException error) {
        if (command != null && command.errorCode != null) return command.errorCode + " · " + command.errorMessage;
        return error != null ? error.getMessage() : "no answer";
    }

    private static void poll(final Api api, final Activity owner, final String requestId, final long deadline, final Done done) {
        api.get(owner, "/api/v1/commands/" + requestId, new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                Command command = new Command(json);
                if (command.isFinished()) {
                    done.finished(command, null);
                } else if (SystemClock.elapsedRealtime() > deadline) {
                    done.finished(null, new ApiException("NO_ANSWER", "No final answer yet.", 0));
                } else {
                    MAIN.postDelayed(() -> {
                        if (!Api.gone(owner)) poll(api, owner, requestId, deadline, done);
                    }, Timing.POLL_MS);
                }
            }

            @Override
            public void failed(ApiException error) {
                if (error.isUnauthorized() || error.isLocked() || SystemClock.elapsedRealtime() > deadline) {
                    done.finished(null, error);
                    return;
                }
                MAIN.postDelayed(() -> {
                    if (!Api.gone(owner)) poll(api, owner, requestId, deadline, done);
                }, Timing.POLL_RETRY_MS);
            }
        });
    }
}
