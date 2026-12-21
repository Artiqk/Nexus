package com.nexus.mobile.ui;

import com.nexus.mobile.data.Limits;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Dates, durées et nombres, dans la même forme que le tableau de bord. */
public final class Format {

    /** Les unités de temps, pour passer des millisecondes aux secondes, minutes, heures, jours. */
    public static final long SECOND_MS = 1000;
    public static final long MINUTE_S = 60;
    public static final long HOUR_S = 60 * MINUTE_S;
    public static final long DAY_S = 24 * HOUR_S;
    /** En deçà, une action vient de se faire : « just now ». */
    private static final long JUST_NOW_MS = 5 * SECOND_MS;

    private Format() {
    }

    /** « 42 s », « 3 min », « 2 h 05 min », « 1 d 4 h » : la seule forme d'une durée longue. */
    public static String span(long ms) {
        long s = Math.max(0, ms / SECOND_MS);
        if (s < MINUTE_S) return s + " s";
        if (s < HOUR_S) return (s / MINUTE_S) + " min";
        if (s < DAY_S) return String.format(Locale.ROOT, "%d h %02d min", s / HOUR_S, s / MINUTE_S % MINUTE_S);
        return (s / DAY_S) + " d " + (s % DAY_S / HOUR_S) + " h";
    }

    /** « 3 min ago ». L'horloge du téléphone peut différer un peu de celle du serveur. */
    public static String ago(long at) {
        if (at <= 0) return "never";
        long elapsed = System.currentTimeMillis() - at;
        return elapsed < JUST_NOW_MS ? "just now" : span(elapsed) + " ago";
    }

    /** « 12 min ago », « 2 h ago », « 3 days ago » : une seule unité, arrondie vers le bas. */
    public static String agoRounded(long at) {
        if (at <= 0) return "never";
        long s = Math.max(0, (System.currentTimeMillis() - at) / SECOND_MS);
        if (s < MINUTE_S) return "just now";
        if (s < HOUR_S) return (s / MINUTE_S) + " min ago";
        if (s < DAY_S) return (s / HOUR_S) + " h ago";
        long days = s / DAY_S;
        return days + (days == 1 ? " day ago" : " days ago");
    }

    /** « 143 ms », « 1.5 s » */
    public static String duration(long ms) {
        return ms < SECOND_MS ? ms + " ms" : tenths(ms);
    }

    /** « 0.5 s », « 12.3 s » : au dixième de seconde. */
    public static String tenths(long ms) {
        return String.format(Locale.ROOT, "%.1f s", ms / (float) SECOND_MS);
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

    /** « 2.4 MB », « 380 KB », « 12 B » ; « ? » si inconnue. */
    public static String bytes(long n) {
        if (n < 0) return "?";
        if (n >= Limits.GB) return String.format(Locale.ROOT, "%.1f GB", n / (float) Limits.GB);
        if (n >= Limits.MB) return String.format(Locale.ROOT, "%.1f MB", n / (float) Limits.MB);
        if (n >= Limits.KB) return Math.round(n / (float) Limits.KB) + " KB";
        return n + " B";
    }

    /** Une limite ronde : « 25 MB ». */
    public static String limit(long bytes) {
        return bytes / Limits.MB + " MB";
    }

    /** « 1 agent », « 3 agents », « 0 agents » */
    public static String plural(int n, String one) {
        return n + " " + one + (n == 1 ? "" : "s");
    }

    /** « 1.9 / 3.0 MB », dans l'unité du total. */
    public static String progress(long done, long total) {
        if (total >= Limits.MB) return String.format(Locale.ROOT, "%.1f / %.1f MB", done / (float) Limits.MB, total / (float) Limits.MB);
        if (total >= Limits.KB) return String.format(Locale.ROOT, "%d / %d KB", Math.round(done / (float) Limits.KB), Math.round(total / (float) Limits.KB));
        return done + " / " + Math.max(0, total) + " B";
    }

    /** « 12 Dec 2026 · 18:42 » ; « ? » si inconnue. */
    public static String date(long at) {
        if (at <= 0) return "?";
        return new SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.ENGLISH).format(new Date(at));
    }

    /** « Realtek(R) Audio » → « Realtek », « NVIDIA High Definition Audio » → « HDMI »… pour la ligne d'une sortie audio. */
    static String shortAdapter(String adapter) {
        String low = adapter.toLowerCase(java.util.Locale.ROOT);
        if (low.contains("nvidia") || low.contains("hdmi") || low.contains("display")) return "HDMI";
        if (low.contains("usb")) return "USB Audio";
        if (low.contains("bluetooth")) return "Bluetooth";
        String first = adapter.replace("(R)", "").replace("(TM)", "").trim().split("\\s+")[0];
        return first.length() > 14 ? first.substring(0, 14) : first;
    }
}
