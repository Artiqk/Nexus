package com.nexus.mobile.ui;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TableLayout;

import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.widget.Palette;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * TRACEROUTE : le chemin jusqu'à l'hôte, un relais par ligne avec son temps et une barre.
 * Le plus gros saut est en rouge ; un relais qui ne répond pas affiche « * ».
 */
public class TraceActivity extends ResultPage {

    private static final String[] HEAD = {"HOP", "ADDRESS", "MS"};
    private static final float[] WEIGHTS = {0.6f, 3, 0.8f};
    private static final String SILENT = "*";
    private static final float BAR_DP = 3;
    private static final float BAR_LEFT_DP = 8;
    private static final float BAR_BOTTOM_DP = 4;

    private final List<JSONObject> hops = new ArrayList<>();
    private JSONObject chosen;
    private long slowest;
    private int jumpIndex = -1;
    private long jump;

    @Override
    String cmdId() {
        return CommandIds.TRACEROUTE;
    }

    @Override
    String title() {
        return "Traceroute";
    }

    /** Il faut un hôte : la page ne relance pas seule. */
    @Override
    boolean canRunAlone() {
        return false;
    }

    @Override
    void show(JSONObject result) {
        hops.clear();
        JSONArray list = result.optJSONArray("hops");
        for (int i = 0; list != null && i < list.length(); i++) if (list.optJSONObject(i) != null) hops.add(list.optJSONObject(i));
        // Le plus lent, et le plus gros saut d'un relais au suivant
        slowest = 0;
        jump = 0;
        jumpIndex = -1;
        long previous = 0;
        for (int i = 0; i < hops.size(); i++) {
            if (!answered(hops.get(i))) continue;
            long ms = hops.get(i).optLong("ms");
            slowest = Math.max(slowest, ms);
            if (ms - previous > jump) {
                jump = ms - previous;
                jumpIndex = i;
            }
            previous = ms;
        }
        String host = result.optString("host", "");
        long last = hops.isEmpty() || !answered(hops.get(hops.size() - 1)) ? -1 : hops.get(hops.size() - 1).optLong("ms");
        subtitle.setText((host + " · " + Format.plural(hops.size(), "hop") + (last >= 0 ? " · " + last + " ms" : "")).toUpperCase(Locale.ROOT));
        if (!result.optBoolean("reached", true)) say("> " + host + " did not answer at the end", true);
        draw();
    }

    private void draw() {
        content.removeAllViews();
        addHead(HEAD, WEIGHTS);
        for (int i = 0; i < hops.size(); i++) {
            final JSONObject hop = hops.get(i);
            boolean ok = answered(hop);
            boolean red = i == jumpIndex && hops.size() > 1;
            int ink = red ? Palette.ALERTE_TEXTE : ok ? Palette.CRAIE : Palette.BRUME;
            String[] values = {String.valueOf(hop.optInt("hop", i + 1)), ok ? hop.optString("address") : SILENT, ok ? String.valueOf(hop.optLong("ms")) : "—"};
            LinearLayout line = addRow(values, WEIGHTS, new int[]{Palette.BRUME, ok ? Palette.CRAIE : Palette.BRUME, ink}, hop == chosen, () -> {
                chosen = chosen == hop ? null : hop;
                draw();
            });
            if (ok && slowest > 0) addBar(hop.optLong("ms"), red);
        }
        if (chosen == null) {
            Ui.gone(details, true);
            return;
        }
        TableLayout facts = openDetails();
        Blocks.fact(facts, "HOP", String.valueOf(chosen.optInt("hop")), false);
        Blocks.fact(facts, "ADDRESS", answered(chosen) ? chosen.optString("address") : "did not answer", false);
        if (answered(chosen)) Blocks.fact(facts, "TIME", chosen.optLong("ms") + " ms", false);
    }

    /** La barre du temps, sous la ligne, proportionnelle au relais le plus lent. */
    private void addBar(long ms, boolean red) {
        LinearLayout track = Ui.row(this);
        track.setPadding(Ui.dp(this, BAR_LEFT_DP), 0, 0, Ui.dp(this, BAR_BOTTOM_DP));
        View bar = new View(this);
        bar.setBackgroundColor(red ? Palette.ALERTE : Palette.CRAIE);
        track.addView(bar, new LinearLayout.LayoutParams(0, Ui.dp(this, BAR_DP), ms));
        track.addView(new View(this), new LinearLayout.LayoutParams(0, 0, Math.max(0, slowest - ms)));
        content.addView(track, content.getChildCount() - 1, Ui.fill());
    }

    private static boolean answered(JSONObject hop) {
        return !hop.isNull("address") && !hop.optString("address", "").isEmpty();
    }
}
