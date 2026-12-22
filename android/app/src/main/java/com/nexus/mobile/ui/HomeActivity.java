package com.nexus.mobile.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.alerts.AlertService;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.data.TokenStore;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexMenuView;
import com.nexus.mobile.widget.RailSwitch;
import com.nexus.mobile.widget.TimerBar;
import com.nexus.mobile.widget.NetworkMapView;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Timing;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * La carte des agents (0.16, conventions) : en-tête « Nexus », étiquette \\AGENTS, la carte posée
 * sur le pavage (serveur au centre, un PC par case voisine), et en bas le rail MAP | LOGS.
 * Serveur injoignable : le serveur seul en rouge et la barre-minuteur RETRYING... entre lui et
 * le rail. Toucher le serveur ouvre la fiche de ce téléphone (options, oubli de l'appairage).
 */
public class HomeActivity extends NexusActivity {

    // Tailles de l'écran, en dp (et sp pour les titres), les mêmes que la page de commande
    private static final int SIDE_DP = 20;
    private static final int HEADER_TOP_DP = 12;
    private static final int HEADER_END_DP = 16;
    private static final int HEADER_BOTTOM_DP = 4;
    private static final float TITLE_SP = 30;
    private static final float TAG_SP = 34;
    private static final int TAG_TOP_DP = 4;
    private static final int BOTTOM_PAD_DP = 6;
    private static final int BOTTOM_ROW_DP = 46;
    private static final float LOGS_PAD_DP = 12;
    private static final float LOGS_BOTTOM_DP = 24;
    private static final float LOGS_INNER_X_DP = 4;
    private static final float LOGS_INNER_Y_DP = 10;
    private static final float LOGS_NOTE_TOP_DP = 10;
    private static final float STEP_DP = 3;
    private static final float SECTION_TOP_DP = 22;
    private static final float SECTION_BOTTOM_DP = 4;
    private static final float NOTE_TOP_DP = 6;
    private static final float BUTTON_GAP_DP = 20;
    private static final float ACTIONS_TOP_DP = 20;
    private static final float FACT_PAD_DP = 3;
    private static final float KEY_GAP_DP = 18;
    /** Sous le serveur : son étiquette et sa ligne d'état, avant la barre-minuteur. */
    private static final float SERVER_LABEL_DP = 56;

    /** Recréé par le changement de police : les réglages se rouvrent, au même défilement. */
    private static final String STATE_SETTINGS = "settings";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshAgents = this::refreshAgents;
    private final Runnable refreshLogs = this::refreshLogs;
    private final Runnable tick = this::tick;
    private NetworkMapView map;
    private TextView status;
    private TextView counter;
    private TextView heading;
    private View mapPage;
    private View logsPage;
    private LinearLayout logs;
    private boolean logsLoaded;
    private TimerBar timerBar;
    private View bottomRow;
    private List<Agent> agents = new ArrayList<>();
    private boolean showingLogs;
    private boolean resumed;
    private boolean restyling;
    /** Serveur injoignable depuis (uptime), ou -1. */
    private long downSince = -1;
    private long serverMs = -1;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!Session.open(this) || Session.catalogue() == null) {
            // Processus recréé par Android : on repasse par le démarrage.
            startActivity(new Intent(this, BootActivity.class));
            finish();
            return;
        }

        FrameLayout page = new FrameLayout(this);
        // Le pavage construit autour du centre de l'écran, sans case principale
        page.setBackground(new HexBackdrop(this));
        LinearLayout column = Ui.column(this);
        page.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        int side = Ui.dp(this, SIDE_DP);

        // En-tête : « Nexus », ce téléphone ; le compteur des PC en ligne à droite, sur la ligne du titre
        LinearLayout top = Ui.row(this);
        top.setPadding(side, Ui.dp(this, HEADER_TOP_DP), Ui.dp(this, HEADER_END_DP), Ui.dp(this, HEADER_BOTTOM_DP));
        LinearLayout names = Ui.column(this);
        GlitchTextView brand = new GlitchTextView(this);
        brand.setText("Nexus");
        brand.setTypeface(Ui.pixel(this));
        brand.setTextSize(TITLE_SP);
        brand.setTextColor(Palette.CRAIE);
        brand.setIncludeFontPadding(false);
        brand.setIdle(false);
        names.addView(brand, Ui.wrap());
        status = Ui.text(this, "", TextSize.NOTE, Palette.BRUME);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(status, Ui.wrap());
        top.addView(names, Ui.weight(1));
        counter = Ui.mono(this, "", TextSize.SMALL, Palette.BRUME);
        top.addView(counter, Ui.wrap());
        column.addView(top, Ui.fill());

        heading = new TextView(this);
        Tags.style(heading, TAG_SP);
        heading.setText(Tags.of("Agents"));
        LinearLayout.LayoutParams headingParams = Ui.margins(Ui.fill(), this, TAG_TOP_DP, 0);
        headingParams.leftMargin = side;
        headingParams.rightMargin = side;
        column.addView(heading, headingParams);

        // Contenu : la carte, ou les logs
        FrameLayout content = new FrameLayout(this);
        ScrollView mapScroll = new ScrollView(this);
        mapScroll.setFillViewport(true);
        map = new NetworkMapView(this, Ui.pixel(this), Ui.mono(this));
        map.setListener(new NetworkMapView.Listener() {
            @Override
            public void onAgent(Agent agent) {
                // Le PC devient la cible : profil, puis HACK
                Intent intent = new Intent(HomeActivity.this, TargetActivity.class);
                intent.putExtra(TargetActivity.EXTRA_ID, agent.id);
                startActivity(intent);
            }

            @Override
            public void onServer() {
                settings();
            }
        });
        mapScroll.addView(map, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        mapPage = mapScroll;
        content.addView(mapScroll);

        ScrollView logScroll = new ScrollView(this);
        LinearLayout logBox = Ui.column(this);
        logBox.setPadding(Ui.dp(this, LOGS_PAD_DP), Ui.dp(this, LOGS_PAD_DP), Ui.dp(this, LOGS_PAD_DP), Ui.dp(this, LOGS_BOTTOM_DP));
        logs = Ui.column(this);
        logs.setBackground(new CoinDrawable(Palette.NOIR, Ui.dp(this, STEP_DP)));
        logs.setPadding(Ui.dp(this, LOGS_INNER_X_DP), Ui.dp(this, LOGS_INNER_Y_DP), Ui.dp(this, LOGS_INNER_X_DP), Ui.dp(this, LOGS_INNER_Y_DP));
        logs.addView(Ui.mono(this, "  loading…", TextSize.SMALL, Palette.BRUME));
        logBox.addView(logs, Ui.fill());
        logBox.addView(Ui.text(this, "The last 50 commands sent from this phone. Tap one to see its result.", TextSize.NOTE, Palette.BRUME), Ui.margins(Ui.fill(), this, LOGS_NOTE_TOP_DP, 0));
        logScroll.addView(logBox);
        logsPage = logScroll;
        content.addView(logScroll);

        // Serveur injoignable : la barre-minuteur, placée entre le serveur et le rail (placeTimerBar)
        timerBar = new TimerBar(this, Ui.text(this), Ui.mono(this), Ui.bold(this));
        timerBar.setPadding(side, 0, side, 0);
        timerBar.setVisibility(View.GONE);
        content.addView(timerBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        column.addView(content, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // En bas : le rail MAP | LOGS (conventions, feuille 5)
        LinearLayout bottom = Ui.row(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(side, 0, side, Ui.dp(this, BOTTOM_PAD_DP));
        bottom.setMinimumHeight(Ui.dp(this, BOTTOM_ROW_DP));
        RailSwitch rail = new RailSwitch(this, Ui.pixel(this), Ui.mono(this), "View", "VIEW", "MAP", "LOGS");
        rail.setListener(this::select);
        bottom.addView(rail, Ui.wrap());
        column.addView(bottom, Ui.fill());
        bottomRow = bottom;

        page.getViewTreeObserver().addOnPreDrawListener(() -> {
            placeTimerBar();
            return true;
        });
        setPage(page);
        agents = Session.agents();
        showMap(true);
        select(false);
        if (state != null && state.containsKey(STATE_SETTINGS)) {
            settings();
            sheet().scrollTo(state.getInt(STATE_SETTINGS));
        }
    }

    /** La police des titres ou sa graisse a changé : tout l'écran est reconstruit, réglages ouverts. */
    private void restyle() {
        if (isFinishing() || isDestroyed()) return;
        restyling = true;
        recreate();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (restyling) state.putInt(STATE_SETTINGS, sheet().scrolled());
    }

    /** La barre-minuteur au milieu du vide entre l'étiquette du serveur (centre de l'écran) et le rail. */
    private void placeTimerBar() {
        if (timerBar.getVisibility() != View.VISIBLE || timerBar.getHeight() == 0) return;
        int[] at = new int[2];
        timerBar.getLocationInWindow(at);
        float natural = at[1] - timerBar.getTranslationY() + timerBar.getHeight() / 2f;
        float above = timerBar.getRootView().getHeight() / 2f + HexMenuView.cellRadius(this, map.getWidth()) + Ui.dp(this, SERVER_LABEL_DP);
        bottomRow.getLocationInWindow(at);
        float shift = Math.round((above + at[1]) / 2f - natural);
        if (Math.abs(shift - timerBar.getTranslationY()) >= 1) timerBar.setTranslationY(shift);
    }

    private void select(boolean logsTab) {
        showingLogs = logsTab;
        heading.setText(Tags.of(logsTab ? "Logs" : "Agents"));
        mapPage.setVisibility(logsTab ? View.GONE : View.VISIBLE);
        logsPage.setVisibility(logsTab ? View.VISIBLE : View.GONE);
        timerBar.setVisibility(!logsTab && downSince >= 0 ? View.VISIBLE : View.GONE);
        handler.removeCallbacks(refreshLogs);
        if (logsTab && resumed) refreshLogs();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return; // redirigé vers le démarrage dans onCreate
        resumed = true;
        map.release();
        refreshAgents();
        if (showingLogs) refreshLogs();
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacksAndMessages(null);
        super.onPause();
    }

    private void refreshAgents() {
        handler.removeCallbacks(refreshAgents);
        final long sent = SystemClock.uptimeMillis();
        Session.api().get(this, "/api/v1/agents", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                serverMs = SystemClock.uptimeMillis() - sent;
                agents = Agent.list(body);
                Session.setAgents(agents);
                showMap(true);
                next();
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
                showMap(false);
                next();
            }

            private void next() {
                if (resumed) handler.postDelayed(refreshAgents, Timing.AGENTS_REFRESH_MS);
            }
        });
    }

    private void showMap(boolean reachable) {
        TokenStore.Pairing pairing = Session.pairing();
        String host = Uri.parse(pairing.server).getHost();
        map.show(reachable, reachable ? (serverMs < 0 ? "running" : serverMs + " ms") : "no answer", agents);
        int online = 0;
        for (Agent agent : agents) if (agent.isOnline()) online++;
        if (reachable) {
            downSince = -1;
            status.setText(NetworkMapView.tagName(pairing.name) + " · " + host);
            status.setTextColor(Palette.BRUME);
            counter.setText(online + "/" + agents.size() + " on");
        } else {
            if (downSince < 0) downSince = SystemClock.uptimeMillis();
            status.setText("server unreachable");
            status.setTextColor(Palette.ALERTE_TEXTE);
            counter.setText("?/" + agents.size());
        }
        timerBar.setVisibility(!showingLogs && !reachable ? View.VISIBLE : View.GONE);
        tick();
    }

    /** La barre-minuteur compte depuis la première absence de réponse. */
    private void tick() {
        handler.removeCallbacks(tick);
        if (downSince < 0) return;
        String host = Uri.parse(Session.pairing().server).getHost();
        timerBar.set("RETRYING...", "SERVER · " + host + " · EVERY " + Timing.AGENTS_REFRESH_MS / Format.SECOND_MS + " S",
                SystemClock.uptimeMillis() - downSince, -1);
        if (resumed) handler.postDelayed(tick, Timing.CLOCK_TICK_MS);
    }

    private void refreshLogs() {
        handler.removeCallbacks(refreshLogs);
        Session.api().get(this, "/api/v1/commands", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                logsLoaded = true;
                LogLines.fill(HomeActivity.this, logs, Command.list(body), true, command -> sheet().show(command));
                if (resumed && showingLogs) handler.postDelayed(refreshLogs, Timing.LOGS_REFRESH_MS);
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
                if (!logsLoaded) {
                    logs.removeAllViews();
                    logs.addView(Ui.mono(HomeActivity.this, "> cannot read the logs\n> " + error.getMessage(), TextSize.SMALL, Palette.ALERTE_TEXTE));
                }
                if (resumed && showingLogs) handler.postDelayed(refreshLogs, Timing.LOGS_REFRESH_MS);
            }
        });
    }

    @Override
    public void onCommandFinished(Command command) {
        if (showingLogs) refreshLogs();
    }

    /** Ce téléphone, le serveur, et l'oubli de l'appairage. */
    private void settings() {
        TokenStore.Pairing pairing = Session.pairing();
        LinearLayout box = sheet().open("provisoires/phone", "This phone");
        TableLayout facts = new TableLayout(this);
        facts.setColumnShrinkable(1, true);
        facts.addView(fact("Name", pairing.name, Palette.CRAIE));
        facts.addView(fact("Device", pairing.deviceId, Palette.CRAIE));
        facts.addView(fact("Server", pairing.server, Palette.CRAIE));
        String link = pairing.server.startsWith("https://") ? "Encrypted (https)" : "Unencrypted, local network";
        facts.addView(fact("Link", link, Palette.CRAIE));
        facts.addView(fact("Token", "Encrypted with an Android Keystore key", Palette.CRAIE));
        box.addView(facts, Ui.fill());

        box.addView(Tags.section(this, "Options"), Ui.margins(Ui.wrap(), this, SECTION_TOP_DP, SECTION_BOTTOM_DP));
        box.addView(Options.panel(this, this::restyle), Ui.fill());
        TextView battery = Ui.button(this, "Battery settings (for reliable alerts)", Ui.Kind.LINK);
        battery.setOnClickListener(v -> {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (RuntimeException e) {
                toast("Battery settings are not available on this phone.");
            }
        });
        box.addView(battery, Ui.wrap());

        TextView forget = Ui.button(this, "Forget this pairing", Ui.Kind.DANGER);
        forget.setOnClickListener(v -> confirmForget());
        LinearLayout.LayoutParams params = Ui.margins(Ui.wrap(), this, SECTION_TOP_DP, 0);
        box.addView(forget, params);
    }

    private void confirmForget() {
        LinearLayout box = sheet().open("warning", "Forget pairing?");
        box.addView(Ui.text(this, "The server cancels this phone's access, then the phone deletes its token.", TextSize.LEAD, Palette.CRAIE));
        box.addView(Ui.text(this, "To use Nexus again on this phone, pair it with a new code.", TextSize.BODY, Palette.BRUME), Ui.margins(Ui.fill(), this, NOTE_TOP_DP, 0));
        TextView forget = Ui.button(this, "Forget", Ui.Kind.DANGER);
        forget.setOnClickListener(v -> revoke(forget));
        TextView cancel = Ui.button(this, "Cancel", Ui.Kind.LINK);
        cancel.setOnClickListener(v -> sheet().close());
        box.addView(buttons(forget, cancel), Ui.margins(Ui.fill(), this, ACTIONS_TOP_DP, 0));
    }

    /** Le serveur révoque le jeton d'abord ; le téléphone ne l'oublie qu'ensuite. */
    private void revoke(TextView button) {
        button.setEnabled(false);
        Session.api().delete(this, "/api/v1/me", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                forgetHere();
            }

            @Override
            public void failed(ApiException error) {
                if (error.isUnauthorized()) forgetHere(); // déjà révoqué
                else notRevoked(error);
            }
        });
    }

    /** Le jeton est encore valable sur le serveur : le dire, et laisser le choix. */
    private void notRevoked(ApiException error) {
        boolean unreachable = ApiException.NETWORK.equals(error.code);
        LinearLayout box = sheet().open("warning", unreachable ? "Server unreachable" : "Access not cancelled");
        box.addView(Ui.text(this, "This phone's access is not cancelled yet." + (unreachable ? "" : " " + error.getMessage()), TextSize.LEAD, Palette.CRAIE));
        box.addView(Ui.text(this, "You can forget the pairing anyway. The token then stays valid until you click Revoke on this phone in the dashboard.", TextSize.BODY, Palette.BRUME), Ui.margins(Ui.fill(), this, NOTE_TOP_DP, 0));
        TextView retry = Ui.button(this, "Retry", Ui.Kind.PRIMARY);
        retry.setOnClickListener(v -> revoke(retry));
        TextView anyway = Ui.button(this, "Forget anyway", Ui.Kind.LINK);
        anyway.setOnClickListener(v -> forgetHere());
        box.addView(buttons(retry, anyway), Ui.margins(Ui.fill(), this, ACTIONS_TOP_DP, 0));
    }

    private void forgetHere() {
        // La barre-minuteur et la carte lisent l'appairage : rien ne doit tourner entre l'oubli et onPause
        handler.removeCallbacksAndMessages(null);
        Prefs.setAlerts(this, false);
        AlertService.sync(this);
        Session.forget(this);
        Intent intent = new Intent(this, PairingActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private LinearLayout buttons(TextView main, TextView other) {
        LinearLayout row = Ui.row(this);
        row.addView(main, Ui.wrap());
        LinearLayout.LayoutParams params = Ui.wrap();
        params.leftMargin = Ui.dp(this, BUTTON_GAP_DP);
        row.addView(other, params);
        return row;
    }

    private TableRow fact(String key, String value, int color) {
        TableRow row = new TableRow(this);
        TextView name = Ui.text(this, key, TextSize.BODY, Palette.BRUME);
        name.setPadding(0, Ui.dp(this, FACT_PAD_DP), Ui.dp(this, KEY_GAP_DP), Ui.dp(this, FACT_PAD_DP));
        TextView text = Ui.mono(this, value, TextSize.NOTE, color);
        text.setPadding(0, Ui.dp(this, FACT_PAD_DP), 0, Ui.dp(this, FACT_PAD_DP));
        row.addView(name);
        row.addView(text);
        return row;
    }
}
