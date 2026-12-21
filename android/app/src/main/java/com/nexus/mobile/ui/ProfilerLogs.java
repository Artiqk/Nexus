package com.nexus.mobile.ui;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.widget.Palette;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * PROFILER › \\LOGS : quatre faits en haut (allumé depuis, depuis combien de temps,
 * plantages sur 7 jours, redémarrage en attente), des filtres, puis la chronologie des
 * 7 derniers jours groupée par jour. Toucher une ligne montre ce que Windows en dit, en clair.
 * Une seule commande event_log, relue à chaque ouverture de la page.
 */
final class ProfilerLogs {

    private static final float FACT_PAD_DP = 6;
    private static final float FACT_GAP_DP = 6;
    private static final float FILTERS_TOP_DP = 14;
    private static final float DAY_TOP_DP = 16;
    private static final float ROW_PAD_DP = 7;
    private static final float TIME_DP = 52;
    private static final float KIND_DP = 84;
    private static final float DETAIL_PAD_DP = 10;
    private static final float KEY_DP = 72;
    private static final float BORDER_DP = 1;
    private static final long DAY_MS = 86_400_000L;
    private static final long HOUR_MS = 3_600_000L;
    private static final long MINUTE_MS = 60_000L;

    /** Les filtres : un nom, et les types d'événements qu'il garde (vide : tous). */
    private static final String[][] FILTERS = {
            {"ALL"}, {"BOOT", "boot", "shutdown"}, {"SLEEP", "sleep"}, {"CRASH", "crash"}, {"UPDATE", "update"},
    };

    private final NexusActivity activity;
    private final Agent agent;
    private final LinearLayout view;
    private final LinearLayout facts;
    private final LinearLayout filters;
    private final LinearLayout timeline;
    private final TextView note;
    private JSONArray events = new JSONArray();
    private int filter;
    /** La ligne ouverte (son rang dans events), ou -1. */
    private int open = -1;
    private boolean busy;

    ProfilerLogs(NexusActivity activity, Agent agent) {
        this.activity = activity;
        this.agent = agent;
        view = Ui.column(activity);
        facts = Ui.row(activity);
        view.addView(facts, Ui.fill());
        filters = Ui.row(activity);
        view.addView(filters, Ui.margins(Ui.fill(), activity, FILTERS_TOP_DP, 0));
        note = Ui.mono(activity, "", TextSize.CAPTION, Palette.BRUME);
        view.addView(note, Ui.margins(Ui.fill(), activity, DAY_TOP_DP, 0));
        timeline = Ui.column(activity);
        view.addView(timeline, Ui.fill());
        showFilters();
    }

    View view() {
        return view;
    }

    /** Relit le journal du PC. */
    void load() {
        if (busy) return;
        if (!agent.commands.contains(CommandIds.EVENT_LOG)) {
            note.setText("> this PC does not share its event log (update its agent)");
            note.setTextColor(Palette.ALERTE_TEXTE);
            return;
        }
        busy = true;
        note.setText("> reading the last 7 days of " + agent.name);
        note.setTextColor(Palette.BRUME);
        Ui.gone(note, false);
        Runner.run(activity, agent.id, CommandIds.EVENT_LOG, null, (command, error) -> {
            busy = false;
            if (error != null && activity.handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                Sfx.failure(activity);
                note.setText("> event log failed\n> " + Runner.why(command, error));
                note.setTextColor(Palette.ALERTE_TEXTE);
                return;
            }
            Sfx.success(activity);
            JSONObject result = (JSONObject) command.result;
            events = result.optJSONArray("events") == null ? new JSONArray() : result.optJSONArray("events");
            open = -1;
            showFacts(result);
            showTimeline();
        });
    }

    // --- Les quatre faits ----------------------------------------------------------------------

    private void showFacts(JSONObject r) {
        facts.removeAllViews();
        long up = r.optLong("up_since", 0);
        int crashes = r.optInt("crashes_7d", 0);
        boolean pending = r.optBoolean("pending_restart", false);
        fact("UP SINCE", up > 0 ? upSince(up) : "--", Palette.CRAIE);
        fact("UPTIME", up > 0 ? uptime(System.currentTimeMillis() - up) : "--", Palette.CRAIE);
        fact("CRASHES 7D", String.valueOf(crashes), crashes > 0 ? Palette.ALERTE_TEXTE : Palette.CRAIE);
        fact("PENDING", pending ? "restart" : "none", pending ? Palette.CYAN : Palette.BRUME);
    }

