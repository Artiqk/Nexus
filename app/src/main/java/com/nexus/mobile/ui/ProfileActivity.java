package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexLoader;
import com.nexus.mobile.widget.LiveMeter;
import com.nexus.mobile.widget.Pixels;

import org.json.JSONObject;

import java.util.Locale;

/**
 * PROFILER : en haut, les jauges en direct (processeur, mémoire, réseau, température) d'une
 * mesure live_stats par seconde, l'une après l'autre et seulement tant que l'écran est
 * visible ; dessous, tout le profil du PC en trois blocs (système, session, réseau), d'une
 * seule commande « profile », avec le chargeur pendant la lecture.
 */
public class ProfileActivity extends NexusActivity {

    public static final String EXTRA_ID = "agent_id";
    private static final int SLASHES = 0xFF3A4046;
    private static final String LIVE = "live_stats";
    private static final long PERIOD = 1000;
    /** Débit plein échelle de la jauge réseau : 100 Mbit/s. */
    private static final float NET_FULL_KBPS = 100_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::measure;
    private LiveMeter cpu;
    private LiveMeter ram;
    private LiveMeter net;
    private LiveMeter temp;
    private View dot;
    private TextView liveNote;
    private boolean visible;
    private boolean measuring;
    /** Le nombre de cœurs, lu dans le profil, pour le détail de la jauge CPU. */
    private int cores;

