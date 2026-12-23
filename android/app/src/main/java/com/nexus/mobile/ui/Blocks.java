package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Scanlines;

/**
 * Les blocs des écrans de résultat (PROFILER, FILES, PROCESSES) : la ligne de « //// » qui
 * ouvre un bloc, son titre, le trait fin, et les fiches clé / valeur.
 */
final class Blocks {

    private static final String SLASHES = "////////////////////";
    private static final float SLASHES_TOP_DP = 18;
    private static final float RULE_DP = 1;
    private static final float RULE_TOP_DP = 2;
    private static final float RULE_BOTTOM_DP = 6;
    private static final float FACT_PAD_DP = 4;
    private static final float KEY_GAP_DP = 18;
    private static final float VEIL_LINE_DP = 4;
    /** Les titres de bloc, plus petits que celui de l'écran. */
    static final float TITLE_SP = 30;

    private Blocks() {
    }

    /** La ligne de « //// » qui ouvre un bloc. */
    static TextView slashes(Context c) {
        TextView slashes = Ui.mono(c, SLASHES, TextSize.LEGEND, Palette.OBLIQUES);
        slashes.setSingleLine(true);
        return slashes;
    }

    /** Un bloc à part, fond noir et cadre fin : la fiche fixe de FILES et PROCESSES. */
    static LinearLayout frame(Context c, int pad) {
        LinearLayout box = Ui.column(c);
        box.setBackground(edged(c, Palette.TRAIT));
        box.setPadding(pad, pad, pad, pad);
        return box;
    }

    /** Un fond noir au bord fin. */
    static Drawable edged(Context c, int color) {
        GradientDrawable border = new GradientDrawable();
        border.setColor(Palette.NOIR);
        border.setStroke(Ui.dp(c, RULE_DP), color);
        return border;
    }

    /** Le cadre du SHELL et des résultats : le fond se voit au travers, sous un voile et des lignes de balayage. */
    static Drawable veil(Context c) {
        GradientDrawable veil = new GradientDrawable();
        veil.setColor(Palette.VOILE_TERMINAL);
        veil.setStroke(Ui.dp(c, RULE_DP), Palette.TRAIT);
        return new LayerDrawable(new Drawable[]{new Scanlines(Ui.dp(c, VEIL_LINE_DP), Ui.dp(c, RULE_DP), Palette.LIGNES_TERMINAL), veil});
    }

    /** Les « //// » en tête d'un bloc encadré, sans la marge du haut. */
    static void addSlashesTight(LinearLayout parent) {
        parent.addView(slashes(parent.getContext()), Ui.fill());
    }

    static void addSlashes(LinearLayout parent) {
        parent.addView(slashes(parent.getContext()), Ui.margins(Ui.fill(), parent.getContext(), SLASHES_TOP_DP, 0));
    }

    /** Un trait fin, gris acier, sur toute la largeur. */
    static View rule(Context c) {
        View rule = new View(c);
        rule.setBackgroundColor(Palette.ACIER);
        return rule;
    }

    static LinearLayout.LayoutParams ruleParams(Context c) {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(c, RULE_DP));
    }

    /** Le haut d'un bloc : la ligne de « //// », le titre, puis un trait. */
    static void section(LinearLayout parent, View title) {
        Context c = parent.getContext();
        addSlashes(parent);
        parent.addView(title, Ui.fill());
        parent.addView(rule(c), Ui.margins(ruleParams(c), c, RULE_TOP_DP, RULE_BOTTOM_DP));
    }

    /** La taille des étiquettes « \\LIVE » des blocs (noir sur blanc, comme le menu). */
    static final float TAG_SP = 20;
    private static final float TAG_TOP_DP = 22;
    private static final float TAG_BOTTOM_DP = 6;

    /**
     * Le haut d'un bloc à la manière du menu : l'étiquette « \\NAME » noir sur blanc sur la
     * moitié gauche, et à droite ce qu'on veut y ajouter (side peut être null).
     */
    static void tagSection(LinearLayout parent, String name, View side) {
        Context c = parent.getContext();
        LinearLayout row = Ui.row(c);
        TextView tag = new TextView(c);
        Tags.style(tag, TAG_SP);
        tag.setText(Tags.of(name));
        row.addView(tag, Ui.weight(1));
        LinearLayout right = Ui.row(c);
        if (side != null) right.addView(side, Ui.wrap());
        row.addView(right, Ui.weight(1));
        parent.addView(row, Ui.margins(Ui.fill(), c, TAG_TOP_DP, TAG_BOTTOM_DP));
    }

    /** Une fiche : des lignes clé (petite, grise) / valeur. */
    static TableLayout facts(Context c) {
        TableLayout table = new TableLayout(c);
        table.setColumnShrinkable(1, true);
        return table;
    }

    /** Une ligne de fiche ; alert met la valeur en rouge. Retourne la valeur, pour la changer. */
    static TextView fact(TableLayout table, String key, String value, boolean alert) {
        Context c = table.getContext();
        TableRow row = new TableRow(c);
        int pad = Ui.dp(c, FACT_PAD_DP);
        TextView k = Ui.mono(c, key, TextSize.LEGEND, Palette.BRUME);
        k.setPadding(0, pad, Ui.dp(c, KEY_GAP_DP), pad);
        TextView v = Ui.mono(c, value, TextSize.SMALL, alert ? Palette.ALERTE_TEXTE : Palette.CRAIE);
        v.setPadding(0, pad, 0, pad);
        row.addView(k);
        row.addView(v);
        table.addView(row);
        return v;
    }

    /** Pareil, sur une seule ligne coupée au début (un chemin : « …\AppData\Spotify »). */
    static void path(TableLayout table, String key, String value) {
        TextView v = fact(table, key, value, false);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.START);
    }
}
