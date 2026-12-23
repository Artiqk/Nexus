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
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Client de l'API REST du serveur (port 3000). Aucune bibliothèque : HttpURLConnection et
 * org.json, fournis par Android.
 *
 * Chaque appel part sur un fil d'arrière-plan et sa réponse revient sur le fil principal,
 * seulement si l'écran qui l'a demandée est encore ouvert.
 */
public final class Api {

    /** 127.x, 10.x, 172.16 à 172.31, 192.168.x, en quatre nombres : « 10.exemple.com » n'en est pas une. */
    private static final Pattern PRIVATE_IPV4 = Pattern.compile("(127\\.N|10\\.N|172\\.(1[6-9]|2\\d|3[01])|192\\.168)\\.N\\.N".replace("N", "(0|[1-9]\\d{0,2})"));
    private static final Pattern NUMBER = Pattern.compile("\\d+|0x[0-9a-f]*");
    /** IPv6 locales uniques, fc00::/7 : les sept premiers bits. */
    private static final int UNIQUE_LOCAL = 0xFC;
    private static final int UNIQUE_LOCAL_MASK = 0xFE;

    public interface Callback {
        void done(JSONObject body);

        void failed(ApiException error);
    }

    public static final String COMMANDS = "/api/v1/commands";

    /** Avancement d'un envoi : octets partis sur le total. Appelé sur le fil principal. */
    public interface Progress {
        void sent(long done, long total);
    }

    /** Fabrique le corps d'une requête, hors du fil principal (lecture d'un fichier). */
    public interface Body {
        byte[] build() throws IOException, ApiException;
    }

    /**
     * Où écrire un fichier téléchargé, ouvert hors du fil principal une fois sa taille connue
     * (-1 si le serveur ne la donne pas). finish() est appelé après la dernière écriture, et
     * discard() si le téléchargement échoue en route.
     */
    public interface Sink {
        OutputStream open(long size) throws IOException;

        void finish() throws IOException;

        void discard();
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int CONNECT_TIMEOUT = 8_000;
    private static final int READ_TIMEOUT = 15_000;
    /** Un gros envoi ou un téléchargement peut rester longtemps sans réponse complète. */
    private static final int TRANSFER_TIMEOUT = 120_000;
    /** Les gros corps partent et arrivent par morceaux de 64 Ko, pour suivre l'avancement. */
    private static final int CHUNK = 64 * 1024;
    /** Lecture d'une réponse JSON ordinaire. */
    private static final int READ_BUFFER = 16 * 1024;
    private static final int FIRST_ERROR_STATUS = 400;
    private static final int FIRST_REDIRECT_STATUS = 300;
    private static final String JSON_TYPE = "application/json";

    private final String server;
    private final String token;

    /** @param token null pour l'appairage, seule route ouverte sans jeton */
    public Api(String server, String token) {
        this.server = server;
        this.token = token;
    }

    /** Un corps JSON : clé, valeur, clé, valeur... Une valeur null est laissée de côté. */
    public static JSONObject body(Object... pairs) {
        JSONObject body = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) body.put((String) pairs[i], pairs[i + 1]);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return body;
    }

    public void get(Activity owner, String path, Callback callback) {
        call(owner, "GET", path, null, callback);
    }

    public void post(Activity owner, String path, JSONObject body, Callback callback) {
        call(owner, "POST", path, body, callback);
    }

    /** Envoie une commande, signée par ce téléphone (CommandKey). parameters peut être null. */
    public void command(Activity owner, String agentId, String cmdId, JSONObject parameters, Callback callback) {
        String text = parameters == null ? "{}" : parameters.toString();
        run(owner, () -> request("POST", COMMANDS, CommandKey.body(agentId, cmdId, text), READ_TIMEOUT, null), callback);
    }

    public void put(Activity owner, String path, JSONObject body, Callback callback) {
        call(owner, "PUT", path, body, callback);
    }

