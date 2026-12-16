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

    // --- Favoris ------------------------------------------------------------------------

    /** Compte un envoi de la commande « key » (cmd_id, ou app:<id> pour une application). */
    public static void used(Context context, String key) {
        SharedPreferences usage = context.getSharedPreferences(USAGE, Context.MODE_PRIVATE);
        String[] parts = usage.getString(key, "0;0").split(";");
        int count = parse(parts[0]) + 1;
        usage.edit().putString(key, count + ";" + System.currentTimeMillis()).apply();
    }

    /** Les « limit » commandes les plus envoyées, puis les plus récentes à égalité. */
    public static List<String> favourites(Context context, int limit) {
        Map<String, ?> all = context.getSharedPreferences(USAGE, Context.MODE_PRIVATE).getAll();
        List<String[]> entries = new ArrayList<>();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            if (!(entry.getValue() instanceof String)) continue;
            String[] parts = ((String) entry.getValue()).split(";");
            if (parts.length == 2) entries.add(new String[]{entry.getKey(), parts[0], parts[1]});
        }
        Collections.sort(entries, (a, b) -> {
            int byCount = Integer.compare(parse(b[1]), parse(a[1]));
            return byCount != 0 ? byCount : Long.compare(parseLong(b[2]), parseLong(a[2]));
        });
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < entries.size() && keys.size() < limit; i++) keys.add(entries.get(i)[0]);
        return keys;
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
