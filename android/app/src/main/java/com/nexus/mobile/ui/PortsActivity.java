package com.nexus.mobile.ui;

import android.widget.TableLayout;

import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.widget.Palette;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * PORT SCAN : les ports ouverts du PC, un par ligne (port, protocole, programme). Les ports
 * qu'on attaque souvent sont en rouge, avec leur nom usuel. Toucher une ligne ouvre sa fiche.
 */
public class PortsActivity extends ResultPage {

    private static final String[] HEAD = {"PORT", "PROTO", "PROGRAM"};
    private static final float[] WEIGHTS = {1.1f, 1, 2.6f};

    /** Les noms usuels des ports courants sous Windows. */
    private static final Map<Integer, String> KNOWN = new HashMap<>();
    /** Ceux qu'on attaque souvent : à ne pas laisser ouverts sans raison. */
    private static final List<Integer> EXPOSED = new ArrayList<>();

    static {
        KNOWN.put(21, "FTP");
        KNOWN.put(22, "SSH");
        KNOWN.put(23, "Telnet");
        KNOWN.put(53, "DNS");
        KNOWN.put(80, "Web (HTTP)");
        KNOWN.put(135, "Windows RPC");
        KNOWN.put(137, "NetBIOS names");
        KNOWN.put(138, "NetBIOS datagrams");
        KNOWN.put(139, "NetBIOS sessions");
        KNOWN.put(443, "Web (HTTPS)");
        KNOWN.put(445, "File sharing (SMB)");
        KNOWN.put(1900, "Device discovery (SSDP)");
        KNOWN.put(3389, "Remote Desktop");
        KNOWN.put(5353, "Local names (mDNS)");
        KNOWN.put(5357, "Network discovery (WSD)");
        KNOWN.put(5900, "Screen sharing (VNC)");
        KNOWN.put(7680, "Windows Update sharing");
        KNOWN.put(8080, "Web (alternate)");
        for (int port : new int[]{21, 23, 135, 139, 445, 3389, 5900}) EXPOSED.add(port);
    }

    private final List<JSONObject> ports = new ArrayList<>();
    private JSONObject chosen;
    private String took = "";

    @Override
    String cmdId() {
        return CommandIds.PORT_SCAN;
    }

    @Override
    String title() {
        return "Port scan";
    }

    @Override
    void show(JSONObject result) {
        ports.clear();
        JSONArray open = result.optJSONArray("open");
        for (int i = 0; open != null && i < open.length(); i++) if (open.optJSONObject(i) != null) ports.add(open.optJSONObject(i));
        subtitle.setText(String.format(Locale.ROOT, "%s · %d OPEN", agent.name, ports.size()).toUpperCase(Locale.ROOT) + took);
        if (ports.isEmpty()) say("> no open port", false);
        draw();
    }

    private void draw() {
        content.removeAllViews();
        addHead(HEAD, WEIGHTS);
        for (final JSONObject port : ports) {
            int number = port.optInt("port");
            boolean exposed = EXPOSED.contains(number);
            int[] colors = {Palette.CRAIE, Palette.CRAIE, exposed ? Palette.ALERTE_TEXTE : Palette.CRAIE};
            String[] values = {String.valueOf(number), port.optString("protocol").toUpperCase(Locale.ROOT), program(port)};
            addRow(values, WEIGHTS, colors, port == chosen, () -> {
                chosen = chosen == port ? null : port;
                draw();
            });
        }
        if (chosen == null) {
            Ui.gone(details, true);
            return;
        }
        int number = chosen.optInt("port");
        TableLayout facts = openDetails();
        Blocks.fact(facts, "PORT", number + " · " + chosen.optString("protocol").toUpperCase(Locale.ROOT), false);
        Blocks.fact(facts, "PROGRAM", program(chosen), false);
        Blocks.fact(facts, "KNOWN AS", KNOWN.containsKey(number) ? KNOWN.get(number) : "not a common port", false);
        if (EXPOSED.contains(number)) Blocks.fact(facts, "NOTE", "commonly attacked · keep it closed if unused", true);
    }

    private static String program(JSONObject port) {
        String name = port.isNull("process") ? "" : port.optString("process", "");
        return name.isEmpty() ? "unknown" : name;
    }
}
