package com.nexus.mobile.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.TableLayout;

import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.VerdictHex;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * PORT SCAN : le nombre de ports ouverts dans l'hexagone principal, et dessous une bande par
 * port. Ceux qu'on attaque souvent sont en tête, en rouge. Toucher une bande ouvre sa fiche.
 */
public class PortsActivity extends ResultPage {

    /** Les noms usuels des ports courants sous Windows. */
    private static final Map<Integer, String> KNOWN = new HashMap<>();
    /** Le même en un mot, à droite de la bande. */
    private static final Map<Integer, String> SHORT = new HashMap<>();
    /** Ceux qu'on attaque souvent : à ne pas laisser ouverts sans raison. */
    private static final List<Integer> EXPOSED = new ArrayList<>();

    static {
        name(21, "FTP", "FTP");
        name(22, "SSH", "SSH");
        name(23, "TELNET", "Telnet");
        name(53, "DNS", "DNS");
        name(80, "HTTP", "Web (HTTP)");
        name(135, "RPC", "Windows RPC");
        name(137, "NETBIOS", "NetBIOS names");
        name(138, "NETBIOS", "NetBIOS datagrams");
        name(139, "NETBIOS", "NetBIOS sessions");
        name(443, "HTTPS", "Web (HTTPS)");
        name(445, "SMB", "File sharing (SMB)");
        name(1900, "SSDP", "Device discovery (SSDP)");
        name(3389, "RDP", "Remote Desktop");
        name(5353, "MDNS", "Local names (mDNS)");
        name(5357, "WSD", "Network discovery (WSD)");
        name(5900, "VNC", "Screen sharing (VNC)");
        name(7680, "UPDATE", "Windows Update sharing");
        name(8080, "HTTP", "Web (alternate)");
        for (int port : new int[]{21, 23, 135, 139, 445, 3389, 5900}) EXPOSED.add(port);
    }

    private final List<JSONObject> ports = new ArrayList<>();
    private JSONObject chosen;
    private ResultBlock block;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (body != null) ((View) body.getParent()).setBackground(new HexBackdrop(this));
    }

    @Override
    String cmdId() {
        return CommandIds.PORT_SCAN;
    }

    @Override
    void show(JSONObject result) {
        ports.clear();
        JSONArray open = result.optJSONArray("open");
        for (int i = 0; open != null && i < open.length(); i++) if (open.optJSONObject(i) != null) ports.add(open.optJSONObject(i));
        int all = ports.size();
        header.setInfo(Format.duration(took), false);
        int risky = 0;
        for (JSONObject port : ports) if (exposed(port)) risky++;
        // Ceux qu'on attaque souvent d'abord ; le reste garde l'ordre des numéros
        ports.sort((a, b) -> Boolean.compare(exposed(b), exposed(a)));
        VerdictHex verdict = new VerdictHex(this, Ui.pixel(this), Ui.mono(this));
        verdict.show(all, all == 1 ? "PORT OPEN" : "PORTS OPEN", risky == 0 ? "" : risky + " often attacked", all == 0 ? 0 : (float) risky / all);
        block = new ResultBlock(this);
        body.addView(new ResultBody(this, verdict, block, VerdictHex.REACH_DP, 0));
        draw();
    }

    private void draw() {
        block.clear();
        if (ports.isEmpty()) block.note("> no open port", false);
        for (int i = 0; i < ports.size(); i++) {
            JSONObject port = ports.get(i);
            int number = port.optInt("port");
            boolean risky = exposed(port);
            if (i > 0 && !risky && exposed(ports.get(i - 1))) block.gap();
            block.strip(block.key(String.valueOf(number), risky), program(port), SHORT.getOrDefault(number, ""), TextSize.LEGEND,
                    risky ? Palette.ALERTE_TEXTE : Palette.BRUME, port == chosen, () -> {
                        chosen = chosen == port ? null : port;
                        draw();
                    });
            if (port != chosen) continue;
            TableLayout facts = block.facts(risky ? Palette.ALERTE : Palette.CRAIE);
            Blocks.fact(facts, "PROTOCOL", port.optString("protocol").toUpperCase(Locale.ROOT), false);
            Blocks.fact(facts, "KNOWN AS", KNOWN.getOrDefault(number, "not a common port"), false);
            if (risky) Blocks.fact(facts, "NOTE", "commonly attacked · keep it closed if unused", true);
        }
    }

    private static void name(int port, String shortName, String knownAs) {
        SHORT.put(port, shortName);
        KNOWN.put(port, knownAs);
    }

    private static boolean exposed(JSONObject port) {
        return EXPOSED.contains(port.optInt("port"));
    }

    private static String program(JSONObject port) {
        String name = port.isNull("process") ? "" : port.optString("process", "");
        return name.isEmpty() ? "unknown" : name;
    }
}
