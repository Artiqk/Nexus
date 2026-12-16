package com.nexus.mobile.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Réglages du téléphone et compteurs d'utilisation des commandes (pour les favoris de la
 * roue). Rien de secret ici : le jeton est dans TokenStore.
 */
public final class Prefs {

    private static final String FILE = "nexus";
    private static final String USAGE = "nexus_usage";

    private Prefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** Sons d'interface (envoi, succès, échec). Actifs par défaut. */
    public static boolean sounds(Context context) {
        return prefs(context).getBoolean("sounds", true);
    }

    public static void setSounds(Context context, boolean on) {
        prefs(context).edit().putBoolean("sounds", on).apply();
    }

    /** Fiche profil animée à l'ouverture d'un PC. Active par défaut. */
    public static boolean profiler(Context context) {
        return prefs(context).getBoolean("profiler", true);
    }

    public static void setProfiler(Context context, boolean on) {
        prefs(context).edit().putBoolean("profiler", on).apply();
    }

    /** Alertes en arrière-plan (PC en ligne / hors ligne, sessions). Désactivées par défaut. */
    public static boolean alerts(Context context) {
        return prefs(context).getBoolean("alerts", false);
    }

    public static void setAlerts(Context context, boolean on) {
        prefs(context).edit().putBoolean("alerts", on).apply();
    }

    /** Dernière alerte reçue, pour reprendre là où on s'était arrêté. -1 : jamais écouté. */
    public static long alertCursor(Context context) {
        return prefs(context).getLong("alert_cursor", -1);
    }

    public static void setAlertCursor(Context context, long cursor) {
        prefs(context).edit().putLong("alert_cursor", cursor).apply();
    }

    /** Les favoris ont disparu (v0.7.1) : efface les compteurs d'usage laissés par les versions précédentes. */
    public static void dropUsage(Context context) {
        context.getSharedPreferences(USAGE, Context.MODE_PRIVATE).edit().clear().apply();
    }

    private static int parse(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
