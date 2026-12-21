package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.widget.Hex;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexMenuView;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.RailSwitch;
import com.nexus.mobile.widget.Timing;

import java.util.ArrayList;
import java.util.List;

/**
 * Le menu d'un appareil piraté : son nom, \\domaine\APPAREIL, trois lignes à puces, puis
 * TRANSFER, TRACE et DESTRUCT en cases de menu. Retour : la carte des appareils.
 */
public class CtosDeviceActivity extends CtosBase {

    static final String EXTRA_INDEX = "device";
    static final String[] PROGRAMS = {"TRANSFER", "TRACE", "DESTRUCT"};
    static final String[] ICONS = {"transfer", "traceroute", "warning"};
    private static final int SIDE_DP = 20;
    private static final int FACTS_TOP_DP = 12;
    private static final float FACT_SP = 11;
    private static final float FACT_SPACING = 0.25f;
    private static final int GRID_TOP_DP = 10;
    private static final int BOTTOM_PAD_DP = 6;
    private static final int BOTTOM_ROW_DP = 46;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private HexMenuView grid;

    /** L'appareil index (-1 : le routeur), ou null si la liste est perdue. */
    static Ctos.Device device(int index) {
        if (Ctos.devices == null) return null;
        return index < 0 ? Ctos.router : index < Ctos.devices.size() ? Ctos.devices.get(index) : null;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        final int index = getIntent().getIntExtra(EXTRA_INDEX, -1);
        Ctos.Device device = device(index);
        if (device == null) {
            finish();
            return;
        }
        FrameLayout page = new FrameLayout(this);
        page.setBackground(new HexBackdrop(this));
        LinearLayout column = Ui.column(this);
        int side = Ui.dp(this, SIDE_DP);
        column.addView(CtosPage.header(this, device.name, device.ip + " · " + device.os + " · rooted"), Ui.fill());
        TextView tag = CtosPage.tag(this);
        tag.setText(CtosPage.path(Ctos.breached, device.name));
        column.addView(tag, CtosPage.sided(Ui.margins(Ui.fill(), this, 4, 0), side));
        LinearLayout facts = Ui.column(this);
        facts.setPadding(side, Ui.dp(this, FACTS_TOP_DP), side, 0);
        for (String fact : device.facts) {
            // Capitales espacées ; seul le nom d'utilisateur garde ses minuscules
            TextView line = Ui.mono(this, "▪ " + fact, FACT_SP, Palette.CRAIE);
            line.setLetterSpacing(FACT_SPACING);
            facts.addView(line, Ui.fill());
        }
        column.addView(facts, Ui.fill());

        grid = new HexMenuView(this, Ui.pixel(this), Ui.mono(this));
        List<HexMenuView.Entry> entries = new ArrayList<>();
        for (int i = 0; i < PROGRAMS.length; i++) entries.add(new HexMenuView.Entry(Tags.of(PROGRAMS[i]), ICONS[i], i, true));
        grid.set(java.util.Collections.singletonList(entries), -1);
        grid.setListener(picked -> {
            Sfx.select(this);
            handler.postDelayed(() -> {
                grid.setSelected(-1);
                startActivity(new Intent(this, CtosProgramActivity.class)
                        .putExtra(EXTRA_INDEX, index)
                        .putExtra(CtosProgramActivity.EXTRA_PROGRAM, picked));
            }, Timing.MENU_PICKED_MS);
        });
        LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
        gridParams.topMargin = Ui.dp(this, GRID_TOP_DP);
        column.addView(grid, gridParams);
        column.addView(zoneRow(this), Ui.fill());
        page.addView(column);
        setPage(page);
        // La ligne des cases tombe sur une rangée du pavage, comme le menu des commandes
        final int[] at = new int[2];
        page.getViewTreeObserver().addOnPreDrawListener(() -> {
            if (grid.getWidth() > 0) {
                grid.getLocationInWindow(at);
                float natural = at[1] + grid.firstRowCenterY() - grid.topShift();
                grid.setTopShift(SimpleMenu.rowShift(natural, page.getRootView().getHeight() / 2f, Hex.tile(this)));
            }
            return true;
        });
    }

    /** La rangée du bas des pages NET : le rail ZONE ; CITY rouvre la page CTOS sur la ville. */
    static LinearLayout zoneRow(final NexusActivity activity) {
        int side = Ui.dp(activity, SIDE_DP);
        LinearLayout bottom = Ui.row(activity);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(side, 0, side, Ui.dp(activity, BOTTOM_PAD_DP));
        bottom.setMinimumHeight(Ui.dp(activity, BOTTOM_ROW_DP));
        final RailSwitch rail = CtosPage.zoneRail(activity);
        rail.setListener(city -> {
            if (!city) return;
            // Laisse finir la bascule du rail, puis la ville
            rail.postDelayed(() -> {
                activity.startActivity(new Intent(activity, CtosActivity.class)
                        .putExtra(CtosActivity.EXTRA_CITY, true)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                rail.setRight(false);
            }, Timing.RAIL_SWITCH_MS);
        });
        bottom.addView(rail, Ui.wrap());
        bottom.setVisibility(View.VISIBLE);
        return bottom;
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
