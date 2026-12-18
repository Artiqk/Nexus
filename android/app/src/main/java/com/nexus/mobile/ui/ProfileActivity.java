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
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexLoader;
import com.nexus.mobile.widget.LiveMeter;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Timing;

import org.json.JSONObject;

import java.util.Locale;

/**
 * PROFILER : en haut, les jauges en direct (processeur, mémoire, réseau, température) d'une
 * mesure live_stats par seconde, l'une après l'autre et seulement tant que l'écran est
 * visible ; dessous, tout le profil du PC en trois blocs (système, session, réseau), d'une
 * seule commande « profile », avec le chargeur pendant la lecture.
 */
public class ProfileActivity extends NexusActivity {

    // Tailles de l'écran, en dp
    private static final float SIDE_DP = 20;
    private static final float CONTENT_TOP_DP = 4;
    private static final float CONTENT_BOTTOM_DP = 32;
    private static final float DOT_DP = 8;
    private static final float DOT_LEFT_DP = 14;
    private static final float DOT_RIGHT_DP = 8;
    private static final float METER_TOP_DP = 8;
    private static final float METER_BOTTOM_DP = 6;
    private static final float NOTE_TOP_DP = 4;
    private static final float WAIT_TEXT_TOP_DP = 18;
    private static final float WAIT_TOP_DP = 30;
    private static final float WAIT_BOTTOM_DP = 10;
    private static final float STATUS_TOP_DP = 10;
    private static final float STATUS_BOTTOM_DP = 14;
    /** Le point rouge s'éteint jusque-là entre deux mesures. */
    private static final float DOT_DIM = 0.2f;
    private static final int PERCENT = 100;
    private static final float MB_PER_GB = 1024f;
    private static final double KBPS_PER_MBPS = 1000;
    /** La jauge de température va de 20 °C (vide) à 100 °C (pleine). */
    private static final double TEMP_EMPTY_C = 20;
    private static final double TEMP_SPAN_C = 80;

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;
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
    /** \\LOGS, la 2e page : la chronologie des 7 derniers jours. */
    private ProfilerLogs logs;
    private LinearLayout live;
    private boolean logsLoaded;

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
        // \\LIVE | \\LOGS : la page du direct et du profil, ou la chronologie
        int side = Ui.dp(this, SIDE_DP);
        com.nexus.mobile.widget.DirectionToggle pages = com.nexus.mobile.widget.DirectionToggle.wide(this, Ui.pixel(this), "Page", "\\\\LIVE", "\\\\LOGS");
        LinearLayout.LayoutParams pagesParams = Ui.fill();
        pagesParams.leftMargin = side;
        pagesParams.rightMargin = side;
        page.addView(pages, pagesParams);
        pages.setListener(this::showLogs);

        results = new ScrollView(this);
        LinearLayout content = Ui.column(this);
        int pad = Ui.dp(this, SIDE_DP);
        content.setPadding(pad, Ui.dp(this, CONTENT_TOP_DP), pad, Ui.dp(this, CONTENT_BOTTOM_DP));

        // LIVE : un point rouge qui bat à chaque mesure, et la période
        LinearLayout liveTitle = Ui.row(this);
        liveTitle.setGravity(Gravity.CENTER_VERTICAL);
        liveTitle.addView(Ui.title(this, "LIVE", Blocks.TITLE_SP, Palette.CRAIE), Ui.wrap());
        dot = new View(this);
        dot.setBackgroundColor(Palette.ALERTE);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(Ui.dp(this, DOT_DP), Ui.dp(this, DOT_DP));
        dotParams.leftMargin = Ui.dp(this, DOT_LEFT_DP);
        dotParams.rightMargin = Ui.dp(this, DOT_RIGHT_DP);
        liveTitle.addView(dot, dotParams);
        liveTitle.addView(Ui.mono(this, "1 s", TextSize.CAPTION, Palette.ALERTE_TEXTE), Ui.wrap());
        Blocks.section(content, liveTitle);
        cpu = new LiveMeter(this, "CPU", Ui.pixel(this), Ui.mono(this));
        ram = new LiveMeter(this, "RAM", Ui.pixel(this), Ui.mono(this));
        net = new LiveMeter(this, "NET", Ui.pixel(this), Ui.mono(this));
        temp = new LiveMeter(this, "TEMP", Ui.pixel(this), Ui.mono(this));
        for (LiveMeter meter : new LiveMeter[]{cpu, ram, net, temp}) content.addView(meter, Ui.margins(Ui.fill(), this, METER_TOP_DP, METER_BOTTOM_DP));
        liveNote = Ui.mono(this, "> connecting", TextSize.CAPTION, Palette.BRUME);
        content.addView(liveNote, Ui.margins(Ui.fill(), this, NOTE_TOP_DP, 0));

