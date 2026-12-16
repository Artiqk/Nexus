package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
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
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Tile;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Un PC : sa fiche (inversée, comme tout ce qui est sélectionné), toutes les commandes du
 * catalogue rangées par catégorie, et les dernières commandes envoyées depuis ce téléphone.
 */
public class AgentActivity extends NexusActivity {

    public static final String EXTRA_ID = "agent_id";
    private static final long REFRESH = 3000;
    private static final int COLUMNS = 4;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;
    private final Map<String, Tile> tiles = new LinkedHashMap<>();
    private String agentId;
    private Agent agent;
    private GlitchTextView name;
    private TextView status;
    private TextView latency;
    private TableLayout facts;
    private LinearLayout recent;
    private boolean resumed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        agentId = getIntent().getStringExtra(EXTRA_ID);
        agent = agentId == null ? null : Session.agent(agentId);
        if (!Session.open(this) || Session.catalogue() == null || agent == null) {
            Intent intent = new Intent(this, BootActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }

        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.GRAPHITE);

        // En-tête : retour et nom du PC
        LinearLayout top = Ui.row(this);
        top.setBackgroundColor(Ui.NOIR);
        top.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 8));
        FrameLayout back = new FrameLayout(this);
        ImageView arrow = Pixels.icon(this, "arrow", 24);
        arrow.setRotation(90); // la flèche des icônes pointe vers le bas
        back.addView(arrow, new FrameLayout.LayoutParams(arrow.getLayoutParams().width, arrow.getLayoutParams().height, Gravity.CENTER));
        back.setBackground(CoinDrawable.pressable(0, Ui.ACIER, Ui.dp(this, 3)));
        back.setContentDescription("Back");
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        name = new GlitchTextView(this);
        name.setTypeface(Ui.pixel(this));
        name.setTextSize(36);
        name.setTextColor(Ui.CRAIE);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setIncludeFontPadding(false);
        LinearLayout.LayoutParams nameParams = Ui.weight(1);
        nameParams.leftMargin = Ui.dp(this, 8);
        top.addView(name, nameParams);
        page.addView(top, Ui.fill());

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = Ui.column(this);
        int pad = Ui.dp(this, 16);
        content.setPadding(pad, pad, pad, Ui.dp(this, 32));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        content.addView(profile(), Ui.fill());

        content.addView(Ui.title(this, "Commands", 28, Ui.CRAIE), Ui.margins(Ui.fill(), this, 24, 6));
        content.addView(commands(), Ui.fill());

        content.addView(Ui.title(this, "Recent from this phone", 28, Ui.CRAIE), Ui.margins(Ui.fill(), this, 24, 8));
        recent = Ui.column(this);
        recent.setBackground(new CoinDrawable(Ui.NOIR, Ui.dp(this, 3)));
        recent.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        recent.addView(Ui.mono(this, "  loading…", 13, Ui.BRUME));
        content.addView(recent, Ui.fill());

        setPage(page);
        show(agent);
        if (state == null) Profiler.show(this, root, agent);
    }

    /** La fiche du PC : panneau inversé, comme le panneau de sélection du tableau de bord. */
    private View profile() {
        LinearLayout panel = Ui.column(this);
        panel.setBackground(new CoinDrawable(Ui.CRAIE, Ui.dp(this, 4)));
        int pad = Ui.dp(this, 18);
        panel.setPadding(pad, Ui.dp(this, 14), pad, pad);

        LinearLayout line = Ui.row(this);
        line.setGravity(Gravity.BOTTOM);
        status = Ui.text(this, "", 17, Ui.NOIR);
        status.setTypeface(Ui.bold(this));
        line.addView(status, Ui.weight(1));
        latency = Ui.title(this, "", 44, Ui.NOIR);
        line.addView(latency, Ui.wrap());
        panel.addView(line, Ui.fill());

        View rule = new View(this);
        rule.setBackgroundColor(Ui.NOIR);
        panel.addView(rule, Ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)), this, 6, 10));

        facts = new TableLayout(this);
        facts.setColumnShrinkable(1, true);
        panel.addView(facts, Ui.fill());
        return panel;
    }

    /**
     * Les catégories, posées sur une grille de 4 colonnes : chaque groupe prend autant de
     * colonnes que de commandes, et comble le premier trou où il tient.
     */
    private View commands() {
        Catalogue catalogue = Session.catalogue();
        LinearLayout grid = Ui.column(this);
        List<LinearLayout> rows = new ArrayList<>();
        List<Integer> free = new ArrayList<>();

        for (Catalogue.Category category : catalogue.categories) {
            List<Catalogue.Command> list = catalogue.in(category.id);
            if (list.isEmpty()) continue;
            int span = Math.min(COLUMNS, list.size());

            LinearLayout group = Ui.column(this);
            TextView title = Ui.title(this, category.label, 20, Ui.BRUME);
            title.setPadding(Ui.dp(this, 6), 0, 0, Ui.dp(this, 2));
            group.addView(title, Ui.fill());
            LinearLayout line = Ui.row(this);
            line.setGravity(Gravity.TOP);
            for (final Catalogue.Command def : list.subList(0, span)) {
                Tile tile = new Tile(this, def.icon, def.label, Ui.text(this));
                tile.setOnClickListener(v -> pick(def));
                tiles.put(def.id, tile);
                line.addView(tile, Ui.weight(1));
            }
            group.addView(line, Ui.fill());

            int index = -1;
            for (int i = 0; i < rows.size(); i++) if (free.get(i) >= span) { index = i; break; }
            if (index < 0) {
                LinearLayout row = Ui.row(this);
                row.setGravity(Gravity.TOP);
                row.setWeightSum(COLUMNS);
                rows.add(row);
                free.add(COLUMNS);
                grid.addView(row, Ui.margins(Ui.fill(), this, 0, 12));
                index = rows.size() - 1;
            }
            rows.get(index).addView(group, Ui.weight(span));
            free.set(index, free.get(index) - span);
        }
        return grid;
    }

    private void pick(Catalogue.Command def) {
        Tile tile = tiles.get(def.id);
        if (tile != null && !tile.isUsable()) {
            toast(unavailable(def));
            return;
        }
        if (Screens.open(this, agent, def.id)) {
            Prefs.used(this, def.id);
            return;
        }
        sheet().ask(agent, def);
    }

    /** Pourquoi une commande est grisée. null si elle est utilisable. */
    private String unavailable(Catalogue.Command def) {
        if (def.planned) return def.label + " is not available yet.";
        if (!agent.isOnline()) return agent.name + " is offline.";
        if (!agent.commands.contains(def.id)) {
            if ("shell".equals(def.id)) return "Shell is disabled on this PC. It can only be enabled locally, on the PC itself.";
            return agent.name + " does not accept this command.";
        }
        return null;
    }

    private void show(Agent value) {
        agent = value;
        name.setText(agent.name);
        boolean online = agent.isOnline();
        if (!online) {
            status.setText("Offline · seen " + Format.ago(agent.lastSeen));
            status.setTextColor(Ui.ALERTE_SUR_BLANC);
        } else if (agent.activeCommands > 0) {
            status.setText("Busy · " + agent.activeCommands + " running");
            status.setTextColor(Ui.NOIR);
        } else {
            status.setText("Online");
            status.setTextColor(Ui.NOIR);
        }
        latency.setText(online && agent.latencyMs >= 0 ? Format.latency(agent.latencyMs) + " ms" : "");

        facts.removeAllViews();
        fact("Hostname", agent.hostname);
        fact("System", agent.os);
        fact("Agent", agent.version);
        fact("Connected", online && agent.connectedSince > 0 ? "for " + Format.span(System.currentTimeMillis() - agent.connectedSince) : null);
        fact("Device", agent.id);
        fact("Apps", agent.apps.isEmpty() ? null : String.valueOf(agent.apps.size()));

        for (Map.Entry<String, Tile> entry : tiles.entrySet()) {
            Catalogue.Command def = Session.catalogue().commands.get(entry.getKey());
            entry.getValue().setUsable(def != null && unavailable(def) == null);
        }
    }

    private void fact(String key, String value) {
        if (value == null || value.isEmpty()) return;
        TableRow row = new TableRow(this);
        TextView label = Ui.text(this, key, 15, Ui.ENCRE_DOUCE);
        label.setPadding(0, Ui.dp(this, 1), Ui.dp(this, 18), Ui.dp(this, 1));
        TextView text = Ui.text(this, value, 15, Ui.NOIR);
        text.setPadding(0, Ui.dp(this, 1), 0, Ui.dp(this, 1));
        row.addView(label);
        row.addView(text);
        facts.addView(row);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return; // redirigé vers le démarrage dans onCreate
        resumed = true;
        refresh();
        refreshRecent();
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacksAndMessages(null);
        super.onPause();
    }

    private void refresh() {
        handler.removeCallbacks(refresh);
        Session.api().get(this, "/api/v1/agents/" + agentId, new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                Agent fresh = new Agent(body);
                Session.putAgent(fresh);
                show(fresh);
                if (resumed) handler.postDelayed(refresh, REFRESH);
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
                if ("AGENT_NOT_FOUND".equals(error.code)) {
                    toast(agent.name + " was revoked.");
                    finish();
                    return;
                }
                if (resumed) handler.postDelayed(refresh, REFRESH);
            }
        });
    }

    private void refreshRecent() {
        Session.api().get(this, "/api/v1/commands", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                List<Command> mine = new ArrayList<>();
                for (Command command : Command.list(body)) {
                    if (command.agentId.equals(agentId)) mine.add(command);
                    if (mine.size() == 6) break;
                }
                LogLines.fill(AgentActivity.this, recent, mine, false, command -> sheet().show(command));
            }

            @Override
            public void failed(ApiException error) {
                handleRevoked(error);
            }
        });
    }

    @Override
    public void onCommandFinished(Command command) {
        refresh();
        refreshRecent();
    }
}
