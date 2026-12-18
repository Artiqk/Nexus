package com.nexus.mobile.ui;

import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.Palette;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Le haut de l'onglet SETTINGS : la fiche du PC (nom d'hôte, système, agent…) et les
 * dernières commandes envoyées depuis ce téléphone. Repris de l'ancien affichage ADV.
 */
final class PcInfo {

    private static final float SECTION_TOP_DP = 18;
    private static final float TITLE_BOTTOM_DP = 6;
    private static final float FACT_PAD_DP = 2;
    private static final float KEY_GAP_DP = 18;
    private static final int RECENT_SHOWN = 5;

    private final NexusActivity activity;
    private final LinearLayout view;
    private final TableLayout facts;
    private final LinearLayout recent;
    private String agentId;

    PcInfo(NexusActivity activity) {
        this.activity = activity;
        view = Ui.column(activity);
        view.addView(heading("This PC"), Ui.fill());
        facts = new TableLayout(activity);
        facts.setColumnShrinkable(1, true);
        view.addView(facts, Ui.fill());
        view.addView(heading("Recent from this phone"), Ui.margins(Ui.fill(), activity, SECTION_TOP_DP, 0));
        recent = Ui.column(activity);
        recent.addView(Ui.mono(activity, "  loading…", TextSize.SMALL, Palette.BRUME));
        view.addView(recent, Ui.fill());
    }

    LinearLayout view() {
        return view;
    }

    private TextView heading(String text) {
        TextView title = Ui.text(activity, text.toUpperCase(java.util.Locale.ROOT), TextSize.SMALL, Palette.CRAIE);
        title.setTypeface(Ui.bold(activity));
        title.setPadding(0, 0, 0, Ui.dp(activity, TITLE_BOTTOM_DP));
        return title;
    }

    /** La fiche du PC, refaite à chaque nouvelle version de l'agent reçue. */
    void show(Agent agent) {
        agentId = agent.id;
        boolean online = agent.isOnline();
        facts.removeAllViews();
        fact("Hostname", agent.hostname);
        fact("System", agent.os);
        fact("Agent", agent.version);
        fact("Connected", online && agent.connectedSince > 0 ? "for " + Format.span(System.currentTimeMillis() - agent.connectedSince) : null);
        fact("Device", agent.id);
        fact("Apps", agent.apps.isEmpty() ? null : String.valueOf(agent.apps.size()));
    }

    private void fact(String key, String value) {
        if (TextUtils.isEmpty(value)) return;
        TableRow row = new TableRow(activity);
        int pad = Ui.dp(activity, FACT_PAD_DP);
        TextView label = Ui.text(activity, key, TextSize.BODY, Palette.BRUME);
        label.setPadding(0, pad, Ui.dp(activity, KEY_GAP_DP), pad);
        TextView text = Ui.text(activity, value, TextSize.BODY, Palette.CRAIE);
        text.setPadding(0, pad, 0, pad);
        row.addView(label);
        row.addView(text);
        facts.addView(row);
    }

    /** Les dernières commandes de ce téléphone vers ce PC ; un toucher en montre le détail. */
    void refreshRecent() {
        if (agentId == null) return;
        final String wanted = agentId;
        Session.api().get(activity, "/api/v1/commands", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                if (!wanted.equals(agentId)) return;
                List<Command> mine = new ArrayList<>();
                for (Command command : Command.list(body)) {
                    if (command.agentId.equals(wanted)) mine.add(command);
                    if (mine.size() == RECENT_SHOWN) break;
                }
                LogLines.fill(activity, recent, mine, false, command -> activity.sheet().show(command));
            }

            @Override
            public void failed(ApiException error) {
                activity.handleRevoked(error);
            }
        });
    }
}
