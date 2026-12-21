package com.nexus.mobile.ui;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.OutputStream;

/**
 * Enregistre une capture dans Images/NEXUS du téléphone. Aucune permission depuis
 * Android 10 ; avant, l'écriture sur le stockage est demandée une fois.
 */
final class Gallery {

    /** La qualité d'une capture JPEG enregistrée. */
    private static final int JPEG_QUALITY = 92;

    static final int REQUEST = 41;
    private static final String FOLDER = "NEXUS";

    private Gallery() {
    }

    static void save(final NexusActivity activity, final Bitmap image, final String mime) {
        save(activity, image, mime, null);
    }

    /** saved, s'il est donné, remplace le message de réussite (la page le dit elle-même). */
    static void save(final NexusActivity activity, final Bitmap image, final String mime, final Runnable saved) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            activity.afterPermission(() -> write(activity, image, mime, saved));
            activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST);
            return;
        }
        write(activity, image, mime, saved);
    }

    private static void write(NexusActivity activity, Bitmap image, String mime, Runnable saved) {
        boolean png = !"image/jpeg".equals(mime);
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, "nexus-" + System.currentTimeMillis() + (png ? ".png" : ".jpg"));
        values.put(MediaStore.Images.Media.MIME_TYPE, png ? "image/png" : "image/jpeg");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + FOLDER);
        ContentResolver resolver = activity.getContentResolver();
        Uri uri;
        try {
            uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        } catch (RuntimeException e) {
            uri = null;
        }
        if (uri == null) {
            activity.toast("Could not save the image.");
            return;
        }
        try (OutputStream out = resolver.openOutputStream(uri)) {
            image.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
            if (saved != null) saved.run();
            else activity.toast(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? "Saved in Pictures/" + FOLDER + "." : "Saved in your pictures.");
        } catch (Exception e) {
            resolver.delete(uri, null, null);
            activity.toast("Could not save the image.");
        }
    }
}