    public void delete(Activity owner, String path, Callback callback) {
        call(owner, "DELETE", path, null, callback);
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
                response = request("POST", path, bytes, TRANSFER_TIMEOUT, (done, total) -> MAIN.post(() -> {
                    if (!gone(owner)) progress.sent(done, total);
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
                if (gone(owner)) return;
                if (finalError != null) callback.failed(finalError);
                else callback.done(finalResponse);
            });
        });
    }

    /**
     * Télécharge les octets d'une route (GET /commands/:id/file) dans sink, hors du fil
     * principal, en signalant l'avancement. done reçoit un objet vide une fois tout écrit.
     */
    public void download(final Activity owner, final String path, final Sink sink, final Progress progress, final Callback done) {
        POOL.execute(() -> {
            ApiException error = null;
            try {
                fetch(path, sink, (got, total) -> MAIN.post(() -> {
                    if (!owner.isFinishing() && !owner.isDestroyed()) progress.sent(got, total);
                }));
            } catch (ApiException e) {
                error = e;
            } catch (RuntimeException e) {
                // Jamais un fil qui meurt en silence : l'écran attendrait pour toujours
                error = new ApiException("DOWNLOAD_FAILED", "Download failed: " + e.getMessage(), 0);
            }
            if (error != null) sink.discard();
            final ApiException finalError = error;
            MAIN.post(() -> {
                if (owner.isFinishing() || owner.isDestroyed()) return;
                if (finalError != null) done.failed(finalError);
                else done.done(new JSONObject());
            });
        });
    }

    private void fetch(String path, Sink sink, Progress progress) throws ApiException {
        HttpURLConnection connection = null;
        try {
            connection = open("GET", path, TRANSFER_TIMEOUT);
            int status = connection.getResponseCode();
            if (status >= FIRST_REDIRECT_STATUS) {
                InputStream stream = connection.getErrorStream();
                throw problem(status, stream == null ? "" : read(stream));
            }
            long total = connection.getContentLengthLong();
            OutputStream out;
            try {
                out = sink.open(total);
            } catch (IOException | RuntimeException e) {
                throw phoneSide(e);
            }
            try (InputStream in = connection.getInputStream(); OutputStream target = out) {
                byte[] buffer = new byte[CHUNK];
                long got = 0;
                int n;
                while ((n = in.read(buffer)) != -1) {
                    target.write(buffer, 0, n);
                    got += n;
                    progress.sent(got, total);
                }
            }
            try {
                sink.finish();
            } catch (IOException | RuntimeException e) {
                throw phoneSide(e);
            }
        } catch (IOException e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new ApiException(ApiException.NETWORK, "Download interrupted: " + reason, 0);
        } catch (IllegalArgumentException e) {
            throw new ApiException(ApiException.NETWORK, "Invalid server address.", 0);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** Le fichier est bien arrivé, mais le téléphone n'a pas pu l'écrire ou le lire. */
    private static ApiException phoneSide(Exception e) {
        return new ApiException("PHONE_STORAGE", "This phone could not keep the file: " + e.getMessage() + ".", 0);
    }

    private void call(Activity owner, String method, String path, JSONObject body, Callback callback) {
        run(owner, () -> request(method, path, body), callback);
    }

    private interface Request {
        JSONObject send() throws ApiException;
    }

    private static void run(final Activity owner, final Request request, final Callback callback) {
        POOL.execute(() -> {
            JSONObject response = null;
            ApiException error = null;
            try {
                response = request.send();
            } catch (ApiException e) {
                error = e;
            }
            final JSONObject finalResponse = response;
            final ApiException finalError = error;
            MAIN.post(() -> {
                if (gone(owner)) return;
                if (finalError != null) callback.failed(finalError);
                else callback.done(finalResponse);
            });
        });
    }

    /** Vrai si l'écran qui attend la réponse est fermé ; owner null : personne à attendre, on répond toujours. */
    static boolean gone(Activity owner) {
        return owner != null && (owner.isFinishing() || owner.isDestroyed());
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
            connection = open(method, path, readTimeout);
            connection.setRequestProperty("Accept", JSON_TYPE);
            if (bytes != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", JSON_TYPE + "; charset=utf-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) {
                    for (int at = 0; at < bytes.length; at += CHUNK) {
                        out.write(bytes, at, Math.min(CHUNK, bytes.length - at));
                        if (progress != null) progress.sent(Math.min(bytes.length, at + CHUNK), bytes.length);
                    }
                }
            }

            int status = connection.getResponseCode();
            InputStream stream = status >= FIRST_ERROR_STATUS ? connection.getErrorStream() : connection.getInputStream();
            String text = stream == null ? "" : read(stream);
            if (status >= FIRST_REDIRECT_STATUS) throw problem(status, text);
            return parse(status, text);
        } catch (IOException e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new ApiException(ApiException.NETWORK, "Server unreachable: " + reason, 0);
        } catch (IllegalArgumentException e) {
            throw new ApiException(ApiException.NETWORK, "Invalid server address.", 0);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private HttpURLConnection open(String method, String path, int readTimeout) throws IOException, ApiException {
        if (isExposed(server)) throw new ApiException(ApiException.EXPOSED, "Refused: http:// outside your local network. Use https://.", 0);
        HttpURLConnection connection = (HttpURLConnection) new URL(server + path).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(CONNECT_TIMEOUT);
        connection.setReadTimeout(readTimeout);
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false); // une redirection ferait perdre l'en-tête Authorization
        // Jamais le jeton dans l'URL : les URL finissent dans les logs.
        if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
        return connection;
    }

    private static JSONObject parse(int status, String text) throws ApiException {
        try {
            return text.isEmpty() ? new JSONObject() : new JSONObject(text);
        } catch (JSONException e) {
            throw new ApiException(ApiException.BAD_RESPONSE, "The server sent something that is not Nexus JSON (HTTP " + status + ").", status);
        }
    }

    /** Une réponse d'erreur : le code et le message du serveur, s'il les a donnés. */
    private static ApiException problem(int status, String text) throws ApiException {
        JSONObject problem = parse(status, text).optJSONObject("error");
        if (problem != null) return new ApiException(problem.optString("code", "HTTP_" + status), problem.optString("message", "HTTP " + status), status);
        return new ApiException("HTTP_" + status, "Unexpected answer: HTTP " + status + ".", status);
    }

    private static String read(InputStream stream) throws IOException {
        try (InputStream in = stream) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[READ_BUFFER];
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
     * Vrai si l'adresse circulerait en clair hors du réseau local : le jeton serait lisible en
     * chemin, donc open() la refuse. L'agent applique la même règle (ServerAddress.cs).
     */
    public static boolean isExposed(String server) {
        try {
            URL url = new URL(server);
            return !"https".equals(url.getProtocol()) && !isLocal(url.getHost().toLowerCase(Locale.ROOT));
        } catch (IOException e) {
            return true;
        }
    }

    private static boolean isLocal(String host) throws IOException {
        if (host.startsWith("[")) {
            // Une adresse IPv6 écrite en chiffres : getByName la lit sans interroger le DNS
            InetAddress ip = InetAddress.getByName(host.substring(1, host.length() - 1));
            return ip.isLoopbackAddress() || ip.isLinkLocalAddress() || ip.isSiteLocalAddress()
                    || (ip instanceof Inet6Address && (ip.getAddress()[0] & UNIQUE_LOCAL_MASK) == UNIQUE_LOCAL);
        }
        if (PRIVATE_IPV4.matcher(host).matches()) return true;
        // Un nom sans point (« desktop ») ne se résout que sur le réseau local ; un nombre seul est une adresse IP
        if (!host.contains(".")) return !host.isEmpty() && !NUMBER.matcher(host).matches();
        return host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa");
    }
}