    private Agent agent;
    private TextView subtitle;
    private View waiting;
    private ScrollView results;
    private LinearLayout blocks;
    private TextView status;
    private boolean busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String id = getIntent().getStringExtra(EXTRA_ID);
        agent = id == null || !Session.open(this) ? null : Session.agent(id);
        if (agent == null) {
            startActivity(new Intent(this, BootActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        LinearLayout page = Ui.column(this);
        LinearLayout top = Chrome.header(this, "Profiler", agent.name.toUpperCase(Locale.ROOT) + " · LIVE");
        subtitle = Chrome.subtitle(top);
        page.addView(top, Ui.fill());

        results = new ScrollView(this);
        LinearLayout content = Ui.column(this);
        int pad = Ui.dp(this, 20);
        content.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 32));

        // LIVE : un point rouge qui bat à chaque mesure, et la période
        LinearLayout liveTitle = Ui.row(this);
        liveTitle.setGravity(Gravity.CENTER_VERTICAL);
        liveTitle.addView(Ui.title(this, "LIVE", 30, Ui.CRAIE), Ui.wrap());
        dot = new View(this);
        dot.setBackgroundColor(Ui.ALERTE);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8));
        dotParams.leftMargin = Ui.dp(this, 14);
        dotParams.rightMargin = Ui.dp(this, 8);
        liveTitle.addView(dot, dotParams);
        liveTitle.addView(Ui.mono(this, "1 s", 12, Ui.ALERTE_TEXTE), Ui.wrap());
        section(content, liveTitle);
        cpu = new LiveMeter(this, "CPU", Ui.pixel(this), Ui.mono(this));
        ram = new LiveMeter(this, "RAM", Ui.pixel(this), Ui.mono(this));
        net = new LiveMeter(this, "NET", Ui.pixel(this), Ui.mono(this));
        temp = new LiveMeter(this, "TEMP", Ui.pixel(this), Ui.mono(this));
        for (LiveMeter meter : new LiveMeter[]{cpu, ram, net, temp}) content.addView(meter, Ui.margins(Ui.fill(), this, 8, 6));
        liveNote = Ui.mono(this, "> connecting", 12, Ui.BRUME);
        content.addView(liveNote, Ui.margins(Ui.fill(), this, 4, 0));

        // Le profil : le chargeur pendant la lecture, puis les trois blocs
        LinearLayout wait = Ui.column(this);
        wait.setGravity(Gravity.CENTER_HORIZONTAL);
        HexLoader loader = new HexLoader(this);
        LinearLayout.LayoutParams loaderParams = Ui.wrap();
        loaderParams.gravity = Gravity.CENTER_HORIZONTAL;
        wait.addView(loader, loaderParams);
        TextView waitText = Ui.mono(this, "> profiling " + agent.name, 12, Ui.BRUME);
        waitText.setGravity(Gravity.CENTER);
        wait.addView(waitText, Ui.margins(Ui.fill(), this, 18, 0));
        waiting = wait;
        content.addView(wait, Ui.margins(Ui.fill(), this, 30, 10));
        blocks = Ui.column(this);
        content.addView(blocks, Ui.fill());
        status = Ui.mono(this, "", 12, Ui.BRUME);
        content.addView(status, Ui.margins(Ui.fill(), this, 10, 14));
        results.addView(content);
        page.addView(results, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        new HexBackdrop(this).follow(page, loader);
        setPage(page);
        // Lancé depuis la page de la commande : le profil est déjà là, pas de chargeur
        Command ready = Screens.ready(Profiler.COMMAND, agent.id);
        if (ready != null && !ready.isFailed() && ready.result instanceof JSONObject) {
            waiting.setVisibility(View.GONE);
            show((JSONObject) ready.result);
            Ui.gone(status, true);
        } else {
            load();
        }
    }

    private void load() {
        if (busy) return;
        busy = true;
        blocks.removeAllViews();
        Ui.gone(status, true);
        waiting.setVisibility(View.VISIBLE);
        Sfx.send(this);
        final long at = System.currentTimeMillis();
        Runner.run(this, agent.id, Profiler.COMMAND, null, (Command command, ApiException error) -> {
            busy = false;
            if (error != null && handleRevoked(error)) return;
            waiting.setVisibility(View.GONE);
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                Sfx.success(this);
                show((JSONObject) command.result);
                Ui.gone(status, true);
            } else {
                Sfx.failure(this);
                blocks.removeAllViews();
                String why = command != null ? command.errorCode + " · " + command.errorMessage : error != null ? error.getMessage() : "no answer";
                status.setTextColor(Ui.ALERTE_TEXTE);
                status.setText("> profile failed\n> " + why);
                Ui.gone(status, false);
            }
        });
    }

    private void show(JSONObject profile) {
        blocks.removeAllViews();
        JSONObject system = profile.optJSONObject("system");
        if (system != null) cores = system.optInt("cores", cores);
        for (Profiler.Section section : Profiler.sections(agent, profile)) {
            section(blocks, Ui.title(this, section.title, 30, Ui.CRAIE));
            TableLayout table = new TableLayout(this);
            table.setColumnShrinkable(1, true);
            for (Profiler.Fact fact : section.facts) {
                TableRow row = new TableRow(this);
                TextView key = Ui.mono(this, fact.key, 11, Ui.BRUME);
                key.setPadding(0, Ui.dp(this, 4), Ui.dp(this, 18), Ui.dp(this, 4));
                TextView value = Ui.mono(this, fact.value, 13, fact.alert ? Ui.ALERTE_TEXTE : Ui.CRAIE);
                value.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
                row.addView(key);
                row.addView(value);
                table.addView(row);
            }
            blocks.addView(table, Ui.fill());
        }
    }

    /** Le haut d'un bloc : la ligne de « //// », le titre, puis un trait. */
    private void section(LinearLayout parent, View title) {
        TextView slashes = Ui.mono(this, "////////////////////", 11, SLASHES);
        slashes.setSingleLine(true);
        parent.addView(slashes, Ui.margins(Ui.fill(), this, 18, 0));
        parent.addView(title, Ui.fill());
        View rule = new View(this);
        rule.setBackgroundColor(Ui.ACIER);
        parent.addView(rule, Ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)), this, 2, 6));
    }

    // --- En direct ------------------------------------------------------------------------

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        visible = true;
        if (!agent.commands.contains(LIVE)) {
            // Agent trop ancien : pas de mesures en direct, le profil reste
            liveNote.setText("> live stats are not shared by this PC (update its agent)");
            liveNote.setTextColor(Ui.ALERTE_TEXTE);
            return;
        }
        if (!measuring) measure();
    }

    @Override
    protected void onPause() {
        visible = false;
        handler.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** Une mesure, puis la suivante une seconde après le début de celle-ci. */
    private void measure() {
        if (!visible || measuring) return;
        measuring = true;
        final long at = System.currentTimeMillis();
        Runner.run(this, agent.id, LIVE, null, (Command command, ApiException error) -> {
            measuring = false;
            if (error != null && handleRevoked(error)) return;
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                showLive((JSONObject) command.result);
                liveNote.setTextColor(Ui.BRUME);
                liveNote.setText(String.format(Locale.ROOT, "> sampled in %d ms", System.currentTimeMillis() - at));
                // Le point rouge bat à chaque mesure
                dot.setAlpha(1f);
                if (!Pixels.calm(this)) dot.animate().alpha(0.2f).setDuration(600).start();
            } else {
                liveNote.setTextColor(Ui.ALERTE_TEXTE);
                liveNote.setText("> " + (command != null ? command.errorMessage : error != null ? error.getMessage() : "no data"));
            }
            if (visible) handler.postDelayed(tick, Math.max(200, PERIOD - (System.currentTimeMillis() - at)));
        });
    }

    private void showLive(JSONObject r) {
        double cpuPercent = r.optDouble("cpu_percent", Double.NaN);
        int cores = r.optInt("cores", this.cores);
        cpu.set(Double.isNaN(cpuPercent) ? -1 : (float) (cpuPercent / 100), Double.isNaN(cpuPercent) ? "--" : Math.round(cpuPercent) + "%", cores > 0 ? cores + " cores" : "load");

        long used = r.optLong("ram_used_mb", -1);
        long total = r.optLong("ram_total_mb", -1);
        if (used >= 0 && total > 0) {
            ram.set(used / (float) total, Math.round(used * 100f / total) + "%", String.format(Locale.ROOT, "%.1f / %.0f GB", used / 1024f, total / 1024f));
        } else {
            ram.set(-1, "--", "memory");
        }

        double rx = r.optDouble("net_rx_kbps", 0);
        double tx = r.optDouble("net_tx_kbps", 0);
        // Échelle logarithmique : quelques ko/s restent visibles à côté de 100 Mbit/s
        float level = (float) (Math.log10(1 + rx + tx) / Math.log10(1 + NET_FULL_KBPS));
        net.set(Math.min(1, level), rate(rx + tx), String.format(Locale.ROOT, "↓%.1f ↑%.1f", rx / 1000, tx / 1000));

        if (r.isNull("cpu_temp_c") || !r.has("cpu_temp_c")) {
            temp.set(-1, "N/A", "not reported");
        } else {
            double c = r.optDouble("cpu_temp_c");
            temp.set((float) Math.max(0, Math.min(1, (c - 20) / 80)), Math.round(c) + "°C", "hottest zone");
        }
    }

    private static String rate(double kbps) {
        if (kbps >= 1000) return String.format(Locale.ROOT, "%.1f Mb/s", kbps / 1000);
        return String.format(Locale.ROOT, "%.0f kb/s", kbps);
    }
}
