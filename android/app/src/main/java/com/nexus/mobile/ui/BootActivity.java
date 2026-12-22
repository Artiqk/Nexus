package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.data.UnlockKey;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Timing;
import com.nexus.mobile.widget.Terminal;

import org.json.JSONObject;

import java.util.List;

/**
 * Démarrage : vérifie le jeton, charge le catalogue et les agents, en affichant chaque
 * étape réelle dans un terminal. Rien n'est simulé : chaque ligne est une vraie réponse.
 */
public class BootActivity extends NexusActivity {

    private static final float PAD_DP = 24;
    private static final float BRAND_SP = 88;
    private static final float TAGLINE_TOP_DP = 2;
    private static final float TAGLINE_BOTTOM_DP = 24;
    private static final float BUTTON_GAP_DP = 20;
    private static final float ACTIONS_TOP_DP = 20;

    private Terminal terminal;
    private LinearLayout actions;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Prefs.dropUsage(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = Ui.column(this);
        page.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, PAD_DP);
        page.setPadding(pad, pad, pad, pad);
        scroll.addView(page);

        GlitchTextView brand = new GlitchTextView(this);
        brand.setText(Ui.BRAND);
        brand.setTypeface(Ui.pixel(this));
        brand.setTextSize(BRAND_SP);
        brand.setTextColor(Palette.CRAIE);
        brand.setIncludeFontPadding(false);
        page.addView(brand, Ui.wrap());
        page.addView(Ui.mono(this, "remote control uplink // mobile", TextSize.SMALL, Palette.BRUME), Ui.margins(Ui.fill(), this, TAGLINE_TOP_DP, TAGLINE_BOTTOM_DP));

        terminal = new Terminal(this, Ui.mono(this));
        page.addView(terminal, Ui.fill());

        actions = Ui.row(this);
        actions.setVisibility(LinearLayout.GONE);
        TextView retry = Ui.button(this, "Retry", Ui.Kind.PRIMARY);
        retry.setOnClickListener(v -> {
            actions.setVisibility(LinearLayout.GONE);
            connect();
        });
        TextView change = Ui.button(this, "Pair again", Ui.Kind.LINK);
        change.setOnClickListener(v -> toPairing());
        actions.addView(retry, Ui.wrap());
        LinearLayout.LayoutParams params = Ui.wrap();
        params.leftMargin = Ui.dp(this, BUTTON_GAP_DP);
        actions.addView(change, params);
        page.addView(actions, Ui.margins(Ui.fill(), this, ACTIONS_TOP_DP, 0));

        setPage(scroll);
        brand.post(brand::glitch);

        terminal.type(Ui.BRAND + " MOBILE " + versionName(), Palette.CRAIE);
        if (Session.open(this) && !UnlockKey.exists()) {
            pairAgain();
            return;
        }
        if (Session.open(this)) com.nexus.mobile.alerts.AlertService.sync(this);
        if (!Session.open(this)) {
            terminal.type("> no pairing found on this phone", Palette.BRUME);
            terminal.pause(Timing.BOOT_NO_PAIRING_PAUSE_MS);
            terminal.then(this::toPairing);
            return;
        }
        connect();
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private void connect() {
        final String server = Session.pairing().server;
        terminal.type("> uplink " + server, Palette.BRUME);
        if (Api.isExposed(server)) {
            terminal.type("! refused: http:// outside your local network. The token was not sent. Give the server https://, then pair again.", Palette.ALERTE_TEXTE);
            // Réessayer donnerait la même réponse : il ne reste que l'appairage
            TextView again = Ui.button(this, "Pair again", Ui.Kind.PRIMARY);
            again.setOnClickListener(v -> toPairing());
            actions.removeAllViews();
            actions.addView(again, Ui.wrap());
            terminal.then(() -> actions.setVisibility(LinearLayout.VISIBLE));
            return;
        }

        Session.api().get(this, "/api/v1/me", new Api.Callback() {
            @Override
            public void done(JSONObject me) {
                terminal.type("> identity ..... " + me.optString("name") + " [" + me.optString("device_id") + "]", Palette.CRAIE);
                loadCatalogue();
            }

            @Override
            public void failed(ApiException error) {
                fail(error);
            }
        });
    }

    private void loadCatalogue() {
        Session.api().get(this, "/api/v1/catalogue", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                Catalogue catalogue = new Catalogue(body);
                Session.setCatalogue(catalogue);
                terminal.type("> catalogue .... " + catalogue.commands.size() + " commands", Palette.CRAIE);
                loadAgents();
            }

            @Override
            public void failed(ApiException error) {
                fail(error);
            }
        });
    }

    private void loadAgents() {
        Session.api().get(this, "/api/v1/agents", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                List<Agent> agents = Agent.list(body);
                Session.setAgents(agents);
                int online = 0;
                for (Agent agent : agents) if (agent.isOnline()) online++;
                terminal.type("> agents ....... " + online + "/" + agents.size() + " online", Palette.CRAIE);
                terminal.type("> link established", Palette.CRAIE);
                terminal.pause(Timing.BOOT_DONE_PAUSE_MS);
                terminal.then(() -> {
                    startActivity(new Intent(BootActivity.this, HomeActivity.class));
                    overridePendingTransition(0, 0);
                    finish();
                });
            }

            @Override
            public void failed(ApiException error) {
                fail(error);
            }
        });
    }

    private void fail(ApiException error) {
        if (handleRevoked(error)) return;
        terminal.type("! " + error.code + ": " + error.getMessage(), Palette.ALERTE_TEXTE);
        terminal.then(() -> actions.setVisibility(LinearLayout.VISIBLE));
    }

    private void toPairing() {
        startActivity(new Intent(this, PairingActivity.class));
        overridePendingTransition(0, 0);
        finish();
    }
}
