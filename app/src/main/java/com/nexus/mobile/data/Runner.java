package com.nexus.mobile.data;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Envoie une commande et attend sa fin (protocole : POST puis lecture toutes les 400 ms).
 * Pour les écrans qui affichent un résultat sans passer par la fiche de commande :
 * profil, jauges, carte du réseau local.
 */
public final class Runner {

    public interface Done {
        /** Appelé une fois, sur le fil principal, si l'écran est encore ouvert. */
        void finished(Command command, ApiException error);
    }

    private static final long POLL = 400;
    private static final long GRACE = 10_000;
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
        final long deadline = SystemClock.elapsedRealtime() + (def == null ? 30_000 : def.timeout) + GRACE;
        Session.api().post(owner, "/api/v1/commands", body, new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                poll(owner, new Command(json).requestId, deadline, done);
            }

            @Override
            public void failed(ApiException error) {
                done.finished(null, error);
            }
        });
    }

    private static void poll(final Activity owner, final String requestId, final long deadline, final Done done) {
        Session.api().get(owner, "/api/v1/commands/" + requestId, new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                Command command = new Command(json);
                if (command.isFinished()) {
                    done.finished(command, null);
                } else if (SystemClock.elapsedRealtime() > deadline) {
                    done.finished(null, new ApiException("NO_ANSWER", "No final answer yet.", 0));
                } else {
                    MAIN.postDelayed(() -> {
                        if (!owner.isFinishing() && !owner.isDestroyed()) poll(owner, requestId, deadline, done);
                    }, POLL);
                }
            }

            @Override
            public void failed(ApiException error) {
                if (error.isUnauthorized() || SystemClock.elapsedRealtime() > deadline) {
                    done.finished(null, error);
                    return;
                }
                MAIN.postDelayed(() -> {
                    if (!owner.isFinishing() && !owner.isDestroyed()) poll(owner, requestId, deadline, done);
                }, POLL * 2);
            }
        });
    }
}
