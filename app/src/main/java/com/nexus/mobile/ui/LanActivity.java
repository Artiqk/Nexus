package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.LanMapView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Carte du réseau domestique, vue depuis un PC : network_devices liste les appareils de son
 * sous-réseau privé (requêtes ARP, aucun port sondé). La box au centre, les appareils
 * autour, puis la liste détaillée : nom, IP, MAC, fabricant.
 */
public class LanActivity extends NexusActivity {

    public static final String EXTRA_ID = "agent_id";

    private Agent agent;
    private LanMapView map;
    private TextView status;
    private LinearLayout list;
    private TextView again;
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
        page.addView(HudActivity.header(this, "Home network", "SEEN FROM " + agent.name.toUpperCase(Locale.ROOT)), Ui.fill());
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = Ui.column(this);
        int pad = Ui.dp(this, 16);
        content.setPadding(pad, 0, pad, Ui.dp(this, 32));
        map = new LanMapView(this, Ui.mono(this));
        content.addView(map, Ui.fill());
        status = Ui.mono(this, "", 12, Ui.BRUME);
        content.addView(status, Ui.margins(Ui.fill(), this, 4, 8));
        again = Ui.button(this, "Scan again", Ui.Kind.PRIMARY);
        again.setOnClickListener(v -> scan());
        content.addView(again, Ui.margins(Ui.wrap(), this, 0, 16));
        list = Ui.column(this);
        list.setBackground(new CoinDrawable(Ui.GRAPHITE, Ui.dp(this, 3)));
        list.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        content.addView(list, Ui.fill());
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setPage(page);
        scan();
    }

    private void scan() {
        if (busy) return;
        busy = true;
        again.setEnabled(false);
        again.setAlpha(0.4f);
        map.scanning(true);
        status.setTextColor(Ui.BRUME);
        status.setText("> asking " + agent.name + " who is around…");
        Sfx.send(this);
        final long at = System.currentTimeMillis();
        Runner.run(this, agent.id, "network_devices", null, (Command command, ApiException error) -> {
            busy = false;
            again.setEnabled(true);
            again.setAlpha(1f);
            map.scanning(false);
            if (error != null && handleRevoked(error)) return;
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                Sfx.success(this);
                show((JSONObject) command.result, System.currentTimeMillis() - at);
            } else {
                Sfx.failure(this);
                status.setTextColor(Ui.ALERTE_TEXTE);
                status.setText("> " + (command != null ? command.errorMessage : error != null ? error.getMessage() : "no answer"));
            }
        });
    }

    private void show(JSONObject result, long took) {
        JSONArray devices = result.optJSONArray("devices");
        LanMapView.Node router = null;
        List<LanMapView.Node> nodes = new ArrayList<>();
        list.removeAllViews();
        int count = devices == null ? 0 : devices.length();
        for (int i = 0; i < count; i++) {
            JSONObject d = devices.optJSONObject(i);
            if (d == null) continue;
            String ip = d.optString("ip");
            String name = d.isNull("name") ? null : d.optString("name", null);
            String vendor = d.isNull("vendor") ? null : d.optString("vendor", null);
            boolean self = d.optBoolean("self", false);
            boolean gateway = ip.endsWith(".1") || ip.endsWith(".254") || (name != null && name.toLowerCase(Locale.ROOT).matches(".*(router|box|gateway|livebox|freebox|fritz).*"));
            String icon = self ? "computer" : gateway && router == null ? "router" : iconFor(name, vendor);
            String shortName = name == null ? ip : name.split("\\.")[0];
            LanMapView.Node node = new LanMapView.Node(icon, shortName, self);
            if (gateway && router == null) router = node;
            else nodes.add(node);
            list.addView(row(name == null ? "unknown" : name, ip, d.optString("mac"), vendor, self), Ui.fill());
        }
        if (router == null) router = new LanMapView.Node("router", result.optString("subnet", "network"), false);
        map.set(router, nodes);
        status.setTextColor(Ui.BRUME);
        status.setText(String.format(Locale.ROOT, "> %s · %d device%s · %s", result.optString("subnet", "?"), count, count == 1 ? "" : "s", Format.duration(took)));
    }

    /** Une icône devinée d'après le nom et le fabricant : rien de sûr, juste un indice. */
    private static String iconFor(String name, String vendor) {
        String text = ((name == null ? "" : name) + " " + (vendor == null ? "" : vendor)).toLowerCase(Locale.ROOT);
        if (text.matches(".*(iphone|android|pixel|galaxy|phone|private address).*")) return "phone";
        if (text.matches(".*(raspberry|nas|synology|server|qnap).*")) return "server";
        if (text.matches(".*(desktop|laptop|pc|macbook|imac|micro-star|dell|lenovo|asus|hp).*")) return "computer";
        if (text.matches(".*(tv|chromecast|roku|sonos|nest|echo|speaker).*")) return "live_desktop";
        return "discovery";
    }

    private LinearLayout row(String name, String ip, String mac, String vendor, boolean self) {
        LinearLayout row = Ui.column(this);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        LinearLayout line = Ui.row(this);
        TextView title = Ui.text(this, name + (self ? "  · this PC" : ""), 15, self ? Ui.CRAIE : Ui.CRAIE);
        title.setTypeface(Ui.bold(this));
        line.addView(title, Ui.weight(1));
        TextView address = Ui.mono(this, ip, 13, Ui.CRAIE);
        address.setGravity(Gravity.END);
        line.addView(address, Ui.wrap());
        row.addView(line, Ui.fill());
        row.addView(Ui.mono(this, mac + "  " + (vendor == null ? "unknown maker" : vendor), 11, Ui.BRUME), Ui.fill());
        return row;
    }
}
