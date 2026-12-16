package com.nexus.mobile.ui;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Dates, durées et nombres, dans la même forme que le tableau de bord. */
public final class Format {

    private Format() {
    }

    /** « 42s », « 3 min », « 2h 05m », « 4d » */
    public static String span(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s < 60) return s + "s";
        if (s < 3600) return (s / 60) + " min";
        if (s < 86400) return (s / 3600) + "h " + String.format(Locale.ROOT, "%02d", (s / 60) % 60) + "m";
        return (s / 86400) + "d";
    }

    /** « 3 min ago ». L'horloge du téléphone peut différer un peu de celle du serveur. */
    public static String ago(long at) {
        if (at <= 0) return "never";
        long elapsed = System.currentTimeMillis() - at;
        return elapsed < 5000 ? "just now" : span(elapsed) + " ago";
    }

    /** « 143 ms », « 1.5 s » */
    public static String duration(long ms) {
        return ms < 1000 ? ms + " ms" : String.format(Locale.ROOT, "%.1f s", ms / 1000f);
    }

    /** « 05:33:12 » aujourd'hui, « 14/12 05:33 » avant. */
    public static String clock(long at) {
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(at);
        Calendar now = Calendar.getInstance();
        boolean today = then.get(Calendar.YEAR) == now.get(Calendar.YEAR) && then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR);
        return new SimpleDateFormat(today ? "HH:mm:ss" : "dd/MM HH:mm", Locale.ROOT).format(new Date(at));
    }

    public static String latency(long ms) {
        return ms < 1 ? "< 1" : String.valueOf(ms);
    }

    /** « 1 agent », « 3 agents » */
    /** « 2.4 MB », « 380 KB », « 12 B » ; « ? » si inconnue. */
    public static String bytes(long n) {
        if (n < 0) return "?";
        if (n >= 1024 * 1024) return String.format(java.util.Locale.ROOT, "%.1f MB", n / (1024f * 1024f));
        if (n >= 1024) return Math.round(n / 1024f) + " KB";
        return n + " B";
    }

    public static String plural(int n, String one) {
        return n + " " + one + (n > 1 ? "s" : "");
    }
}
