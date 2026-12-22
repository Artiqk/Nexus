package com.nexus.mobile.ui;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Base64;

import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Limits;
import com.nexus.mobile.data.Session;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * TRANSFER, du téléphone vers le PC (drop_file). Le corps JSON est écrit à la main, le contenu
 * en base64 tel quel : on évite ainsi une chaîne géante en mémoire (et l'échappement des
 * « / » par org.json).
 */
final class Upload {

    /** Le fichier est lu par morceaux de 64 Ko. */
    private static final int READ_CHUNK = (int) (64 * Limits.KB);

    /** Un fichier choisi dans le sélecteur d'Android. */
    static final class Picked {
        final Uri uri;
        final String name;
        final long size;

        Picked(Uri uri, String name, long size) {
            this.uri = uri;
            this.name = name;
            this.size = size;
        }

        String describe() {
            return name + "  ·  " + Format.bytes(size);
        }
    }

    private Upload() {
    }

    /** Le nom et la taille d'un fichier choisi (taille -1 si inconnue). */
    static Picked describe(ContentResolver resolver, Uri uri) {
        String name = null;
        long size = -1;
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int n = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int s = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (n >= 0) name = cursor.getString(n);
                if (s >= 0 && !cursor.isNull(s)) size = cursor.getLong(s);
            }
        } catch (RuntimeException e) {
            // Fournisseur sans ces colonnes : le nom vient de l'adresse
        }
        if (name == null || name.isEmpty()) name = uri.getLastPathSegment() == null ? "file" : uri.getLastPathSegment();
        return new Picked(uri, name, size);
    }

    /** Envoie drop_file ; done reçoit la commande créée, comme un POST ordinaire. */
    static void send(final NexusActivity activity, final String agentId, final String cmdId, final Picked file, Api.Progress progress, Api.Callback done) {
        send(activity, activity.getContentResolver(), agentId, cmdId, file, null, progress, done);
    }

    /**
     * folder : depuis FILES, le dossier du PC où le fichier doit aller ; null, Téléchargements\NEXUS.
     * owner : l'écran qui attend, ou null pour répondre même s'il est fermé.
     */
    static void send(final NexusActivity owner, final ContentResolver resolver, final String agentId, final String cmdId, final Picked file, final String folder, Api.Progress progress, Api.Callback done) {
        Session.api().postLarge(owner, "/api/v1/commands", () -> {
            byte[] content = read(resolver, file.uri);
            byte[] data = Base64.encode(content, Base64.NO_WRAP);
            String head = "{\"agent_id\":" + JSONObject.quote(agentId) + ",\"cmd_id\":" + JSONObject.quote(cmdId)
                    + ",\"parameters\":{" + (folder == null || folder.isEmpty() ? "" : "\"path\":" + JSONObject.quote(folder) + ",")
                    + "\"name\":" + JSONObject.quote(file.name) + ",\"data\":\"";
            byte[] start = head.getBytes(StandardCharsets.UTF_8);
            byte[] end = "\"}}".getBytes(StandardCharsets.UTF_8);
            byte[] body = new byte[start.length + data.length + end.length];
            System.arraycopy(start, 0, body, 0, start.length);
            System.arraycopy(data, 0, body, start.length, data.length);
            System.arraycopy(end, 0, body, start.length + data.length, end.length);
            return body;
        }, progress, done);
    }

    private static byte[] read(ContentResolver resolver, Uri uri) throws IOException, ApiException {
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new IOException("no content");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[READ_CHUNK];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
                if (out.size() > Limits.FILE_BYTES) throw new ApiException("FILE_TOO_LARGE", "Files are limited to " + Format.limit(Limits.FILE_BYTES) + ".", 0);
            }
            return out.toByteArray();
        }
    }
}
