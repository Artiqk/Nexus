package com.nexus.mobile.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;

/** Le presse-papiers du téléphone (CLIPBOARD) : texte seulement. */
final class PhoneClipboard {

    /** Le nom de l'élément copié, montré par certains claviers. */
    private static final String LABEL = "Nexus";
    /** L'aperçu sur la page s'arrête là. */
    private static final int PREVIEW_CHARS = 28;
    private static final String ELLIPSIS = "…";

    private PhoneClipboard() {
    }

    /** Le texte du presse-papiers, ou null s'il est vide (ou si Android en refuse la lecture). */
    static String read(Context context) {
        ClipboardManager manager = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager == null || !manager.hasPrimaryClip()) return null;
        ClipData clip = manager.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return null;
        CharSequence text = clip.getItemAt(0).coerceToText(context);
        return text == null || text.length() == 0 ? null : text.toString();
    }

    static void write(Context context, String text) {
        ClipboardManager manager = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager != null) manager.setPrimaryClip(ClipData.newPlainText(LABEL, text));
    }

    /** « "192.168.1.50:8080" », sur une ligne, coupé s'il est long. */
    static String preview(String text) {
        String line = text.replaceAll("\\s+", " ").trim();
        return "\"" + (line.length() > PREVIEW_CHARS ? line.substring(0, PREVIEW_CHARS - 1) + ELLIPSIS : line) + "\"";
    }
}
