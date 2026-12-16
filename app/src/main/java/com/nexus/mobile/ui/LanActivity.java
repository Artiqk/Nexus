package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * NETWORK SCAN : le réseau local vu depuis un PC : network_devices liste les appareils de son
 * sous-réseau privé (requêtes ARP, aucun port sondé). Le chargeur pendant le balayage,
 * puis une liste simple : nom, adresse IP, fabricant.
 */
public class LanActivity extends NexusActivity {

    public static final String EXTRA_ID = "agent_id";

    private Agent agent;
    private TextView subtitle;
    private View waiting;
    private TextView waitText;
    private ScrollView results;
    private LinearLayout list;
    private TextView status;
    private HexBackdrop backdrop;
    private HexLoader loader;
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
        LinearLayout top = Chrome.header(this, "Network scan", "SEEN FROM " + agent.name.toUpperCase(Locale.ROOT));
        subtitle = Chrome.subtitle(top);
        page.addView(top, Ui.fill());

        FrameLayout body = new FrameLayout(this);
        LinearLayout wait = Ui.column(this);
        wait.setGravity(Gravity.CENTER_HORIZONTAL);
        loader = new HexLoader(this);
        LinearLayout.LayoutParams loaderParams = Ui.wrap();
        loaderParams.gravity = Gravity.CENTER_HORIZONTAL;
        wait.addView(loader, loaderParams);
        waitText = Ui.mono(this, "", 12, Ui.BRUME);
        waitText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams textParams = Ui.margins(Ui.fill(), this, 18, 0);
        wait.addView(waitText, textParams);
        waiting = wait;
        body.addView(wait, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        results = new ScrollView(this);
        LinearLayout content = Ui.column(this);
        int pad = Ui.dp(this, 20);
        content.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 32));
        list = Ui.column(this);
        content.addView(list, Ui.fill());
        status = Ui.mono(this, "", 12, Ui.BRUME);
        content.addView(status, Ui.margins(Ui.fill(), this, 10, 14));
        results.addView(content);
        body.addView(results, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        page.addView(body, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        backdrop = new HexBackdrop(this);
        backdrop.follow(page, loader);
        setPage(page);
        // Lancé depuis la page de la commande : la liste est déjà là, pas de chargeur
        Command ready = Screens.ready("network_devices", agent.id);
        if (ready != null && !ready.isFailed() && ready.result instanceof JSONObject) {
            waiting.setVisibility(View.GONE);
            results.setVisibility(View.VISIBLE);
            show((JSONObject) ready.result, ready.took());
        } else {
            scan();
        }
    }

    private void scan() {
        if (busy) return;
        busy = true;
        results.setVisibility(View.GONE);
        waiting.setVisibility(View.VISIBLE);
        loader.invalidate();
        waitText.setTextColor(Ui.BRUME);
        waitText.setText("> asking " + agent.name + " who is around");
        subtitle.setText("SEEN FROM " + agent.name.toUpperCase(Locale.ROOT));
        Sfx.send(this);
        final long at = System.currentTimeMillis();
        Runner.run(this, agent.id, "network_devices", null, (Command command, ApiException error) -> {
            busy = false;
            if (error != null && handleRevoked(error)) return;
            waiting.setVisibility(View.GONE);
            results.setVisibility(View.VISIBLE);
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                Sfx.success(this);
                show((JSONObject) command.result, System.currentTimeMillis() - at);
            } else {
                Sfx.failure(this);
                list.removeAllViews();
                String why = command != null ? command.errorCode + " · " + command.errorMessage : error != null ? error.getMessage() : "no answer";
                status.setTextColor(Ui.ALERTE_TEXTE);
                status.setText("> scan failed\n> " + why);
            }
        });
    }

    private void show(JSONObject result, long took) {
        JSONArray devices = result.optJSONArray("devices");
        list.removeAllViews();
        int count = devices == null ? 0 : devices.length();
        for (int i = 0; i < count; i++) {
            JSONObject d = devices.optJSONObject(i);
            if (d == null) continue;
            String name = d.isNull("name") ? null : d.optString("name", null);
            String vendor = d.isNull("vendor") ? null : d.optString("vendor", null);
            list.addView(row(name == null || name.isEmpty() ? "unknown" : name, d.optString("ip"), vendor, d.optBoolean("self", false)), Ui.fill());
        }
        subtitle.setText(String.format(Locale.ROOT, "%s · %d DEVICE%s · %s", result.optString("subnet", "?"), count, count == 1 ? "" : "S", Format.duration(took)).toUpperCase(Locale.ROOT));
        status.setTextColor(Ui.BRUME);
        status.setText(count == 0 ? "> nobody answered" : result.optBoolean("partial", false) ? "> time is up: some devices may be missing" : "");
        Ui.gone(status, status.getText().length() == 0);
    }

    private LinearLayout row(String name, String ip, String vendor, boolean self) {
        LinearLayout row = Ui.column(this);
        row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        LinearLayout line = Ui.row(this);
        TextView title = Ui.text(this, name + (self ? "  · this PC" : ""), 16, Ui.CRAIE);
        title.setTypeface(Ui.bold(this));
        line.addView(title, Ui.weight(1));
        TextView address = Ui.mono(this, ip, 14, Ui.CRAIE);
        address.setGravity(Gravity.END);
        line.addView(address, Ui.wrap());
        row.addView(line, Ui.fill());
        row.addView(Ui.mono(this, vendor == null ? "unknown maker" : vendor, 11, Ui.BRUME), Ui.fill());
        // Trait fin entre les lignes
        LinearLayout wrap = Ui.column(this);
        wrap.addView(row, Ui.fill());
        View rule = new View(this);
        rule.setBackgroundColor(Ui.ACIER);
        wrap.addView(rule, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
        return wrap;
    }
}
