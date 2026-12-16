package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.GaugeView;
import com.nexus.mobile.widget.Pixels;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Live HUD : processeur, mémoire, réseau et température d'un PC en temps réel. Une mesure
 * live_stats par seconde environ, l'une après l'autre (jamais deux en même temps), et
 * seulement tant que l'écran est visible.
 */
public class HudActivity extends NexusActivity {

    public static final String EXTRA_ID = "agent_id";
    private static final long PERIOD = 1000;
    /** Débit plein échelle de la jauge réseau : 100 Mbit/s. */
    private static final float NET_FULL_KBPS = 100_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::measure;
    private Agent agent;
    private GaugeView cpu;
    private GaugeView ram;
    private GaugeView net;
    private GaugeView temp;
    private TextView status;
    private boolean visible;
    private boolean busy;
    private long started;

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
        page.addView(header(this, agent.name, "LIVE HUD"), Ui.fill());
        LinearLayout body = Ui.column(this);
        int pad = Ui.dp(this, 20);
        body.setPadding(pad, Ui.dp(this, 8), pad, pad);
        cpu = new GaugeView(this, "CPU", 0.9f, Ui.pixel(this), Ui.mono(this));
        ram = new GaugeView(this, "RAM", 0.9f, Ui.pixel(this), Ui.mono(this));
        net = new GaugeView(this, "NETWORK", 0.8f, Ui.pixel(this), Ui.mono(this));
        temp = new GaugeView(this, "TEMP", 0.85f, Ui.pixel(this), Ui.mono(this));
        for (GaugeView gauge : new GaugeView[]{cpu, ram, net, temp}) body.addView(gauge, Ui.margins(Ui.fill(), this, 10, 10));
        status = Ui.mono(this, "> connecting", 12, Ui.BRUME);
        body.addView(status, Ui.margins(Ui.fill(), this, 8, 0));
        page.addView(body, Ui.fill());
        setPage(page);
    }

    /** En-tête commun aux écrans secondaires : retour, nom du PC, sous-titre. */
    static LinearLayout header(final NexusActivity activity, String title, String subtitle) {
        LinearLayout top = Ui.row(activity);
        top.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 8), Ui.dp(activity, 20), Ui.dp(activity, 8));
        FrameLayout back = new FrameLayout(activity);
        ImageView arrow = Pixels.icon(activity, "arrow", 24);
        arrow.setRotation(90);
        back.addView(arrow, new FrameLayout.LayoutParams(arrow.getLayoutParams().width, arrow.getLayoutParams().height, Gravity.CENTER));
        back.setBackground(CoinDrawable.pressable(0, Ui.ACIER, Ui.dp(activity, 3)));
        back.setContentDescription("Back");
        back.setOnClickListener(v -> activity.finish());
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(activity, 48), Ui.dp(activity, 48)));
        LinearLayout names = Ui.column(activity);
        names.addView(Ui.title(activity, title, 34, Ui.CRAIE), Ui.fill());
        names.addView(Ui.mono(activity, subtitle, 12, Ui.ALERTE_TEXTE), Ui.fill());
        LinearLayout.LayoutParams params = Ui.weight(1);
        params.leftMargin = Ui.dp(activity, 8);
        top.addView(names, params);
        return top;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        visible = true;
        started = System.currentTimeMillis();
        if (!busy) measure();
    }

    @Override
    protected void onPause() {
        visible = false;
        handler.removeCallbacks(tick);
        super.onPause();
    }

    private void measure() {
        if (!visible || busy) return;
        busy = true;
        final long at = System.currentTimeMillis();
        Runner.run(this, agent.id, "live_stats", null, (Command command, ApiException error) -> {
            busy = false;
            if (error != null && handleRevoked(error)) return;
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                show((JSONObject) command.result);
                status.setTextColor(Ui.BRUME);
                status.setText(String.format(Locale.ROOT, "> live · %d ms · %s", System.currentTimeMillis() - at, Format.span(System.currentTimeMillis() - started)));
            } else {
                status.setTextColor(Ui.ALERTE_TEXTE);
                status.setText("> " + (command != null ? command.errorMessage : error != null ? error.getMessage() : "no data"));
            }
            if (visible) handler.postDelayed(tick, Math.max(200, PERIOD - (System.currentTimeMillis() - at)));
        });
    }

    private void show(JSONObject r) {
        double cpuPercent = r.optDouble("cpu_percent", Double.NaN);
        cpu.set(Double.isNaN(cpuPercent) ? -1 : (float) (cpuPercent / 100), Double.isNaN(cpuPercent) ? "--" : Math.round(cpuPercent) + "%", "processor load");

        long used = r.optLong("ram_used_mb", -1);
        long total = r.optLong("ram_total_mb", -1);
        if (used >= 0 && total > 0) {
            ram.set(used / (float) total, Math.round(used * 100f / total) + "%", String.format(Locale.ROOT, "%.1f / %.1f GB", used / 1024f, total / 1024f));
        } else {
            ram.set(-1, "--", "memory");
        }

        double rx = r.optDouble("net_rx_kbps", 0);
        double tx = r.optDouble("net_tx_kbps", 0);
        // Échelle logarithmique : quelques ko/s restent visibles à côté de 100 Mbit/s
        float level = (float) (Math.log10(1 + rx + tx) / Math.log10(1 + NET_FULL_KBPS));
        net.set(Math.min(1, level), rate(rx + tx), "down " + rate(rx) + " · up " + rate(tx));

        if (r.isNull("cpu_temp_c") || !r.has("cpu_temp_c")) {
            temp.set(-1, "N/A", "Windows does not report it on this PC");
        } else {
            double c = r.optDouble("cpu_temp_c");
            temp.set((float) Math.max(0, Math.min(1, (c - 20) / 80)), Math.round(c) + "°C", "hottest thermal zone");
        }
    }

    private static String rate(double kbps) {
        if (kbps >= 1000) return String.format(Locale.ROOT, "%.1f Mb/s", kbps / 1000);
        return String.format(Locale.ROOT, "%.0f kb/s", kbps);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
