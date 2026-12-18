package com.nexus.mobile.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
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
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.alerts.AlertService;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.data.TokenStore;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.NetworkMapView;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Timing;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Écran principal : la carte du réseau (ce téléphone, le serveur, les PC) et les logs des
 * commandes envoyées depuis ce téléphone.
 */
public class HomeActivity extends NexusActivity {

    // Tailles de l'écran, en dp (et sp pour les titres propres à l'écran)
    private static final float SIDE_DP = 20;
    private static final float HEADER_Y_DP = 10;
    private static final float HEADER_END_DP = 8;
    private static final float BRAND_SP = 40;
    private static final float SUMMARY_GAP_DP = 16;
    private static final float TABS_TOP_DP = 6;
    private static final float TAB_SP = 26;
    private static final float TAB_PAD_DP = 8;
    private static final float UNDERLINE_DP = 4;
    private static final float TAB_GAP_DP = 24;
    private static final float LOGS_PAD_DP = 12;
    private static final float LOGS_BOTTOM_DP = 24;
    private static final float LOGS_INNER_X_DP = 4;
    private static final float LOGS_INNER_Y_DP = 10;
    private static final float LOGS_NOTE_TOP_DP = 10;
    private static final float STEP_DP = 3;
    private static final float ICON_DP = 24;
    private static final float TOUCH_DP = 48;
    private static final float OPTIONS_SP = 24;
    private static final float SECTION_TOP_DP = 22;
    private static final float SECTION_BOTTOM_DP = 4;
    private static final float NOTE_TOP_DP = 6;
    private static final float BUTTON_GAP_DP = 20;
    private static final float ACTIONS_TOP_DP = 20;
    private static final float FACT_PAD_DP = 3;
    private static final float KEY_GAP_DP = 18;