    private void fact(String key, String value, int color) {
        LinearLayout box = Ui.column(activity);
        int pad = Ui.dp(activity, FACT_PAD_DP);
        box.setPadding(pad, pad, pad, pad);
        box.setBackground(new Outline(Palette.TRAIT, Ui.dp(activity, BORDER_DP)));
        box.addView(Ui.mono(activity, key, TextSize.LEGEND - 2, Palette.BRUME), Ui.fill());
        TextView text = Ui.mono(activity, value, TextSize.SMALL, color);
        text.setTypeface(Ui.bold(activity));
        text.setSingleLine(true);
        box.addView(text, Ui.fill());
        LinearLayout.LayoutParams params = Ui.weight(1);
        if (facts.getChildCount() > 0) params.leftMargin = Ui.dp(activity, FACT_GAP_DP);
        facts.addView(box, params);
    }

    /** « 09:12 » aujourd'hui, « Mon 09:12 » cette semaine, sinon « 12 Dec ». */
    private static String upSince(long at) {
        long age = System.currentTimeMillis() - at;
        if (sameDay(at, System.currentTimeMillis())) return new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(at));
        if (age < 7 * DAY_MS) return new SimpleDateFormat("EEE HH:mm", Locale.ENGLISH).format(new Date(at));
        return new SimpleDateFormat("d MMM", Locale.ENGLISH).format(new Date(at));
    }

    static String uptime(long ms) {
        if (ms >= DAY_MS) return (ms / DAY_MS) + " d " + ((ms % DAY_MS) / HOUR_MS) + " h";
        if (ms >= HOUR_MS) return (ms / HOUR_MS) + " h " + ((ms % HOUR_MS) / MINUTE_MS) + " min";
        return Math.max(1, ms / MINUTE_MS) + " min";
    }

    // --- Filtres --------------------------------------------------------------------------------

    private void showFilters() {
        filters.removeAllViews();
        for (int i = 0; i < FILTERS.length; i++) {
            final int which = i;
            boolean on = i == filter;
            TextView button = Ui.mono(activity, FILTERS[i][0], TextSize.LEGEND, on ? Palette.NOIR : Palette.CRAIE);
            button.setTypeface(Ui.pixel(activity));
            button.setGravity(Gravity.CENTER);
            int pad = Ui.dp(activity, FACT_PAD_DP);
            button.setPadding(0, pad, 0, pad);
            if (on) button.setBackgroundColor(Palette.CRAIE);
            else button.setBackground(new Outline(Palette.CRAIE, Ui.dp(activity, BORDER_DP)));
            button.setClickable(true);
            button.setOnClickListener(v -> {
                if (filter == which) return;
                Sfx.select(activity);
                filter = which;
                open = -1;
                showFilters();
                showTimeline();
            });
            LinearLayout.LayoutParams params = Ui.weight(1);
            if (i > 0) params.leftMargin = Ui.dp(activity, FACT_GAP_DP);
            filters.addView(button, params);
        }
    }

    private boolean kept(String kind) {
        if (FILTERS[filter].length == 1) return true;
        for (int i = 1; i < FILTERS[filter].length; i++) if (FILTERS[filter][i].equals(kind)) return true;
        return false;
    }

    // --- Chronologie ----------------------------------------------------------------------------

    private void showTimeline() {
        timeline.removeAllViews();
        String day = null;
        int shown = 0;
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            if (e == null || !kept(e.optString("kind"))) continue;
            long at = e.optLong("at");
            String label = dayLabel(at);
            if (!label.equals(day)) {
                day = label;
                timeline.addView(Ui.mono(activity, label, TextSize.LEGEND, Palette.ENCRE_DOUCE), Ui.margins(Ui.fill(), activity, DAY_TOP_DP, 0));
            }
            timeline.addView(row(i, e), Ui.fill());
            if (i == open) timeline.addView(details(e), Ui.fill());
            shown++;
        }
        note.setText(shown == 0 ? "> nothing of this kind in the last 7 days" : "");
        note.setTextColor(Palette.BRUME);
        Ui.gone(note, shown > 0);
    }

    private LinearLayout row(final int index, JSONObject e) {
        boolean opened = index == open;
        LinearLayout line = Ui.row(activity);
        int pad = Ui.dp(activity, ROW_PAD_DP);
        line.setPadding(opened ? pad : 0, pad, pad, pad);
        if (opened) line.setBackgroundColor(Palette.CRAIE);
        String kind = e.optString("kind");
        line.addView(Ui.mono(activity, new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(e.optLong("at"))), TextSize.SMALL,
                opened ? Palette.NOIR : Palette.CRAIE), new LinearLayout.LayoutParams(Ui.dp(activity, TIME_DP), LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView tag = Ui.mono(activity, kind.toUpperCase(Locale.ROOT), TextSize.CAPTION, opened ? Palette.NOIR : color(kind));
        tag.setTypeface(Ui.pixel(activity));
        line.addView(tag, new LinearLayout.LayoutParams(Ui.dp(activity, KIND_DP), LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView title = Ui.mono(activity, e.optString("title"), TextSize.SMALL, opened ? Palette.NOIR : Palette.CRAIE);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(title, Ui.weight(1));
        line.setClickable(true);
        line.setOnClickListener(v -> {
            Sfx.select(activity);
            open = open == index ? -1 : index;
            showTimeline();
        });
        return line;
    }

    /** Ce que Windows en dit : les champs nommés par l'agent, un par ligne. */
    private LinearLayout details(JSONObject e) {
        LinearLayout box = Ui.column(activity);
        int pad = Ui.dp(activity, DETAIL_PAD_DP);
        box.setPadding(pad, pad, pad, pad);
        box.setBackground(new Outline(Palette.CRAIE, Ui.dp(activity, BORDER_DP)));
        JSONObject fields = e.optJSONObject("details");
        List<String> keys = new ArrayList<>();
        if (fields != null) for (Iterator<String> it = fields.keys(); it.hasNext(); ) keys.add(it.next());
        for (String key : keys) {
            LinearLayout line = Ui.row(activity);
            line.setGravity(Gravity.TOP);
            line.addView(Ui.mono(activity, key, TextSize.CAPTION, Palette.BRUME), new LinearLayout.LayoutParams(Ui.dp(activity, KEY_DP), LinearLayout.LayoutParams.WRAP_CONTENT));
            line.addView(Ui.mono(activity, fields.optString(key), TextSize.CAPTION, Palette.CRAIE), Ui.weight(1));
            box.addView(line, Ui.fill());
        }
        String same = sameCount(e);
        if (same != null) box.addView(Ui.mono(activity, same, TextSize.CAPTION, Palette.ALERTE_TEXTE), Ui.fill());
        if (keys.isEmpty() && same == null) box.addView(Ui.mono(activity, "no more detail from Windows", TextSize.CAPTION, Palette.BRUME), Ui.fill());
        return box;
    }

    /** Un plantage de programme : combien de fois ce même titre revient sur la semaine. */
    private String sameCount(JSONObject e) {
        if (!"crash".equals(e.optString("kind"))) return null;
        int count = 0;
        for (int i = 0; i < events.length(); i++) {
            JSONObject other = events.optJSONObject(i);
            if (other != null && e.optString("title").equals(other.optString("title"))) count++;
        }
        return count > 1 ? "happened " + count + " times this week" : null;
    }

    private static int color(String kind) {
        switch (kind) {
            case "boot":
                return Palette.CYAN;
            case "crash":
                return Palette.ALERTE_TEXTE;
            case "update":
                return Palette.CRAIE;
            default:
                return Palette.BRUME;
        }
    }

    private static String dayLabel(long at) {
        long now = System.currentTimeMillis();
        if (sameDay(at, now)) return "TODAY";
        if (sameDay(at, now - DAY_MS)) return "YESTERDAY";
        return new SimpleDateFormat("d MMM", Locale.ENGLISH).format(new Date(at)).toUpperCase(Locale.ROOT);
    }

    private static boolean sameDay(long a, long b) {
        Calendar x = Calendar.getInstance();
        x.setTimeInMillis(a);
        Calendar y = Calendar.getInstance();
        y.setTimeInMillis(b);
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
    }

    /** Un cadre fin d'une couleur, sans fond. */
    private static final class Outline extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint();

        Outline(int color, float width) {
            paint.setColor(color);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(width);
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float half = paint.getStrokeWidth() / 2;
            canvas.drawRect(b.left + half, b.top + half, b.right - half, b.bottom - half, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }
}
