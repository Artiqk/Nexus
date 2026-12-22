package com.nexus.mobile.data;

import java.util.Locale;

/** Le code d'appairage : huit lettres ou chiffres, écrits « K7QF-2M9X ». */
public final class PairingCode {

    private static final int LENGTH = 8;
    private static final int HALF = 4;

    private PairingCode() {
    }

    /** Les seuls caractères du code, en majuscules, sans le tiret ni rien d'autre. */
    public static String clean(CharSequence typed) {
        String code = typed.toString().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return code.length() > LENGTH ? code.substring(0, LENGTH) : code;
    }

    /** Le tiret vient seul après la quatrième lettre ; deleting : il part avec elle, sans bloquer l'effacement. */
    public static String format(String clean, boolean deleting) {
        if (clean.length() < HALF || (clean.length() == HALF && deleting)) return clean;
        return clean.substring(0, HALF) + "-" + clean.substring(HALF);
    }

    public static boolean isComplete(String clean) {
        return clean.length() == LENGTH;
    }
}
