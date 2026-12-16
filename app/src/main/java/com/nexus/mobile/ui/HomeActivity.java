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
import com.nexus.mobile.widget.Pixels;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Écran principal : la carte du réseau (ce téléphone, le serveur, les PC) et les logs des
 * commandes envoyées depuis ce téléphone.
 */
public class HomeActivity extends NexusActivity {

    /** Rafraîchissement des agents, en millisecondes. */
    private static final long REFRESH = 3000;
    private static final long LOGS_REFRESH = 5000;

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
        page.setBackgroundColor(Ui.GRAPHITE);

        // En-tête
        LinearLayout top = Ui.row(this);
        top.setBackgroundColor(Ui.NOIR);
        top.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        GlitchTextView brand = new GlitchTextView(this);
        brand.setText(Ui.BRAND);
        brand.setTypeface(Ui.pixel(this));
        brand.setTextSize(40);
        brand.setTextColor(Ui.CRAIE);
        brand.setIncludeFontPadding(false);
        top.addView(brand, Ui.wrap());
        summary = Ui.text(this, "", 15, Ui.BRUME);
        summary.setSingleLine(true);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams summaryParams = Ui.weight(1);
        summaryParams.leftMargin = Ui.dp(this, 16);
        top.addView(summary, summaryParams);
        top.addView(iconButton("process", "Settings", v -> settings()));
        page.addView(top, Ui.fill());

