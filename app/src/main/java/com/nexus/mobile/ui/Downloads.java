package com.nexus.mobile.ui;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import com.nexus.mobile.data.Api;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Où arrivent les fichiers venus du PC : Téléchargements/NEXUS du téléphone (TRANSFER), ou
 * la mémoire seulement (une image ouverte par FILES, jamais enregistrée). Aucune permission
 * depuis Android 10 ; avant, l'écriture sur le stockage est demandée une fois.
 */
final class Downloads {

    /** Le dossier, dans Téléchargements, tel que l'application l'affiche. */
    static final String WHERE = "Downloads/NEXUS";
    private static final String FOLDER = "NEXUS";
    private static final String FALLBACK_NAME = "file";
    private static final String OCTETS = "application/octet-stream";
    /** Plus aucun nom libre après tant d'essais « nom (n).ext » : on abandonne. */
    private static final int MAX_COPIES = 999;
    /** Côté le plus long d'une image ouverte : au-delà, elle est réduite à la lecture. */
    private static final int IMAGE_MAX_SIDE = 2048;

    private Downloads() {
    }

    /** Lance then une fois l'écriture permise (tout de suite depuis Android 10). */
    static void whenAllowed(NexusActivity activity, Runnable then) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            activity.afterPermission(then);
            activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, Gallery.REQUEST);
            return;
        }
        then.run();
    }

    /** Écrit le fichier dans Téléchargements/NEXUS, sans jamais en écraser un autre. */
    static Api.Sink file(Context context, String name, String mime) {
        String safe = safeName(name);
        String type = mime == null || mime.isEmpty() ? OCTETS : mime;
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? new StoreSink(context, safe, type) : new FolderSink(context, safe);
    }

    /** Garde le fichier en mémoire et le lit comme une image (FILES : rien n'est enregistré). */
    static ImageSink image() {
        return new ImageSink();
    }

    /** Le seul nom du fichier : aucun dossier, aucun caractère de contrôle. */
    static String safeName(String name) {
        String value = name == null ? "" : name;
        int cut = Math.max(value.lastIndexOf('/'), value.lastIndexOf('\\'));
        value = value.substring(cut + 1).replaceAll("[\\x00-\\x1f]", "").trim();
        return value.isEmpty() || value.equals(".") || value.equals("..") ? FALLBACK_NAME : value;
    }

    /** Android 10 et plus : MediaStore, le fichier reste caché tant qu'il n'est pas complet. */
    private static final class StoreSink implements Api.Sink {
        private final ContentResolver resolver;
        private final String name;
        private final String mime;
        private Uri uri;

        StoreSink(Context context, String name, String mime) {
            this.resolver = context.getContentResolver();
            this.name = name;
            this.mime = mime;
        }

        @Override
        public OutputStream open(long size) throws IOException {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, name);
            values.put(MediaStore.Downloads.MIME_TYPE, mime);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            try {
                uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            } catch (RuntimeException e) {
                throw new IOException("no room in Downloads", e);
            }
            if (uri == null) throw new IOException("no room in Downloads");
            OutputStream out = resolver.openOutputStream(uri);
            if (out == null) throw new IOException("Downloads is not writable");
            return out;
        }

        @Override
        public void finish() {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            resolver.update(uri, values, null, null);
        }

        @Override
        public void discard() {
            if (uri != null) resolver.delete(uri, null, null);
        }
    }

    /** Avant Android 10 : un fichier ordinaire, puis signalé à la galerie et aux fichiers. */
    private static final class FolderSink implements Api.Sink {
        private final Context context;
        private final String name;
        private File target;

        FolderSink(Context context, String name) {
            this.context = context.getApplicationContext();
            this.name = name;
        }

        @Override
        public OutputStream open(long size) throws IOException {
            File folder = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER);
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("cannot create " + WHERE);
            target = free(folder, name);
            return new FileOutputStream(target);
        }

        @Override
        public void finish() {
            MediaScannerConnection.scanFile(context, new String[]{target.getPath()}, null, null);
        }

        @Override
        public void discard() {
            if (target != null && target.exists() && !target.delete()) target.deleteOnExit();
        }

        /** « photo.jpg », sinon « photo (1).jpg », « photo (2).jpg »… */
        private static File free(File folder, String name) throws IOException {
            File file = new File(folder, name);
            int dot = name.lastIndexOf('.');
            String base = dot > 0 ? name.substring(0, dot) : name;
            String extension = dot > 0 ? name.substring(dot) : "";
            for (int n = 1; file.exists(); n++) {
                if (n > MAX_COPIES) throw new IOException("too many copies of " + name);
                file = new File(folder, String.format(Locale.ROOT, "%s (%d)%s", base, n, extension));
            }
            return file;
        }
    }

    /** En mémoire, puis lue en image (réduite si elle est très grande), hors du fil principal. */
    static final class ImageSink implements Api.Sink {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private volatile Bitmap bitmap;

        @Override
        public OutputStream open(long size) {
            return bytes;
        }

        @Override
        public void finish() throws IOException {
            byte[] data = bytes.toByteArray();
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > IMAGE_MAX_SIDE) options.inSampleSize *= 2;
            bitmap = BitmapFactory.decodeByteArray(data, 0, data.length, options);
            if (bitmap == null) throw new IOException("not a readable image");
        }

        @Override
        public void discard() {
            bitmap = null;
        }

        Bitmap bitmap() {
            return bitmap;
        }
    }
}
