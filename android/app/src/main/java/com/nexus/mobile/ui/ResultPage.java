package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.Palette;

import org.json.JSONObject;


/**
 * Le socle des pages de résultat simples (PORT SCAN, TRACEROUTE, SCREENS) : en-tête avec la
 * croix de sortie, une liste qui défile, une fiche fixe en dessous, et le résultat déjà reçu
 * sur la page de la commande. Sans résultat, la page relance la commande si elle le peut.
 */
abstract class ResultPage extends NexusActivity {

    static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;

    private static final float PAD_X_DP = 20;
    private static final float PAD_BOTTOM_DP = 16;
    private static final float STATUS_TOP_DP = 12;
    private static final float BLOCK_PAD_DP = 10;
    private static final float BLOCK_MARGIN_DP = 8;
    private static final float BLOCK_BOTTOM_DP = 16;
    private static final float ROW_PAD_X_DP = 8;
    private static final float ROW_PAD_Y_DP = 9;

    protected Agent agent;
    protected AgentLine header;
    /** Le contenu qui défile. */
    protected LinearLayout content;
    /** Entre l'étiquette et la fiche : la liste et la barre-minuteur. SMAP y pose sa propre page. */
    protected FrameLayout body;
    /** La fiche de la ligne choisie, hors de la liste. */
    protected LinearLayout details;
    /** Sous la fiche, pour un bouton (SHOT). */
    protected LinearLayout bottom;
    /** La durée de la commande, en ms ; à lire dans show. */
    protected long took;
    private TextView status;
    private LoadBar loading;

    /** La commande dont c'est la page. */
    abstract String cmdId();

    /** Affiche le résultat reçu. */
    abstract void show(JSONObject result);

    /** Vrai si la page peut relancer la commande seule (sans paramètre à demander). */
    boolean canRunAlone() {
        return true;
    }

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
        header = Chrome.header(this, agent);
        page.addView(header, Ui.fill());
        Chrome.addPath(this, page, cmdId());

        int pad = Ui.dp(this, PAD_X_DP);
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = Ui.column(this);
        box.setPadding(pad, 0, pad, Ui.dp(this, PAD_BOTTOM_DP));
        content = Ui.column(this);
        box.addView(content, Ui.fill());
        status = Ui.mono(this, "", TextSize.CAPTION, Palette.BRUME);
        box.addView(status, Ui.margins(Ui.fill(), this, STATUS_TOP_DP, 0));
        scroll.addView(box);
        // La barre-minuteur se pose là où viendra la liste
        body = new FrameLayout(this);
        body.addView(scroll, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        loading = new LoadBar(this, false);
        FrameLayout.LayoutParams bar = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        bar.setMargins(pad, 0, pad, 0);
        body.addView(loading.view(), bar);
        page.addView(body, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        details = Blocks.frame(this, Ui.dp(this, BLOCK_PAD_DP));
        Ui.gone(details, true);
        LinearLayout.LayoutParams block = Ui.fill();
        block.setMargins(pad, Ui.dp(this, BLOCK_MARGIN_DP), pad, Ui.dp(this, BLOCK_BOTTOM_DP));
        page.addView(details, block);
        bottom = Ui.column(this);
        page.addView(bottom, Ui.fill());
        setPage(page);

        Command ready = Screens.ready(cmdId(), agent.id);
        if (ready != null && !ready.isFailed() && ready.result instanceof JSONObject) {
            took = ready.took();
            show((JSONObject) ready.result);
        } else if (canRunAlone()) load();
        else say("> run it from its command page", false);
    }

    protected void load() {
        loading.start(cmdId(), agent.name);
        final long at = System.currentTimeMillis();
        Runner.run(this, agent.id, cmdId(), null, (Command command, ApiException error) -> {
            loading.stop();
            if (error != null && handleRevoked(error)) return;
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                say("", false);
                took = System.currentTimeMillis() - at;
                show((JSONObject) command.result);
            } else {
                Sfx.failure(this);
                say("> failed · " + Runner.why(command, error), true);
            }
        });
    }

    protected void say(String text, boolean alert) {
        status.setText(text);
        status.setTextColor(alert ? Palette.ALERTE_TEXTE : Palette.BRUME);
        Ui.gone(status, text.isEmpty());
    }

    /** Une fiche neuve dans le bloc fixe ; facts à remplir avec Blocks.fact. */
    protected android.widget.TableLayout openDetails() {
        details.removeAllViews();
        Blocks.addSlashesTight(details);
        android.widget.TableLayout facts = Blocks.facts(this);
        details.addView(facts, Ui.fill());
        Ui.gone(details, false);
        return facts;
    }

    /** L'en-tête d'un tableau : libellés gris, mêmes poids que les lignes. */
    protected void addHead(String[] labels, float[] weights) {
        LinearLayout line = cells(labels, weights, Palette.BRUME, TextSize.LEGEND);
        content.addView(line, Ui.fill());
        content.addView(Blocks.rule(this), Blocks.ruleParams(this));
    }

    /**
     * Une ligne de tableau ; chosen l'inverse (blanc). colors donne la couleur de chaque
     * cellule hors sélection (null : blanc partout). onTap null : ligne inerte.
     */
    protected LinearLayout addRow(String[] values, float[] weights, int[] colors, boolean chosen, Runnable onTap) {
        LinearLayout line = cells(values, weights, Palette.CRAIE, TextSize.SMALL);
        for (int i = 0; i < line.getChildCount(); i++) {
            int ink = chosen ? Palette.NOIR : colors == null ? Palette.CRAIE : colors[i];
            ((TextView) line.getChildAt(i)).setTextColor(ink);
        }
        if (chosen) line.setBackgroundColor(Palette.CRAIE);
        if (onTap != null) line.setOnClickListener(v -> {
            Sfx.select(this);
            onTap.run();
        });
        content.addView(line, Ui.fill());
        content.addView(Blocks.rule(this), Blocks.ruleParams(this));
        return line;
    }

    private LinearLayout cells(String[] values, float[] weights, int ink, float size) {
        LinearLayout line = Ui.row(this);
        int padX = Ui.dp(this, ROW_PAD_X_DP);
        int padY = Ui.dp(this, ROW_PAD_Y_DP);
        line.setPadding(padX, padY, padX, padY);
        for (int i = 0; i < values.length; i++) {
            TextView cell = Ui.mono(this, values[i], size, ink);
            cell.setSingleLine(true);
            cell.setEllipsize(android.text.TextUtils.TruncateAt.END);
            line.addView(cell, Ui.weight(weights[i]));
        }
        return line;
    }
}