        // Le profil : le chargeur pendant la lecture, puis les trois blocs
        LinearLayout wait = Ui.column(this);
        wait.setGravity(Gravity.CENTER_HORIZONTAL);
        HexLoader loader = new HexLoader(this);
        LinearLayout.LayoutParams loaderParams = Ui.wrap();
        loaderParams.gravity = Gravity.CENTER_HORIZONTAL;
        wait.addView(loader, loaderParams);
        TextView waitText = Ui.mono(this, "> profiling " + agent.name, TextSize.CAPTION, Palette.BRUME);
        waitText.setGravity(Gravity.CENTER);
        wait.addView(waitText, Ui.margins(Ui.fill(), this, WAIT_TEXT_TOP_DP, 0));
        waiting = wait;
        content.addView(wait, Ui.margins(Ui.fill(), this, WAIT_TOP_DP, WAIT_BOTTOM_DP));
        blocks = Ui.column(this);
        content.addView(blocks, Ui.fill());
        status = Ui.mono(this, "", TextSize.CAPTION, Palette.BRUME);
        content.addView(status, Ui.margins(Ui.fill(), this, STATUS_TOP_DP, STATUS_BOTTOM_DP));
        live = content;
        logs = new ProfilerLogs(this, agent);
        logs.view().setPadding(pad, Ui.dp(this, CONTENT_TOP_DP), pad, Ui.dp(this, CONTENT_BOTTOM_DP));
        logs.view().setVisibility(View.GONE);
        LinearLayout both = Ui.column(this);
        both.addView(content, Ui.fill());
        both.addView(logs.view(), Ui.fill());
        results.addView(both);
        page.addView(results, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        new HexBackdrop(this).follow(page, loader);
        setPage(page);
        // Lancé depuis la page de la commande : le profil est déjà là, pas de chargeur
        Command ready = Screens.ready(CommandIds.PROFILE, agent.id);
        if (ready != null && !ready.isFailed() && ready.result instanceof JSONObject) {
            waiting.setVisibility(View.GONE);
            show((JSONObject) ready.result);
            Ui.gone(status, true);
        } else {
            load();
        }
    }

    /** Passe d'une page à l'autre ; \\LOGS se lit à sa première ouverture. */
    private void showLogs(boolean on) {
        Sfx.select(this);
        live.setVisibility(on ? View.GONE : View.VISIBLE);
        logs.view().setVisibility(on ? View.VISIBLE : View.GONE);
        subtitle.setText(agent.name.toUpperCase(Locale.ROOT) + (on ? " · LOGS · LAST 7 DAYS" : " · LIVE"));
        results.scrollTo(0, 0);
        if (on && !logsLoaded) {
            logsLoaded = true;
            logs.load();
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
        Runner.run(this, agent.id, CommandIds.PROFILE, null, (Command command, ApiException error) -> {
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
                String why = Runner.why(command, error);
                status.setTextColor(Palette.ALERTE_TEXTE);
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
            Blocks.section(blocks, Ui.title(this, section.title, Blocks.TITLE_SP, Palette.CRAIE));
            TableLayout table = Blocks.facts(this);
            for (Profiler.Fact fact : section.facts) Blocks.fact(table, fact.key, fact.value, fact.alert);
            blocks.addView(table, Ui.fill());
        }
    }

    // --- En direct ------------------------------------------------------------------------

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        visible = true;
        if (!agent.commands.contains(CommandIds.LIVE_STATS)) {
            // Agent trop ancien : pas de mesures en direct, le profil reste
            liveNote.setText("> live stats are not shared by this PC (update its agent)");
            liveNote.setTextColor(Palette.ALERTE_TEXTE);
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
        Runner.run(this, agent.id, CommandIds.LIVE_STATS, null, (Command command, ApiException error) -> {
            measuring = false;
            if (error != null && handleRevoked(error)) return;
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                showLive((JSONObject) command.result);
                liveNote.setTextColor(Palette.BRUME);
                liveNote.setText(String.format(Locale.ROOT, "> sampled in %d ms", System.currentTimeMillis() - at));
                // Le point rouge bat à chaque mesure
                dot.setAlpha(1f);
                if (!Pixels.calm(this)) dot.animate().alpha(DOT_DIM).setDuration(Timing.CURSOR_BLINK_MS).start();
            } else {
                liveNote.setTextColor(Palette.ALERTE_TEXTE);
                liveNote.setText("> " + (command != null ? command.errorMessage : error != null ? error.getMessage() : "no data"));
            }
            if (visible) handler.postDelayed(tick, Math.max(Timing.LIVE_STATS_MIN_MS, Timing.LIVE_STATS_MS - (System.currentTimeMillis() - at)));
        });
    }

    private void showLive(JSONObject r) {
        double cpuPercent = r.optDouble("cpu_percent", Double.NaN);
        int cores = r.optInt("cores", this.cores);
        cpu.set(Double.isNaN(cpuPercent) ? -1 : (float) (cpuPercent / PERCENT), Double.isNaN(cpuPercent) ? "--" : Math.round(cpuPercent) + "%", cores > 0 ? cores + " cores" : "load");

        long used = r.optLong("ram_used_mb", -1);
        long total = r.optLong("ram_total_mb", -1);
        if (used >= 0 && total > 0) {
            ram.set(used / (float) total, Math.round(used * (float) PERCENT / total) + "%", String.format(Locale.ROOT, "%.1f / %.0f GB", used / MB_PER_GB, total / MB_PER_GB));
        } else {
            ram.set(-1, "--", "memory");
        }

        double rx = r.optDouble("net_rx_kbps", 0);
        double tx = r.optDouble("net_tx_kbps", 0);
        // Échelle logarithmique : quelques ko/s restent visibles à côté de 100 Mbit/s
        float level = (float) (Math.log10(1 + rx + tx) / Math.log10(1 + NET_FULL_KBPS));
        net.set(Math.min(1, level), rate(rx + tx), String.format(Locale.ROOT, "↓%.1f ↑%.1f", rx / KBPS_PER_MBPS, tx / KBPS_PER_MBPS));

        if (r.isNull("cpu_temp_c") || !r.has("cpu_temp_c")) {
            temp.set(-1, "N/A", "not reported");
        } else {
            double c = r.optDouble("cpu_temp_c");
            temp.set((float) Math.max(0, Math.min(1, (c - TEMP_EMPTY_C) / TEMP_SPAN_C)), Math.round(c) + "°C", "hottest zone");
        }
    }

    private static String rate(double kbps) {
        if (kbps >= KBPS_PER_MBPS) return String.format(Locale.ROOT, "%.1f Mb/s", kbps / KBPS_PER_MBPS);
        return String.format(Locale.ROOT, "%.0f kb/s", kbps);
    }
}