        // Onglets
        LinearLayout tabRow = Ui.row(this);
        tabRow.setPadding(Ui.dp(this, 20), Ui.dp(this, 6), Ui.dp(this, 20), 0);
        tabs = new TextView[2];
        underlines = new View[2];
        String[] names = {"Network", "Logs"};
        for (int i = 0; i < 2; i++) {
            final int index = i;
            LinearLayout tab = Ui.column(this);
            tabs[i] = Ui.title(this, names[i], 26, Ui.BRUME);
            tabs[i].setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            tab.addView(tabs[i], Ui.wrap());
            underlines[i] = new View(this);
            underlines[i].setBackgroundColor(Ui.CRAIE);
            tab.addView(underlines[i], new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 4)));
            tab.setOnClickListener(v -> select(index == 1));
            LinearLayout.LayoutParams params = Ui.wrap();
            params.rightMargin = Ui.dp(this, 24);
            tabRow.addView(tab, params);
        }
        page.addView(tabRow, Ui.fill());

        // Contenu
        FrameLayout content = new FrameLayout(this);
        ScrollView mapScroll = new ScrollView(this);
        mapScroll.setFillViewport(true);
        map = new NetworkMapView(this, Ui.pixel(this), Ui.text(this));
        map.setBackgroundColor(Ui.NOIR);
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
        mapScroll.setBackgroundColor(Ui.NOIR);
        mapPage = mapScroll;
        content.addView(mapScroll);

        ScrollView logScroll = new ScrollView(this);
        LinearLayout logBox = Ui.column(this);
        logBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 24));
        logs = Ui.column(this);
        logs.setBackground(new CoinDrawable(Ui.NOIR, Ui.dp(this, 3)));
        logs.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        logs.addView(Ui.mono(this, "  loading…", 13, Ui.BRUME));
        logBox.addView(logs, Ui.fill());
        logBox.addView(Ui.text(this, "The last 50 commands sent from this phone. Tap one to see its result.", 14, Ui.BRUME), Ui.margins(Ui.fill(), this, 10, 0));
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
        ImageView image = Pixels.icon(this, icon, 24);
        box.addView(image, new FrameLayout.LayoutParams(image.getLayoutParams().width, image.getLayoutParams().height, android.view.Gravity.CENTER));
        box.setBackground(CoinDrawable.pressable(0, Ui.ACIER, Ui.dp(this, 3)));
        box.setContentDescription(description);
        box.setOnClickListener(listener);
        int size = Ui.dp(this, 48);
        box.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return box;
    }

    private void select(boolean logsTab) {
        showingLogs = logsTab;
        for (int i = 0; i < 2; i++) {
            boolean on = (i == 1) == logsTab;
            tabs[i].setTextColor(on ? Ui.CRAIE : Ui.BRUME);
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
                if (resumed) handler.postDelayed(refreshAgents, REFRESH);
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
            summary.setTextColor(Ui.ALERTE_TEXTE);
        } else if (agents.isEmpty()) {
            summary.setText("No PC paired yet");
            summary.setTextColor(Ui.BRUME);
        } else {
            summary.setText(online + " of " + Format.plural(agents.size(), "PC") + " online");
            summary.setTextColor(Ui.BRUME);
        }
    }

    private void refreshLogs() {
        handler.removeCallbacks(refreshLogs);
        Session.api().get(this, "/api/v1/commands", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                LogLines.fill(HomeActivity.this, logs, Command.list(body), true, command -> sheet().show(command));
                if (resumed && showingLogs) handler.postDelayed(refreshLogs, LOGS_REFRESH);
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
                if (resumed && showingLogs) handler.postDelayed(refreshLogs, LOGS_REFRESH);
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
        facts.addView(fact("Name", pairing.name, Ui.CRAIE));
        facts.addView(fact("Device", pairing.deviceId, Ui.CRAIE));
        facts.addView(fact("Server", pairing.server, Ui.CRAIE));
        String link;
        int color = Ui.CRAIE;
        if (pairing.server.startsWith("https://")) link = "Encrypted (https)";
        else if (Api.isExposed(pairing.server)) {
            link = "Unencrypted over the internet";
            color = Ui.ALERTE_TEXTE;
        } else link = "Unencrypted, local network";
        facts.addView(fact("Link", link, color));
        facts.addView(fact("Token", "Encrypted with an Android Keystore key", Ui.CRAIE));
        box.addView(facts, Ui.fill());

        box.addView(Ui.title(this, "Options", 24, Ui.CRAIE), Ui.margins(Ui.fill(), this, 22, 4));
        box.addView(toggle("Sounds", "Short beeps on send, success and failure", Prefs.sounds(this), on -> Prefs.setSounds(this, on)), Ui.fill());
        // FLASH (blanc) : l'écran s'inverse trois fois ; BLINK (gris) : seule l'icône clignote
        box.addView(toggle("Send effect", "FLASH: the screen inverts 3 times when sending. BLINK: only the icon blinks once.",
                !Prefs.blink(this), "FLASH", "BLINK", on -> Prefs.setBlink(this, !on)), Ui.fill());
        box.addView(toggle("Alerts", "Notify when a PC goes online or offline, or someone signs in or unlocks it. Keeps a small notification while listening.",
                Prefs.alerts(this), this::setAlerts), Ui.fill());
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
        LinearLayout.LayoutParams params = Ui.margins(Ui.wrap(), this, 22, 0);
        box.addView(forget, params);
    }

    private interface Switch {
        void set(boolean on);
    }

    /** Une option : libellé, explication, et un interrupteur ON / OFF inversé quand actif. */
    private View toggle(String name, String description, boolean initial, final Switch onChange) {
        return toggle(name, description, initial, "ON ", "OFF", onChange);
    }

    /** Une option à deux états ; onText s'affiche en blanc, offText en gris. */
    private View toggle(String name, String description, boolean initial, final String onText, final String offText, final Switch onChange) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        LinearLayout texts = Ui.column(this);
        TextView title = Ui.text(this, name, 16, Ui.CRAIE);
        title.setTypeface(Ui.bold(this));
        texts.addView(title, Ui.fill());
        texts.addView(Ui.text(this, description, 13, Ui.BRUME), Ui.fill());
        row.addView(texts, Ui.weight(1));
        final TextView state = Ui.mono(this, "", 14, Ui.NOIR);
        state.setGravity(android.view.Gravity.CENTER);
        state.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        final boolean[] on = {initial};
        final Runnable paint = () -> {
            state.setText(on[0] ? onText : offText);
            state.setTextColor(on[0] ? Ui.NOIR : Ui.BRUME);
            state.setBackground(new CoinDrawable(on[0] ? Ui.CRAIE : Ui.ACIER, Ui.dp(this, 3)));
        };
        paint.run();
        row.setOnClickListener(v -> {
            on[0] = !on[0];
            paint.run();
            onChange.set(on[0]);
        });
        LinearLayout.LayoutParams params = Ui.wrap();
        params.leftMargin = Ui.dp(this, 12);
        row.addView(state, params);
        return row;
    }

    private void setAlerts(boolean on) {
        Prefs.setAlerts(this, on);
        if (on && android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        AlertService.sync(this);
        toast(on ? "Listening for alerts" : "Alerts off");
    }

    private void confirmForget() {
        LinearLayout box = sheet().open("warning", "Forget pairing?");
        box.addView(Ui.text(this, "This phone deletes its token and goes back to the pairing screen.", 16, Ui.CRAIE));
        box.addView(Ui.text(this, "The token stays valid on the server until you click Revoke on this phone in the dashboard.", 15, Ui.BRUME), Ui.margins(Ui.fill(), this, 6, 0));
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
        params.leftMargin = Ui.dp(this, 20);
        row.addView(cancel, params);
        box.addView(row, Ui.margins(Ui.fill(), this, 20, 0));
    }

    private TableRow fact(String key, String value, int color) {
        TableRow row = new TableRow(this);
        TextView name = Ui.text(this, key, 15, Ui.BRUME);
        name.setPadding(0, Ui.dp(this, 3), Ui.dp(this, 18), Ui.dp(this, 3));
        TextView text = Ui.mono(this, value, 14, color);
        text.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 3));
        row.addView(name);
        row.addView(text);
        return row;
    }
}