    /** Rafraîchissement des agents, en millisecondes. */

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshAgents = this::refreshAgents;
    private final Runnable refreshLogs = this::refreshLogs;
    private NetworkMapView map;
    private TextView summary;
    private TextView[] tabs;
    private View[] underlines;
    private View mapPage;
    private View logsPage;
    private LinearLayout logs;
    private List<Agent> agents = new ArrayList<>();
    private boolean showingLogs;
    private boolean resumed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!Session.open(this) || Session.catalogue() == null) {
            // Processus recréé par Android : on repasse par le démarrage.
            startActivity(new Intent(this, BootActivity.class));
            finish();
            return;
        }

        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Palette.GRAPHITE);

        // En-tête
        LinearLayout top = Ui.row(this);
        top.setBackgroundColor(Palette.NOIR);
        top.setPadding(Ui.dp(this, SIDE_DP), Ui.dp(this, HEADER_Y_DP), Ui.dp(this, HEADER_END_DP), Ui.dp(this, HEADER_Y_DP));
        GlitchTextView brand = new GlitchTextView(this);
        brand.setText(Ui.BRAND);
        brand.setTypeface(Ui.pixel(this));
        brand.setTextSize(BRAND_SP);
        brand.setTextColor(Palette.CRAIE);
        brand.setIncludeFontPadding(false);
        top.addView(brand, Ui.wrap());
        summary = Ui.text(this, "", TextSize.BODY, Palette.BRUME);
        summary.setSingleLine(true);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams summaryParams = Ui.weight(1);
        summaryParams.leftMargin = Ui.dp(this, SUMMARY_GAP_DP);
        top.addView(summary, summaryParams);
        top.addView(iconButton("process", "Settings", v -> settings()));
        page.addView(top, Ui.fill());

        // Onglets
        LinearLayout tabRow = Ui.row(this);
        tabRow.setPadding(Ui.dp(this, SIDE_DP), Ui.dp(this, TABS_TOP_DP), Ui.dp(this, SIDE_DP), 0);
        tabs = new TextView[2];
        underlines = new View[2];
        String[] names = {"Network", "Logs"};
        for (int i = 0; i < 2; i++) {
            final int index = i;
            LinearLayout tab = Ui.column(this);
            tabs[i] = Ui.title(this, names[i], TAB_SP, Palette.BRUME);
            tabs[i].setPadding(0, Ui.dp(this, TAB_PAD_DP), 0, Ui.dp(this, TAB_PAD_DP));
            tab.addView(tabs[i], Ui.wrap());
            underlines[i] = new View(this);
            underlines[i].setBackgroundColor(Palette.CRAIE);
            tab.addView(underlines[i], new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, UNDERLINE_DP)));
            tab.setOnClickListener(v -> select(index == 1));
            LinearLayout.LayoutParams params = Ui.wrap();
            params.rightMargin = Ui.dp(this, TAB_GAP_DP);
            tabRow.addView(tab, params);
        }
        page.addView(tabRow, Ui.fill());

        // Contenu
        FrameLayout content = new FrameLayout(this);
        ScrollView mapScroll = new ScrollView(this);
        mapScroll.setFillViewport(true);
        map = new NetworkMapView(this, Ui.pixel(this), Ui.text(this));
        map.setBackgroundColor(Palette.NOIR);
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
        mapScroll.addView(map);
        mapScroll.setBackgroundColor(Palette.NOIR);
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
        page.addView(content, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setPage(page);
        agents = Session.agents();
        showMap(true);
        select(false);
    }

    private View iconButton(String icon, String description, View.OnClickListener listener) {
        FrameLayout box = new FrameLayout(this);
        ImageView image = Pixels.icon(this, icon, ICON_DP);
        box.addView(image, new FrameLayout.LayoutParams(image.getLayoutParams().width, image.getLayoutParams().height, android.view.Gravity.CENTER));
        box.setBackground(CoinDrawable.pressable(Palette.TRANSPARENT, Palette.ACIER, Ui.dp(this, STEP_DP)));
        box.setContentDescription(description);
        box.setOnClickListener(listener);
        int size = Ui.dp(this, TOUCH_DP);
        box.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return box;
    }

    private void select(boolean logsTab) {
        showingLogs = logsTab;
        for (int i = 0; i < 2; i++) {
            boolean on = (i == 1) == logsTab;
            tabs[i].setTextColor(on ? Palette.CRAIE : Palette.BRUME);
            underlines[i].setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        }
        mapPage.setVisibility(logsTab ? View.GONE : View.VISIBLE);
        logsPage.setVisibility(logsTab ? View.VISIBLE : View.GONE);
        handler.removeCallbacks(refreshLogs);
        if (logsTab && resumed) refreshLogs();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return; // redirigé vers le démarrage dans onCreate
        resumed = true;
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
        map.requestSent();
        Session.api().get(this, "/api/v1/agents", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                map.answered(true);
                agents = Agent.list(body);
                Session.setAgents(agents);
                showMap(true);
                next();
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
                map.answered(false);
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
        map.show(pairing.name, Uri.parse(pairing.server).getHost(), reachable, agents);
        int online = 0;
        for (Agent agent : agents) if (agent.isOnline()) online++;
        if (!reachable) {
            summary.setText("Server unreachable");
            summary.setTextColor(Palette.ALERTE_TEXTE);
        } else if (agents.isEmpty()) {
            summary.setText("No PC paired yet");
            summary.setTextColor(Palette.BRUME);
        } else {
            summary.setText(online + " of " + Format.plural(agents.size(), "PC") + " online");
            summary.setTextColor(Palette.BRUME);
        }
    }

    private void refreshLogs() {
        handler.removeCallbacks(refreshLogs);
        Session.api().get(this, "/api/v1/commands", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                LogLines.fill(HomeActivity.this, logs, Command.list(body), true, command -> sheet().show(command));
                if (resumed && showingLogs) handler.postDelayed(refreshLogs, Timing.LOGS_REFRESH_MS);
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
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
        String link;
        int color = Palette.CRAIE;
        if (pairing.server.startsWith("https://")) link = "Encrypted (https)";
        else if (Api.isExposed(pairing.server)) {
            link = "Unencrypted over the internet";
            color = Palette.ALERTE_TEXTE;
        } else link = "Unencrypted, local network";
        facts.addView(fact("Link", link, color));
        facts.addView(fact("Token", "Encrypted with an Android Keystore key", Palette.CRAIE));
        box.addView(facts, Ui.fill());

        box.addView(Ui.title(this, "Options", OPTIONS_SP, Palette.CRAIE), Ui.margins(Ui.fill(), this, SECTION_TOP_DP, SECTION_BOTTOM_DP));
        box.addView(Options.panel(this), Ui.fill());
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
        box.addView(Ui.text(this, "This phone deletes its token and goes back to the pairing screen.", TextSize.LEAD, Palette.CRAIE));
        box.addView(Ui.text(this, "The token stays valid on the server until you click Revoke on this phone in the dashboard.", TextSize.BODY, Palette.BRUME), Ui.margins(Ui.fill(), this, NOTE_TOP_DP, 0));
        LinearLayout row = Ui.row(this);
        TextView forget = Ui.button(this, "Forget", Ui.Kind.DANGER);
        forget.setOnClickListener(v -> {
            Prefs.setAlerts(this, false);
            AlertService.sync(this);
            Session.forget(this);
            Intent intent = new Intent(this, PairingActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });
        TextView cancel = Ui.button(this, "Cancel", Ui.Kind.LINK);
        cancel.setOnClickListener(v -> sheet().close());
        row.addView(forget, Ui.wrap());
        LinearLayout.LayoutParams params = Ui.wrap();
        params.leftMargin = Ui.dp(this, BUTTON_GAP_DP);
        row.addView(cancel, params);
        box.addView(row, Ui.margins(Ui.fill(), this, ACTIONS_TOP_DP, 0));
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
