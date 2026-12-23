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
    /**
     * Animation d'ouverture (HACK → menu) : 0 (aucune), IntroOverlay.IRIS (par défaut) ou
     * IntroOverlay.WAVE. Qui l'avait coupée avant le choix (opening_animation à false) la garde coupée.
     */
    public static int openingStyle(Context context) {
        SharedPreferences p = prefs(context);
        return p.getInt("opening_style", p.getBoolean("opening_animation", true) ? com.nexus.mobile.widget.IntroOverlay.IRIS : 0);
    }

    public static void setOpeningStyle(Context context, int style) {
        prefs(context).edit().putInt("opening_style", style).apply();
    }

    public static boolean sounds(Context context) {
        return prefs(context).getBoolean("sounds", true);
    }

    public static void setSounds(Context context, boolean on) {
        prefs(context).edit().putBoolean("sounds", on).apply();
    }

    /** Vague de carrés autour de la case principale pendant une commande. Active par défaut. */
    public static boolean commandWave(Context context) {
        return prefs(context).getBoolean("command_wave", true);
    }

    public static void setCommandWave(Context context, boolean on) {
        prefs(context).edit().putBoolean("command_wave", on).apply();
    }

    /** Police des titres : Ui.PIXEL (par défaut), PLEX, INTER ou ALBERT. "sans_titles" est le choix d'avant la 0.41. */
    public static int titleFont(Context context) {
        return prefs(context).getInt("title_font", prefs(context).getBoolean("sans_titles", false) ? 1 : 0);
    }

    public static void setTitleFont(Context context, int font) {
        prefs(context).edit().putInt("title_font", font).apply();
    }

    /** Graisse des titres, commune aux polices réglables : 100 à 900 par pas de 100 (Ui.maxWeight). */
    public static int titleWeight(Context context) {
        return prefs(context).getInt("title_weight", 600);
    }

    public static void setTitleWeight(Context context, int weight) {
        prefs(context).edit().putInt("title_weight", weight).apply();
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

    /** Ouvrir le résultat complet tout seul à la fin de cette commande (AUTO DETAILS). */
    public static boolean autoDetails(Context context, String key) {
        return prefs(context).getBoolean("auto_details." + key, false);
    }

    public static void setAutoDetails(Context context, String key, boolean on) {
        prefs(context).edit().putBoolean("auto_details." + key, on).apply();
    }

    /**
     * Commande sensible : on maintient 0,5 s pour l'envoyer (l'hexagone se remplit). Par défaut,
     * celles que le serveur marque « confirm » ; KILL l'est toujours.
     */
    public static boolean holdToRun(Context context, Catalogue.Command def) {
        if (CommandIds.PROCESS_KILL.equals(def.id)) return true;
        return prefs(context).getBoolean("hold." + def.id, def.confirm);
    }

    public static void setHoldToRun(Context context, String cmdId, boolean on) {
        prefs(context).edit().putBoolean("hold." + cmdId, on).apply();
    }

    /** Une commande qui a sa propre page : l'ouvrir au résultat (vrai), ou rester sur les détails. */
    public static boolean openPage(Context context, String cmdId) {
        return prefs(context).getBoolean("page." + cmdId, true);
    }

    public static void setOpenPage(Context context, String cmdId, boolean on) {
        prefs(context).edit().putBoolean("page." + cmdId, on).apply();
    }

    /** SHELL : le rail MODE sur CONSOLE. */
    public static boolean shellConsole(Context context) {
        return prefs(context).getBoolean("shell.console", false);
    }

    public static void setShellConsole(Context context, boolean on) {
        prefs(context).edit().putBoolean("shell.console", on).apply();
    }

    /** SCREAMER : le rail FACE sur SMILER. */
    public static boolean screamerSmiler(Context context) {
        return prefs(context).getBoolean("screamer.smiler", false);
    }

    public static void setScreamerSmiler(Context context, boolean on) {
        prefs(context).edit().putBoolean("screamer.smiler", on).apply();
    }

    /** PROCESSES : seulement les programmes de l'utilisateur (Windows et ses services masqués). */
    public static boolean userProgramsOnly(Context context) {
        return prefs(context).getBoolean("processes.user_only", true);
    }

    public static void setUserProgramsOnly(Context context, boolean on) {
        prefs(context).edit().putBoolean("processes.user_only", on).apply();
    }

    /** SCREENSHOT : les écrans choisis pour ce PC (« 1,2 ») ; vide pour tous. */
    public static String screens(Context context, String agentId) {
        return prefs(context).getString("screens." + agentId, "");
    }

    public static void setScreens(Context context, String agentId, String screens) {
        prefs(context).edit().putString("screens." + agentId, screens).apply();
    }

    /** Combien d'écrans a ce PC, d'après sa dernière réponse (0 : inconnu). */
    public static int screenCount(Context context, String agentId) {
        return prefs(context).getInt("screen_count." + agentId, 0);
    }

    public static void setScreenCount(Context context, String agentId, int count) {
        prefs(context).edit().putInt("screen_count." + agentId, count).apply();
    }

    /** Vrai si la routine est celle que ce téléphone a enregistrée ou lancée en dernier. */
    public static boolean knowsRoutine(Context context, Routine routine) {
        return routine.fingerprint().equals(prefs(context).getString("routine." + routine.id, null));
    }

    /** id : celui du serveur, que routine n'a pas encore si elle vient d'être créée. */
    public static void keepRoutine(Context context, long id, Routine routine) {
        prefs(context).edit().putString("routine." + id, routine.fingerprint()).apply();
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
