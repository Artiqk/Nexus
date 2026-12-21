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
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.BreachView;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexLoader;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.SegmentBar;
import com.nexus.mobile.widget.Timing;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * L'écran cible, entre la carte et les commandes : le chargeur pendant que le profil du PC
 * arrive, puis sa fiche, et le bouton HACK à maintenir un instant. Relâcher trop tôt
 * annule. Puis « ACCESS GRANTED » (en simple : l'hexagone cyan coché) et la page des
 * commandes, simple ou avancée.
 *
 * En affichage simple, tout tient dans la case principale du fond (BreachView) : trois
 * lignes discrètes, l'hexagone qui se remplit pendant l'appui, et le bouton HACK fait des
 * deux triangles collés sous lui. En affichage avancé : la fiche et le bouton rouge.
 */
public class TargetActivity extends NexusActivity {

    // Tailles de l'écran, en dp (et sp pour ses grands titres)
    private static final float SIDE_DP = 20;
    private static final float LOADING_TOP_DP = 18;
    private static final float BOTTOM_TOP_DP = 8;
    private static final float BOTTOM_PAD_DP = 14;
    private static final float BAR_TOP_DP = 6;
    private static final float BAR_BOTTOM_DP = 14;
    private static final float HACK_SP = 44;
    private static final float HACK_PAD_DP = 6;
    private static final float HINT_TOP_DP = 8;
    private static final float CORNER_DP = 4;
    /** Le bouton HACK, tant que le profil n'est pas arrivé. */
    private static final float NOT_READY_ALPHA = 0.5f;
    private static final float CARD_PAD_DP = 12;
    private static final float COMPUTER_DP = 96;
    private static final float COMPUTER_BOX_DP = 150;
    private static final float NAME_SP = 40;
    private static final float NAME_TOP_DP = 10;
    private static final float NAME_BOTTOM_DP = 8;
    private static final float RULE_DP = 1;
    private static final float RULE_BOTTOM_DP = 10;
    private static final float FACT_PAD_DP = 4;
    private static final float KEY_GAP_DP = 18;
    private static final float NOTE_TOP_DP = 8;
    private static final int PERCENT = 100;
    private static final float GRANTED_SP = 72;
    private static final float GRANTED_LINE_SPACING = 0.85f;
    private static final float GRANTED_RULE_WIDTH_DP = 240;
    private static final float GRANTED_RULE_DP = 3;
    private static final float GRANTED_RULE_TOP_DP = 10;
    private static final float GRANTED_RULE_BOTTOM_DP = 12;

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;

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
    private Sfx.Playing holdSound;
    private boolean granted;
    private boolean resumed;
    private String ip;
    /** Le serveur ne répond plus : on ne sait rien du PC, HACK reste verrouillé. */
    private boolean unreachable;
    /** La fiche n'a pas pu arriver faute de serveur : on la redemande au retour du serveur. */
    private boolean profileLost;
    /** L'écran HACK de l'affichage simple ; null en affichage avancé. */
    private BreachView breachView;

    private final Runnable holding = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS;
            setBreach(p);
            if (p >= 1) {
                holdStart = -1;
                grant();
            } else {
                handler.postDelayed(this, Timing.FRAME_MS);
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
        LinearLayout top = Chrome.header(this, agent.name, "");
        subtitle = Chrome.subtitle(top);
        page.addView(top, Ui.fill());

        stage = new FrameLayout(this);
        breachView = new BreachView(this, Ui.pixel(this), Ui.mono(this));
        breachView.setOnTouchListener((v, event) -> {
            // Seul le bouton (les deux triangles) se maintient
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !breachView.onButton(event.getX(), event.getY())) return false;
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE && !breachView.onButton(event.getX(), event.getY())) {
                // Sorti du bouton : annulé, comme un doigt levé
                cancelHold();
                return true;
            }
            return touchHack(v, event);
        });
        stage.addView(breachView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        // Chargeur et bas de page de l'ancien affichage : jamais montrés, mais ils gardent
        // l'état (texte de l'indice, bouton activé) que l'écran HACK relit
        // Chargeur, centré dans le haut de la page
        LinearLayout wait = Ui.column(this);
        wait.setGravity(Gravity.CENTER_HORIZONTAL);
        loader = new HexLoader(this);
        LinearLayout.LayoutParams loaderParams = Ui.wrap();
        loaderParams.gravity = Gravity.CENTER_HORIZONTAL;
        wait.addView(loader, loaderParams);
        loading = Ui.mono(this, "> profiling " + agent.name, TextSize.CAPTION, Palette.BRUME);
        wait.addView(loading, Ui.margins(Ui.wrap(), this, LOADING_TOP_DP, 0));
        page.addView(stage, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // Bas : barre de progression et bouton HACK
        LinearLayout bottom = Ui.column(this);
        int pad = Ui.dp(this, SIDE_DP);
        bottom.setPadding(pad, Ui.dp(this, BOTTOM_TOP_DP), pad, Ui.dp(this, BOTTOM_PAD_DP));
        breach = Ui.mono(this, "", TextSize.CAPTION, Palette.CRAIE);
        bottom.addView(breach, Ui.fill());
        bar = new SegmentBar(this);
        bottom.addView(bar, Ui.margins(Ui.fill(), this, BAR_TOP_DP, BAR_BOTTOM_DP));
        hack = Ui.title(this, "HACK", HACK_SP, Palette.CRAIE);
        hack.setGravity(Gravity.CENTER);
        hack.setPadding(0, Ui.dp(this, HACK_PAD_DP), 0, Ui.dp(this, HACK_PAD_DP));
        hack.setContentDescription("Hold to hack");
        hack.setOnTouchListener(this::touchHack);
        bottom.addView(hack, Ui.fill());
        hint = Ui.mono(this, "", TextSize.LEGEND, Palette.BRUME);
        hint.setGravity(Gravity.CENTER);
        bottom.addView(hint, Ui.margins(Ui.fill(), this, HINT_TOP_DP, 0));

        backdrop = new HexBackdrop(this);
        // Le pavage s'aligne sur l'hexagone de l'écran HACK
        page.setBackground(backdrop);
        final int[] a = new int[2];
        final int[] b = new int[2];
        page.getViewTreeObserver().addOnPreDrawListener(() -> {
            if (breachView.getWidth() > 0) {
                page.getLocationInWindow(a);
                breachView.getLocationInWindow(b);
                backdrop.setMain(b[0] - a[0] + breachView.hexX(), b[1] - a[1] + breachView.hexY());
            }
            return true;
        });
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
        handler.postDelayed(refresh, Timing.AGENT_REFRESH_MS);
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacks(refresh);
        cancelHold();
        super.onPause();
    }

    /** Statut, latence, et l'état du bouton selon que le PC est en ligne et le serveur joignable. */
    private void paintAgent() {
        boolean up = agent.isOnline() && !unreachable;
        String status = unreachable ? "UNREACHABLE" : agent.isOnline() ? "ONLINE" : "OFFLINE";
        String latency = up && agent.latencyMs >= 0 ? " · " + agent.latencyMs + " ms" : "";
        subtitle.setText("target · " + status.toLowerCase(Locale.ROOT) + latency);
        subtitle.setTextColor(up ? Palette.BRUME : Palette.ALERTE_TEXTE);
        boolean ready = up && profile != null;
        hack.setEnabled(ready);
        hack.setBackground(new CoinDrawable(up ? Palette.ALERTE : Palette.ACIER, Ui.dp(this, CORNER_DP)));
        hack.setTextColor(up ? Palette.CRAIE : Palette.BRUME);
        hack.setText(up ? "HACK" : status);
        hack.setAlpha(ready || !up ? 1f : NOT_READY_ALPHA);
        hint.setText(unreachable ? "server unreachable · retrying"
                : agent.isOnline() ? "hold " + Format.tenths(Timing.HOLD_MS) : "the target is offline · last seen " + Format.ago(agent.lastSeen));
        if (breachView != null) {
            breachView.setOnline(up, status);
            breachView.setContentDescription(up ? "Hold HACK to breach " + agent.name
                    : unreachable ? "Server unreachable" : agent.name + " is offline");
            if (holdStart < 0) breachView.setStatus(unreachable ? "server unreachable"
                    : !agent.isOnline() ? "seen " + Format.agoRounded(agent.lastSeen)
                    : profile == null ? "> profiling " + agent.name : hint.getText().toString(), !up);
        }
    }

    /** Pas de réponse du serveur (réseau, mauvaise adresse, serveur arrêté). */
    private static boolean isUnreachable(ApiException error) {
        return error != null && (ApiException.NETWORK.equals(error.code) || ApiException.BAD_RESPONSE.equals(error.code));
    }

    private void refreshAgent() {
        handler.removeCallbacks(refresh);
        Session.api().get(this, "/api/v1/agents", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                List<Agent> list = Agent.list(body);
                Session.setAgents(list);
                for (Agent a : list) if (a.id.equals(agent.id)) agent = a;
                boolean back = unreachable;
                unreachable = false;
                if (back && profileLost && agent.isOnline() && holdStart < 0 && !granted) {
                    // Le serveur est revenu : on redemande la fiche, HACK reste verrouillé d'ici là
                    profileLost = false;
                    profile = null;
                    if (breachView != null) breachView.setLoading(true);
                    paintAgent();
                    load();
                } else if (holdStart < 0 && !granted) paintAgent();
                if (resumed) handler.postDelayed(refresh, Timing.AGENT_REFRESH_MS);
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
                if (isUnreachable(error) && !unreachable) {
                    unreachable = true;
                    if (holdStart < 0 && !granted) paintAgent();
                }
                if (resumed) handler.postDelayed(refresh, Timing.AGENT_REFRESH_MS);
            }
        });
    }

    /** Lance « profile » ; hors ligne, la fiche se contente de ce qu'on sait. */
    private void load() {
        if (!agent.isOnline() || !agent.commands.contains(CommandIds.PROFILE)) {
            // Laisse voir le chargeur un instant, sinon l'écran saute
            String note = !agent.isOnline() ? null : "this PC does not share its profile (update its agent)";
            handler.postDelayed(() -> showProfile(null, note), Timing.PROFILE_NOTE_MS);
            return;
        }
        Sfx.send(this);
        Runner.run(this, agent.id, CommandIds.PROFILE, null, (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (isFinishing()) return;
            if (isUnreachable(error)) {
                // Sans serveur, la fiche vide ne doit pas déverrouiller HACK
                unreachable = true;
                profileLost = true;
                showProfile(null, "server unreachable");
                return;
            }
            boolean ok = command != null && !command.isFailed() && command.result instanceof JSONObject;
            showProfile(ok ? (JSONObject) command.result : null, ok ? null : "profile incomplete");
        });
    }

    /** Les morceaux non vides, séparés par « · ». */
    private static String join(String... parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isEmpty()) continue;
            if (out.length() > 0) out.append(" · ");
            out.append(part);
        }
        return out.toString();
    }

    /** « idle 2 min » à partir d'une minute, sinon rien. */
    private static String idle(long seconds) {
        return seconds < Format.MINUTE_S ? null : "idle " + Format.span(seconds * Format.SECOND_MS);
    }

    /** « up 1 d 4 h », « up 3 h 10 min », ou rien. */
    private static String uptime(long seconds) {
        return seconds < 0 ? null : "up " + Format.span(seconds * Format.SECOND_MS);
    }

    private void showProfile(JSONObject profile, String note) {
        JSONObject network = profile == null ? null : profile.optJSONObject("network");
        ip = network == null ? null : network.optString("ipv4", null);
        if (breachView != null) {
            JSONObject system = profile == null ? null : profile.optJSONObject("system");
            String host = system != null ? system.optString("hostname", agent.hostname) : agent.hostname;
            // Trois lignes à puces, en capitales espacées (comme « • 3 NEW MSGS ») : machine,
            // agent et utilisateur, état de la session
            JSONObject session = profile == null ? null : profile.optJSONObject("session");
            String first = join(host == null ? null : host.toUpperCase(Locale.ROOT), ip);
            String second = join(agent.version == null || agent.version.isEmpty() ? agent.name : "agent " + agent.version,
                    session == null || session.optString("user", "").isEmpty() ? null : "user " + session.optString("user"));
            String third = session == null ? null : join(session.has("locked") ? (session.optBoolean("locked") ? "locked" : "unlocked") : null,
                    idle(session.optLong("idle_seconds", -1)), uptime(session.optLong("uptime_seconds", -1)));
            breachView.setLines(first, second, third);
            breachView.setLoading(false);
            this.profile = breachView;
            paintAgent();
            setBreach(0);
            return;
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout box = Ui.column(this);
        int pad = Ui.dp(this, SIDE_DP);
        box.setPadding(pad, Ui.dp(this, CARD_PAD_DP), pad, Ui.dp(this, CARD_PAD_DP));
        FrameLayout iconBox = new FrameLayout(this);
        computer = Pixels.icon(this, agent.isOnline() ? "computer" : "computer_off_red", COMPUTER_DP);
        iconBox.addView(computer, new FrameLayout.LayoutParams(computer.getLayoutParams().width, computer.getLayoutParams().height, Gravity.CENTER));
        box.addView(iconBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, COMPUTER_BOX_DP)));
        GlitchTextView name = new GlitchTextView(this);
        name.setText(agent.name);
        name.setTypeface(Ui.pixel(this));
        name.setTextSize(NAME_SP);
        name.setTextColor(Palette.CRAIE);
        name.setIncludeFontPadding(false);
        box.addView(name, Ui.margins(Ui.fill(), this, NAME_TOP_DP, NAME_BOTTOM_DP));
        View rule = new View(this);
        rule.setBackgroundColor(Palette.ACIER);
        box.addView(rule, Ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, RULE_DP)), this, 0, RULE_BOTTOM_DP));
        TableLayout table = new TableLayout(this);
        table.setColumnShrinkable(1, true);
        for (Profiler.Fact fact : Profiler.facts(agent, profile)) {
            TableRow row = new TableRow(this);
            TextView key = Ui.mono(this, fact.key, TextSize.LEGEND, Palette.BRUME);
            key.setPadding(0, Ui.dp(this, FACT_PAD_DP), Ui.dp(this, KEY_GAP_DP), Ui.dp(this, FACT_PAD_DP));
            TextView value = Ui.mono(this, fact.value, TextSize.SMALL, fact.alert ? Palette.ALERTE_TEXTE : Palette.CRAIE);
            value.setPadding(0, Ui.dp(this, FACT_PAD_DP), 0, Ui.dp(this, FACT_PAD_DP));
            row.addView(key);
            row.addView(value);
            table.addView(row);
        }
        box.addView(table, Ui.fill());
        if (note != null) box.addView(Ui.mono(this, "> " + note, TextSize.LEGEND, Palette.BRUME), Ui.margins(Ui.fill(), this, NOTE_TOP_DP, 0));
        scroll.addView(box);
        stage.removeAllViews();
        stage.addView(scroll, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        this.profile = scroll;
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
                (breachView != null ? breachView : hack).performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                holdSound = Sfx.hold(this);
                hack.setBackground(new CoinDrawable(Palette.ALERTE_SUR_BLANC, Ui.dp(this, CORNER_DP)));
                if (breachView != null) breachView.setPressed2(true);
                handler.post(holding);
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
        handler.removeCallbacks(holding);
        if (holdSound != null) holdSound.stop();
        if (breachView != null) {
            breachView.setPressed2(false);
            breachView.setProgress(0);
            breachView.setStatus("> breach aborted", true);
        }
        if (hack.isEnabled()) hack.setBackground(new CoinDrawable(Palette.ALERTE, Ui.dp(this, CORNER_DP)));
        breach.setText("> breach aborted");
        breach.setTextColor(Palette.ALERTE_TEXTE);
        bar.setProgress(0);
    }

    private void setBreach(float p) {
        bar.setProgress(p);
        breach.setTextColor(Palette.CRAIE);
        if (p <= 0) breach.setText(profile == null ? "> profiling…" : agent.isOnline() ? "> target locked" : "> no route to target");
        else breach.setText(String.format(Locale.ROOT, "> BREACHING… %d%%", Math.min(PERCENT, Math.round(p * PERCENT))));
        if (breachView != null) {
            breachView.setProgress(p);
            if (p > 0) breachView.setStatus(String.format(Locale.ROOT, "> breaching %d %%", Math.min(PERCENT, Math.round(p * PERCENT))), false);
        }
    }

    /** Accès accordé : « ACCESS GRANTED » (ou, en simple, l'hexagone cyan) puis la page des commandes. */
    private void grant() {
        granted = true;
        (breachView != null ? breachView : hack).performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (breachView != null) {
            // Affichage simple : pas d'écran ACCESS GRANTED, l'hexagone plein passe au cyan
            handler.postDelayed(() -> {
                if (isFinishing()) return;
                Sfx.granted(this);
                breachView.setGranted(true);
                breachView.setStatus("> access granted", false);
                handler.postDelayed(this::enter, Timing.GRANTED_CHECK_MS);
            }, Timing.HOLD_FULL_MS);
            return;
        }
        Sfx.granted(this);
        FrameLayout flash = new FrameLayout(this);
        flash.setBackgroundColor(Palette.NOIR);
        flash.setClickable(true);
        LinearLayout column = Ui.column(this);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        final GlitchTextView text = new GlitchTextView(this);
        text.setText("ACCESS\nGRANTED");
        text.setTypeface(Ui.pixel(this));
        text.setTextSize(GRANTED_SP);
        text.setLineSpacing(0, GRANTED_LINE_SPACING);
        text.setGravity(Gravity.CENTER);
        text.setTextColor(Palette.CRAIE);
        text.setIncludeFontPadding(false);
        text.setIdle(false);
        column.addView(text, Ui.wrap());
        View rule = new View(this);
        rule.setBackgroundColor(Palette.ALERTE);
        column.addView(rule, Ui.margins(new LinearLayout.LayoutParams(Ui.dp(this, GRANTED_RULE_WIDTH_DP), Ui.dp(this, GRANTED_RULE_DP)), this, GRANTED_RULE_TOP_DP, GRANTED_RULE_BOTTOM_DP));
        column.addView(Ui.mono(this, "> " + agent.name + (ip == null ? "" : " · " + ip), TextSize.SMALL, Palette.BRUME), Ui.wrap());
        flash.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(flash, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        text.glitch();
        handler.postDelayed(text::glitch, Timing.GRANTED_GLITCH_MS);
        handler.postDelayed(this::enter, Timing.GRANTED_MS);
    }

    private void enter() {
        if (isFinishing()) return;
        Intent intent = new Intent(this, SimpleActivity.class);
        intent.putExtra(EXTRA_ID, agent.id);
        intent.putExtra(SimpleActivity.EXTRA_INTRO, true);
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
