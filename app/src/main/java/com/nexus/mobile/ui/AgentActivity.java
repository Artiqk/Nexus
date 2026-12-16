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
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexMenuView;
import com.nexus.mobile.widget.Pixels;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Affichage avancé d'un PC : sa fiche (inversée, comme tout ce qui est sélectionné), toutes
 * les commandes du catalogue dans le menu en hexagones (favoris en tête, celles que ce PC
 * refuse en grisé), et les dernières commandes envoyées depuis ce téléphone.
 */
public class AgentActivity extends NexusActivity {

    public static final String EXTRA_ID = "agent_id";
    private static final long REFRESH = 3000;
    private static final int FAVOURITES = 4;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;
    /** Les commandes du menu, dans son ordre. */
    private final List<Catalogue.Command> menuItems = new ArrayList<>();
    private HexMenuView menu;
    /** Ce que montre le menu : on ne le refait que si cela change. */
    private String menuShown;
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
        page.setBackground(new HexBackdrop(this));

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
        FrameLayout simple = new FrameLayout(this);
        ImageView simpleIcon = Pixels.icon(this, "computer", 24);
        simple.addView(simpleIcon, new FrameLayout.LayoutParams(simpleIcon.getLayoutParams().width, simpleIcon.getLayoutParams().height, Gravity.CENTER));
        simple.setBackground(CoinDrawable.pressable(0, Ui.ACIER, Ui.dp(this, 3)));
        simple.setContentDescription("Simple display");
        simple.setOnClickListener(v -> toSimple());
        top.addView(simple, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        page.addView(top, Ui.fill());

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = Ui.column(this);
        int pad = Ui.dp(this, 16);
        content.setPadding(pad, pad, pad, Ui.dp(this, 32));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        content.addView(profile(), Ui.fill());

        content.addView(Ui.title(this, "Commands", 28, Ui.CRAIE), Ui.margins(Ui.fill(), this, 24, 6));
        menu = new HexMenuView(this, Ui.pixel(this), Ui.mono(this));
        menu.setFooter(false);
        menu.setListener(i -> pick(menuItems.get(i)));
        content.addView(menu, Ui.fill());

        content.addView(Ui.title(this, "Recent from this phone", 28, Ui.CRAIE), Ui.margins(Ui.fill(), this, 24, 8));
        recent = Ui.column(this);
        recent.setBackground(new CoinDrawable(Ui.NOIR, Ui.dp(this, 3)));
        recent.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        recent.addView(Ui.mono(this, "  loading…", 13, Ui.BRUME));
        content.addView(recent, Ui.fill());

        setPage(page);
        show(agent);
    }

    /** Passe à l'affichage simple du même PC, et s'en souvient. */
    private void toSimple() {
        Session.setSimpleDisplay(this, true);
        startActivity(new Intent(this, SimpleActivity.class).putExtra(SimpleActivity.EXTRA_ID, agentId));
        overridePendingTransition(0, 0);
        finish();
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

    /** Les commandes du catalogue : les favoris d'abord, puis l'ordre du catalogue. */
    private void buildMenu() {
        Catalogue catalogue = Session.catalogue();
        List<Catalogue.Command> all = new ArrayList<>();
        for (Catalogue.Category category : catalogue.categories) all.addAll(catalogue.in(category.id));
        List<Catalogue.Command> favourites = new ArrayList<>();
        for (String key : Prefs.favourites(this, FAVOURITES + 4)) {
            if (favourites.size() == FAVOURITES) break;
            // Les applications (app:…) sont toutes derrière « Launch app » ici
            String id = key.startsWith("app:") ? "launch_app" : key;
            for (Catalogue.Command def : all) if (def.id.equals(id) && !favourites.contains(def)) favourites.add(def);
        }
        menuItems.clear();
        menuItems.addAll(favourites);
        for (Catalogue.Command def : all) if (!favourites.contains(def)) menuItems.add(def);
        List<HexMenuView.Entry> entries = new ArrayList<>();
        StringBuilder shown = new StringBuilder();
        for (int i = 0; i < menuItems.size(); i++) {
            Catalogue.Command def = menuItems.get(i);
            boolean usable = unavailable(def) == null;
            entries.add(new HexMenuView.Entry(def.label, def.icon, i, i < favourites.size(), usable));
            shown.append(def.id).append(usable ? '+' : '-').append(i < favourites.size() ? '*' : ' ');
        }
        if (shown.toString().equals(menuShown)) return;
        menuShown = shown.toString();
        int page = menu.page();
        menu.set(entries, -1);
        menu.showPage(page);
    }

    private void pick(Catalogue.Command def) {
        String why = unavailable(def);
        if (why != null) {
            toast(why);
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

        buildMenu();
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
