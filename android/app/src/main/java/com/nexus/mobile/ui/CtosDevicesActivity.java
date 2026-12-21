package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.NetworkMapView;
import com.nexus.mobile.widget.Palette;

import java.util.ArrayList;
import java.util.List;

/**
 * NET, après l'intrusion : les appareils du domaine sur une carte faite comme celle des
 * agents, le routeur au centre. Toucher un appareil ouvre son menu. Retour : la page NET.
 */
public class CtosDevicesActivity extends CtosBase {

    private static final int SIDE_DP = 20;
    private NetworkMapView map;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Ctos.devices == null) {
            // Processus recréé par Android : la liste est perdue, on repart de NET
            finish();
            return;
        }
        FrameLayout page = new FrameLayout(this);
        page.setBackground(new HexBackdrop(this));
        LinearLayout column = Ui.column(this);
        int hosts = Ctos.devices.size() + 1;
        LinearLayout top = CtosPage.header(this, Ctos.breached, "breached · " + hosts + " hosts");
        ((TextView) top.getChildAt(1)).setText(hosts + "/" + hosts + " up");
        column.addView(top, Ui.fill());
        TextView tag = CtosPage.tag(this);
        tag.setText(Tags.of("Devices"));
        int side = Ui.dp(this, SIDE_DP);
        column.addView(tag, CtosPage.sided(Ui.margins(Ui.fill(), this, 4, 0), side));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        map = new NetworkMapView(this, Ui.pixel(this), Ui.mono(this));
        map.setListener(new NetworkMapView.Listener() {
            @Override
            public void onCentre() {
                open(-1);
            }

            @Override
            public void onNode(int index) {
                open(index);
            }
        });
        scroll.addView(map, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        column.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        column.addView(CtosDeviceActivity.zoneRow(this), Ui.fill());
        page.addView(column);
        setPage(page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        // L'appareil ouvert en dernier reste en cyan
        List<NetworkMapView.Node> nodes = new ArrayList<>();
        for (int i = 0; i < Ctos.devices.size(); i++) nodes.add(node(Ctos.devices.get(i), i == Ctos.opened));
        map.setNodes(node(Ctos.router, Ctos.opened == -2), nodes);
        map.setContentDescription(Ctos.devices.size() + 1 + " devices of " + Ctos.breached + ", tap one to open it");
    }

    private static NetworkMapView.Node node(Ctos.Device d, boolean opened) {
        NetworkMapView.Node n = new NetworkMapView.Node(d.icon, d.name, d.ip, opened ? Palette.CYAN : Palette.BRUME);
        if (opened) n.edge = Palette.CYAN;
        return n;
    }

    /** index : l'appareil, -1 le routeur. */
    private void open(int index) {
        Sfx.select(this);
        Ctos.opened = index == -1 ? -2 : index;
        startActivity(new Intent(this, CtosDeviceActivity.class).putExtra(CtosDeviceActivity.EXTRA_INDEX, index));
    }
}
