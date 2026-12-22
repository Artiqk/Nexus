package com.nexus.mobile.ui;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.Timing;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Un envoi depuis l'affichage simple, suivi jusqu'à sa fin (docs/PROTOCOLE.md : POST, puis
 * lecture toutes les 400 ms). Un fichier (TRANSFER) part avec sa progression. La page lit
 * status() pour sa ligne d'état ; la fin arrive par le Listener, une seule fois.
 */
final class CommandRun {

    interface Listener {
        /** La commande est finie, réussie ou non. */
        void finished(Command command);

        /** Refusée par le serveur, réseau coupé, ou suivi abandonné. command peut être null. */
        void failed(String code, String message, Command command);
    }

    private static final String COMMANDS = "/api/v1/commands";
    /** Le POST n'a pas encore répondu. */
    private static final String SENDING = "sending";
    /** Le serveur ne répond plus pendant le suivi. */
    private static final String RETRYING = "connection lost, retrying";
    private static final String NO_ANSWER = "NO_ANSWER";

    private final NexusActivity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Listener listener;
    /** Gardé pour toute la commande : l'appairage peut être oublié entre deux lectures. */
    private final Api api = Session.api();
    /** Personne ne regarde la commande : une session expirée n'ouvre pas l'écran HACK. */
    private boolean away;
    private final long started = SystemClock.elapsedRealtime();
    private long deadline;
    private boolean over;
    private String phase = SENDING;
    /** Pendant l'envoi d'un fichier : « uploading 1.1 / 2.4 MB », sinon null. */
    private String uploading;
    private float uploaded = -1;

    private CommandRun(NexusActivity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
    }

    /** Envoie def avec ses paramètres. */
    static CommandRun send(NexusActivity activity, Agent agent, Catalogue.Command def, JSONObject params, Listener listener) {
        CommandRun run = new CommandRun(activity, listener);
        JSONObject body = new JSONObject();
        put(body, "agent_id", agent.id);
        put(body, "cmd_id", def.id);
        put(body, "parameters", params);
        run.api.post(null, COMMANDS, body, run.posted(def));
        return run;
    }

    /** TRANSFER vers le PC : le fichier part avec sa progression, puis on suit la commande. */
    static CommandRun upload(NexusActivity activity, Agent agent, Catalogue.Command def, final Upload.Picked file, Listener listener) {
        return upload(activity, agent, def, file, null, listener);
    }

    /** folder : le dossier du PC choisi dans FILES, ou null pour Téléchargements\NEXUS. */
    static CommandRun upload(NexusActivity activity, Agent agent, Catalogue.Command def, final Upload.Picked file, String folder, Listener listener) {
        final CommandRun run = new CommandRun(activity, listener);
        run.uploading = uploadLine(0, file.size);
        run.uploaded = 0;
        Upload.send(null, activity.getContentResolver(), agent.id, def.id, file, folder, (done, total) -> {
            if (run.over) return;
            // Le corps compte un tiers de plus que le fichier (base64)
            long ofFile = file.size > 0 ? Math.min(file.size, done * file.size / Math.max(1, total)) : done;
            run.uploading = uploadLine(ofFile, file.size);
            run.uploaded = done / (float) Math.max(1, total);
        }, run.posted(def));
        return run;
    }

    private static String uploadLine(long done, long size) {
        return "uploading " + Format.bytes(done) + " / " + Format.bytes(size);
    }

    /** La ligne d'état : « uploading 1.1 / 2.4 MB », ou « running 1.2 s ». */
    /** Temps écoulé depuis l'envoi, en ms. */
    long elapsed() {
        return SystemClock.elapsedRealtime() - started;
    }

    /** « uploading 1.1 / 2.4 MB » pendant l'envoi d'un fichier, sinon l'étape (pending, running…). */
    String phase() {
        return uploading != null ? uploading : phase;
    }

    String status() {
        if (uploading != null) return uploading;
        return phase + " " + Format.tenths(SystemClock.elapsedRealtime() - started);
    }

    /** Avancement de l'envoi d'un fichier, de 0 à 1, ou -1 s'il n'y en a pas (ou plus). */
    float uploaded() {
        return uploading == null ? -1 : uploaded;
    }

    /** La page de la commande est quittée (true) ou rouverte ; le suivi continue. */
    void setAway(boolean value) {
        away = value;
    }

    /** La page passe à autre chose : plus rien ne sera signalé. */
    void cancel() {
        over = true;
        handler.removeCallbacksAndMessages(null);
    }

    private Api.Callback posted(final Catalogue.Command def) {
        return new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                if (over) return;
                uploading = null;
                deadline = SystemClock.elapsedRealtime() + def.timeout + Timing.FOLLOW_GRACE_MS;
                poll(new Command(json).requestId);
            }

            @Override
            public void failed(ApiException error) {
                if (over) return;
                uploading = null;
                end(error.code, error.getMessage(), null, error);
            }
        };
    }

    private void poll(final String requestId) {
        api.get(null, COMMANDS + "/" + requestId, new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                if (over) return;
                Command command = new Command(json);
                if (command.isFinished()) {
                    over = true;
                    listener.finished(command);
                } else if (SystemClock.elapsedRealtime() > deadline) {
                    end(NO_ANSWER, "No final answer yet. See Logs later.", command, null);
                } else {
                    phase = command.status;
                    handler.postDelayed(() -> poll(requestId), Timing.POLL_MS);
                }
            }

            @Override
            public void failed(ApiException error) {
                if (over) return;
                if (error.isUnauthorized() || error.isLocked() || SystemClock.elapsedRealtime() > deadline) {
                    end(error.code, error.getMessage(), null, error);
                    return;
                }
                phase = RETRYING;
                handler.postDelayed(() -> poll(requestId), Timing.POLL_RETRY_MS);
            }
        });
    }

    private void end(String code, String message, Command command, ApiException error) {
        over = true;
        // Appareil révoqué : retour à l'appairage, rien d'autre à montrer
        if (error != null && !away && activity.handleRevoked(error)) return;
        listener.failed(code, message, command);
    }

    private static void put(JSONObject json, String key, Object value) {
        try {
            json.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
