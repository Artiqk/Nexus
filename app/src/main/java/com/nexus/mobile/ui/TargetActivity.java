package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexLoader;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.SegmentBar;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * L'écran cible, entre la carte et les commandes : le chargeur pendant que le profil du PC
 * arrive, puis sa fiche, et le bouton HACK à maintenir un instant. Relâcher trop tôt
 * annule. Puis « ACCESS GRANTED » et la page des commandes, simple ou avancée.
 */
public class TargetActivity extends NexusActivity {

    public static final String EXTRA_ID = "agent_id";
    /** Durée d'appui du HACK. */
    static final long HOLD_MS = 500;
    private static final long GRANTED_MS = 900;
    private static final long REFRESH = 4000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refreshAgent;
    private Agent agent;
    private TextView subtitle;
    private HexLoader loader;
    private TextView loading;
    private FrameLayout stage;
    private View profile;
    private ImageView computer;
    private HexBackdrop backdrop;
    private SegmentBar bar;
    private TextView breach;
    private TextView hack;
    private TextView hint;
    private long holdStart = -1;
    private boolean granted;
    private boolean resumed;
    private String ip;

    private final Runnable holding = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = (SystemClock.uptimeMillis() - holdStart) / (float) HOLD_MS;
            setBreach(p);
            if (p >= 1) {
                holdStart = -1;
                grant();
            } else {
                hack.postDelayed(this, 16);
            }
        }
    };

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
        LinearLayout top = HudActivity.header(this, agent.name, "");
        subtitle = (TextView) ((LinearLayout) top.getChildAt(1)).getChildAt(1);
        page.addView(top, Ui.fill());

        stage = new FrameLayout(this);
        // Chargeur, centré dans le haut de la page
        LinearLayout wait = Ui.column(this);
        wait.setGravity(Gravity.CENTER_HORIZONTAL);
        loader = new HexLoader(this);
        LinearLayout.LayoutParams loaderParams = Ui.wrap();
        loaderParams.gravity = Gravity.CENTER_HORIZONTAL;
        wait.addView(loader, loaderParams);
        loading = Ui.mono(this, "> profiling " + agent.name, 12, Ui.BRUME);
        wait.addView(loading, Ui.margins(Ui.wrap(), this, 18, 0));
        FrameLayout.LayoutParams waitParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        stage.addView(wait, waitParams);
        page.addView(stage, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // Bas : barre de progression et bouton HACK
        LinearLayout bottom = Ui.column(this);
        int pad = Ui.dp(this, 20);
        bottom.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 14));
        breach = Ui.mono(this, "", 12, Ui.CRAIE);
        bottom.addView(breach, Ui.fill());
        bar = new SegmentBar(this);
        bottom.addView(bar, Ui.margins(Ui.fill(), this, 6, 14));
        hack = Ui.title(this, "HACK", 44, Ui.CRAIE);
        hack.setGravity(Gravity.CENTER);
        hack.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        hack.setContentDescription("Hold to hack");
        hack.setOnTouchListener(this::touchHack);
        bottom.addView(hack, Ui.fill());
        hint = Ui.mono(this, "", 11, Ui.BRUME);
        hint.setGravity(Gravity.CENTER);
        bottom.addView(hint, Ui.margins(Ui.fill(), this, 8, 0));
        page.addView(bottom, Ui.fill());

        backdrop = new HexBackdrop(this);
        backdrop.follow(page, loader);
        setPage(page);
        paintAgent();
        setBreach(0);
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        resumed = true;
        handler.postDelayed(refresh, REFRESH);
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacks(refresh);
        cancelHold();
        super.onPause();
    }

    /** Statut, latence, et l'état du bouton selon que le PC est en ligne. */
    private void paintAgent() {
        String status = agent.isOnline() ? "ONLINE" : "OFFLINE";
        String latency = agent.isOnline() && agent.latencyMs >= 0 ? " · " + agent.latencyMs + " ms" : "";
        subtitle.setText("TARGET · " + status + latency);
        boolean ready = agent.isOnline() && profile != null;
        hack.setEnabled(ready);
        hack.setBackground(new CoinDrawable(agent.isOnline() ? Ui.ALERTE : Ui.ACIER, Ui.dp(this, 4)));
        hack.setTextColor(agent.isOnline() ? Ui.CRAIE : Ui.BRUME);
        hack.setText(agent.isOnline() ? "HACK" : "OFFLINE");
        hack.setAlpha(ready || !agent.isOnline() ? 1f : 0.5f);
        hint.setText(agent.isOnline() ? "hold " + String.format(Locale.ROOT, "%.1f", HOLD_MS / 1000f) + " s" : "the target is offline · last seen " + Format.ago(agent.lastSeen));
    }

    private void refreshAgent() {
        handler.removeCallbacks(refresh);
        Session.api().get(this, "/api/v1/agents", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                List<Agent> list = Agent.list(body);
                Session.setAgents(list);
                for (Agent a : list) if (a.id.equals(agent.id)) agent = a;
                if (holdStart < 0 && !granted) paintAgent();
                if (resumed) handler.postDelayed(refresh, REFRESH);
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
                if (resumed) handler.postDelayed(refresh, REFRESH);
            }
        });
    }

    /** Lance les trois commandes du profil ensemble ; hors ligne, la fiche se contente de ce qu'on sait. */
    private void load() {
        final JSONObject[] results = new JSONObject[Profiler.COMMANDS.length];
        final int[] pending = {0};
        if (agent.isOnline()) for (String cmd : Profiler.COMMANDS) if (agent.commands.contains(cmd)) pending[0]++;
        if (pending[0] == 0) {
            // Laisse voir le chargeur un instant, sinon l'écran saute
            handler.postDelayed(() -> showProfile(results, agent.isOnline() ? "this PC shares nothing about itself" : null), 600);
            return;
        }
        Sfx.send(this);
        for (int i = 0; i < Profiler.COMMANDS.length; i++) {
            if (!agent.commands.contains(Profiler.COMMANDS[i])) continue;
            final int slot = i;
            Runner.run(this, agent.id, Profiler.COMMANDS[i], null, (Command command, ApiException error) -> {
                if (error != null && handleRevoked(error)) return;
                if (command != null && !command.isFailed() && command.result instanceof JSONObject) results[slot] = (JSONObject) command.result;
                if (--pending[0] == 0 && !isFinishing()) {
                    boolean partial = false;
                    for (int j = 0; j < Profiler.COMMANDS.length; j++) if (agent.commands.contains(Profiler.COMMANDS[j]) && results[j] == null) partial = true;
                    showProfile(results, partial ? "profile incomplete" : null);
                }
            });
        }
    }

    private void showProfile(JSONObject[] results, String note) {
        ip = results[2] == null ? null : results[2].optString("ipv4", null);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout box = Ui.column(this);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 12));
        FrameLayout iconBox = new FrameLayout(this);
        computer = Pixels.icon(this, agent.isOnline() ? "computer" : "computer_off_red", 96);
        iconBox.addView(computer, new FrameLayout.LayoutParams(computer.getLayoutParams().width, computer.getLayoutParams().height, Gravity.CENTER));
        box.addView(iconBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 150)));
        GlitchTextView name = new GlitchTextView(this);
        name.setText(agent.name);
        name.setTypeface(Ui.pixel(this));
        name.setTextSize(40);
        name.setTextColor(Ui.CRAIE);
        name.setIncludeFontPadding(false);
        box.addView(name, Ui.margins(Ui.fill(), this, 10, 8));
        View rule = new View(this);
        rule.setBackgroundColor(Ui.ACIER);
        box.addView(rule, Ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)), this, 0, 10));
        TableLayout table = new TableLayout(this);
        table.setColumnShrinkable(1, true);
        for (Profiler.Fact fact : Profiler.facts(agent, results)) {
            TableRow row = new TableRow(this);
            TextView key = Ui.mono(this, fact.key, 11, Ui.BRUME);
            key.setPadding(0, Ui.dp(this, 4), Ui.dp(this, 18), Ui.dp(this, 4));
            TextView value = Ui.mono(this, fact.value, 13, fact.alert ? Ui.ALERTE_TEXTE : Ui.CRAIE);
            value.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            row.addView(key);
            row.addView(value);
            table.addView(row);
        }
        box.addView(table, Ui.fill());
        if (note != null) box.addView(Ui.mono(this, "> " + note, 11, Ui.BRUME), Ui.margins(Ui.fill(), this, 8, 0));
        scroll.addView(box);
        stage.removeAllViews();
        stage.addView(scroll, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        profile = scroll;
        loader = null;
        backdrop.retarget(computer);
        name.glitch();
        paintAgent();
        setBreach(0);
    }

    // --- HACK ---------------------------------------------------------------------------

    private boolean touchHack(View v, MotionEvent event) {
        if (!hack.isEnabled() || granted) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                holdStart = SystemClock.uptimeMillis();
                hack.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                hack.setBackground(new CoinDrawable(0xFFC40000, Ui.dp(this, 4)));
                hack.post(holding);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (holdStart >= 0) cancelHold();
                return true;
            default:
                return true;
        }
    }

    private void cancelHold() {
        if (holdStart < 0 || granted) return;
        holdStart = -1;
        hack.removeCallbacks(holding);
        if (hack.isEnabled()) hack.setBackground(new CoinDrawable(Ui.ALERTE, Ui.dp(this, 4)));
        breach.setText("> breach aborted");
        breach.setTextColor(Ui.ALERTE_TEXTE);
        bar.setProgress(0);
    }

    private void setBreach(float p) {
        bar.setProgress(p);
        breach.setTextColor(Ui.CRAIE);
        if (p <= 0) breach.setText(profile == null ? "> profiling…" : agent.isOnline() ? "> target locked" : "> no route to target");
        else breach.setText(String.format(Locale.ROOT, "> BREACHING… %d%%", Math.min(100, Math.round(p * 100))));
    }

    /** Accès accordé : flash « ACCESS GRANTED » puis la page des commandes. */
    private void grant() {
        granted = true;
        hack.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        Sfx.success(this);
        FrameLayout flash = new FrameLayout(this);
        flash.setBackgroundColor(Ui.NOIR);
        flash.setClickable(true);
        LinearLayout column = Ui.column(this);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        final GlitchTextView text = new GlitchTextView(this);
        text.setText("ACCESS\nGRANTED");
        text.setTypeface(Ui.pixel(this));
        text.setTextSize(72);
        text.setLineSpacing(0, 0.85f);
        text.setGravity(Gravity.CENTER);
        text.setTextColor(Ui.CRAIE);
        text.setIncludeFontPadding(false);
        text.setIdle(false);
        column.addView(text, Ui.wrap());
        View rule = new View(this);
        rule.setBackgroundColor(Ui.ALERTE);
        column.addView(rule, Ui.margins(new LinearLayout.LayoutParams(Ui.dp(this, 240), Ui.dp(this, 3)), this, 10, 12));
        column.addView(Ui.mono(this, "> " + agent.name + (ip == null ? "" : " · " + ip), 13, Ui.BRUME), Ui.wrap());
        flash.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(flash, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        text.glitch();
        handler.postDelayed(text::glitch, 330);
        handler.postDelayed(this::enter, GRANTED_MS);
    }

    private void enter() {
        if (isFinishing()) return;
        Intent intent = new Intent(this, Session.simpleDisplay(this) ? SimpleActivity.class : AgentActivity.class);
        intent.putExtra(EXTRA_ID, agent.id);
        startActivity(intent);
        overridePendingTransition(0, 0);
        finish();
    }

    /** Pour les tests : fait comme si le bouton avait été maintenu jusqu'au bout. */
    boolean ready() {
        return profile != null && hack.isEnabled();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
