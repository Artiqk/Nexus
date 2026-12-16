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
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.Terminal;

import org.json.JSONObject;

import java.util.List;

/**
 * Démarrage : vérifie le jeton, charge le catalogue et les agents, en affichant chaque
 * étape réelle dans un terminal. Rien n'est simulé : chaque ligne est une vraie réponse.
 */
public class BootActivity extends NexusActivity {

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
        int pad = Ui.dp(this, 24);
        page.setPadding(pad, pad, pad, pad);
        scroll.addView(page);

        GlitchTextView brand = new GlitchTextView(this);
        brand.setText(Ui.BRAND);
        brand.setTypeface(Ui.pixel(this));
        brand.setTextSize(88);
        brand.setTextColor(Ui.CRAIE);
        brand.setIncludeFontPadding(false);
        page.addView(brand, Ui.wrap());
        page.addView(Ui.mono(this, "remote control uplink // mobile", 13, Ui.BRUME), Ui.margins(Ui.fill(), this, 2, 24));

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
        params.leftMargin = Ui.dp(this, 20);
        actions.addView(change, params);
        page.addView(actions, Ui.margins(Ui.fill(), this, 20, 0));

        setPage(scroll);
        brand.post(brand::glitch);

        terminal.type(Ui.BRAND + " MOBILE " + versionName(), Ui.CRAIE);
        if (Session.open(this)) com.nexus.mobile.alerts.AlertService.sync(this);
        if (!Session.open(this)) {
            terminal.type("> no pairing found on this phone", Ui.BRUME);
            terminal.pause(450);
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
        terminal.type("> uplink " + server, Ui.BRUME);
        if (Api.isExposed(server)) terminal.type("! unencrypted connection over the internet: use https://", Ui.ALERTE_TEXTE);

        Session.api().get(this, "/api/v1/me", new Api.Callback() {
            @Override
            public void done(JSONObject me) {
                terminal.type("> identity ..... " + me.optString("name") + " [" + me.optString("device_id") + "]", Ui.CRAIE);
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
                terminal.type("> catalogue .... " + catalogue.commands.size() + " commands", Ui.CRAIE);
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
                terminal.type("> agents ....... " + online + "/" + agents.size() + " online", Ui.CRAIE);
                terminal.type("> link established", Ui.CRAIE);
                terminal.pause(380);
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
        terminal.type("! " + error.code + ": " + error.getMessage(), Ui.ALERTE_TEXTE);
        terminal.then(() -> actions.setVisibility(LinearLayout.VISIBLE));
    }

    private void toPairing() {
        startActivity(new Intent(this, PairingActivity.class));
        overridePendingTransition(0, 0);
        finish();
    }
}
