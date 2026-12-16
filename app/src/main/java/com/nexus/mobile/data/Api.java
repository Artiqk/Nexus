package com.nexus.mobile.data;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Client de l'API REST du serveur (port 3000). Aucune bibliothèque : HttpURLConnection et
 * org.json, fournis par Android.
 *
 * Chaque appel part sur un fil d'arrière-plan et sa réponse revient sur le fil principal,
 * seulement si l'écran qui l'a demandée est encore ouvert.
 */
public final class Api {

    public interface Callback {
        void done(JSONObject body);

        void failed(ApiException error);
    }

    /** Avancement d'un envoi : octets partis sur le total. Appelé sur le fil principal. */
    public interface Progress {
        void sent(long done, long total);
    }

    /** Fabrique le corps d'une requête, hors du fil principal (lecture d'un fichier). */
    public interface Body {
        byte[] build() throws IOException, ApiException;
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int CONNECT_TIMEOUT = 8_000;
    private static final int READ_TIMEOUT = 15_000;

    private final String server;
    private final String token;

    /** @param token null pour l'appairage, seule route ouverte sans jeton */
    public Api(String server, String token) {
        this.server = server;
        this.token = token;
    }

    public void get(Activity owner, String path, Callback callback) {
        call(owner, "GET", path, null, callback);
    }

    public void post(Activity owner, String path, JSONObject body, Callback callback) {
        call(owner, "POST", path, body, callback);
    }

    /**
     * Envoi d'un gros corps JSON déjà encodé (un fichier) : il est fabriqué hors du fil
     * principal, puis envoyé par morceaux en signalant l'avancement.
     */
    public void postLarge(final Activity owner, final String path, final Body body, final Progress progress, final Callback callback) {
        POOL.execute(() -> {
            JSONObject response = null;
            ApiException error = null;
            try {
                byte[] bytes = body.build();
                response = request("POST", path, bytes, 120_000, (done, total) -> MAIN.post(() -> {
                    if (!owner.isFinishing() && !owner.isDestroyed()) progress.sent(done, total);
                }));
            } catch (ApiException e) {
                error = e;
            } catch (IOException e) {
                error = new ApiException("FILE_UNREADABLE", "The file could not be read: " + e.getMessage(), 0);
            } catch (OutOfMemoryError e) {
                error = new ApiException("FILE_TOO_LARGE", "This file is too large for this phone's memory.", 0);
            }
            final JSONObject finalResponse = response;
            final ApiException finalError = error;
            MAIN.post(() -> {
                if (owner.isFinishing() || owner.isDestroyed()) return;
                if (finalError != null) callback.failed(finalError);
                else callback.done(finalResponse);
            });
        });
    }

    private void call(final Activity owner, final String method, final String path, final JSONObject body, final Callback callback) {
        POOL.execute(() -> {
            JSONObject response = null;
            ApiException error = null;
            try {
                response = request(method, path, body);
            } catch (ApiException e) {
                error = e;
            }
            final JSONObject finalResponse = response;
            final ApiException finalError = error;
            MAIN.post(() -> {
                if (owner.isFinishing() || owner.isDestroyed()) return;
                if (finalError != null) callback.failed(finalError);
                else callback.done(finalResponse);
            });
        });
    }

    /** Appel synchrone. À ne jamais lancer sur le fil principal. */
    public JSONObject request(String method, String path, JSONObject body) throws ApiException {
        return request(method, path, body, READ_TIMEOUT);
    }

    /** Appel synchrone avec son propre délai de lecture (requêtes longues des alertes). */
    public JSONObject request(String method, String path, JSONObject body, int readTimeout) throws ApiException {
        return request(method, path, body == null ? null : body.toString().getBytes(StandardCharsets.UTF_8), readTimeout, null);
    }

    private JSONObject request(String method, String path, byte[] bytes, int readTimeout, Progress progress) throws ApiException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(server + path).openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(CONNECT_TIMEOUT);
            connection.setReadTimeout(readTimeout);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false); // une redirection ferait perdre l'en-tête Authorization
            connection.setRequestProperty("Accept", "application/json");
            // Jamais le jeton dans l'URL : les URL finissent dans les logs.
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (bytes != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) {
                    // Par morceaux de 64 Ko, pour suivre l'avancement d'un gros envoi
                    int chunk = 64 * 1024;
                    for (int at = 0; at < bytes.length; at += chunk) {
                        out.write(bytes, at, Math.min(chunk, bytes.length - at));
                        if (progress != null) progress.sent(Math.min(bytes.length, at + chunk), bytes.length);
                    }
                }
            }

            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String text = stream == null ? "" : read(stream);
            JSONObject json;
            try {
                json = text.isEmpty() ? new JSONObject() : new JSONObject(text);
            } catch (JSONException e) {
                throw new ApiException(ApiException.BAD_RESPONSE, "The server sent something that is not Nexus JSON (HTTP " + status + ").", status);
            }
            if (status >= 300) {
                JSONObject problem = json.optJSONObject("error");
                if (problem != null) throw new ApiException(problem.optString("code", "HTTP_" + status), problem.optString("message", "HTTP " + status), status);
                throw new ApiException("HTTP_" + status, "Unexpected answer: HTTP " + status + ".", status);
            }
            return json;
        } catch (IOException e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new ApiException(ApiException.NETWORK, "Server unreachable: " + reason, 0);
        } catch (IllegalArgumentException e) {
            throw new ApiException(ApiException.NETWORK, "Invalid server address.", 0);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String read(InputStream stream) throws IOException {
        try (InputStream in = stream) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** « 192.168.1.20:3000/ » devient « http://192.168.1.20:3000 ». */
    public static String normalizeServer(String input) {
        String url = input.trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        if (!url.isEmpty() && !url.contains("://")) url = "http://" + url;
        return url;
    }

    /**
     * Vrai si l'adresse circule en clair hors du réseau local. Le jeton passerait alors
     * en clair sur Internet : l'interface l'affiche en rouge.
     */
    public static boolean isExposed(String server) {
        if (!server.startsWith("http://")) return false;
        String host;
        try {
            host = new URL(server).getHost();
        } catch (IOException e) {
            return true;
        }
        if (host.equals("localhost") || host.endsWith(".local") || host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")) return false;
        if (host.startsWith("172.")) {
            String[] parts = host.split("\\.");
            try {
                int second = Integer.parseInt(parts[1]);
                return second < 16 || second > 31;
            } catch (RuntimeException e) {
                return true;
            }
        }
        return true;
    }
}
