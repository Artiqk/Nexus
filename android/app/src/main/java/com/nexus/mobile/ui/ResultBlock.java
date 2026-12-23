package com.nexus.mobile.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TextView;

import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;

/**
 * La liste d'un résultat (SMAP, DISCOVER), dans le cadre du SHELL : une bande par ligne, avec une
 * étiquette pleine à gauche. La fiche de la bande choisie s'ouvre juste dessous.
 */
final class ResultBlock extends ScrollView {

    private static final float PAD_DP = 12;
    private static final float STRIP_DP = 36;
    /** Le mot et le nombre grandissent avec le réglage de taille du texte : la bande aussi. */
    private static final float STRIP_SP = 28;
    private static final float GAP_DP = 6;
    private static final float KEY_DP = 72;
    private static final float KEY_SP = 24;
    private static final float ICON_KEY_DP = 40;
    private static final float ICON_DP = 24;
    private static final float TEXT_LEFT_DP = 10;
    private static final float SIDE_GAP_DP = 6;
    private static final float FACT_BAR_DP = 3;

    private final LinearLayout rows;

    ResultBlock(Context context) {
        super(context);
        setBackground(Blocks.veil(context));
        rows = Ui.column(context);
        int pad = Ui.dp(context, PAD_DP);
        rows.setPadding(pad, pad, pad, pad - Ui.dp(context, GAP_DP));
        addView(rows);
    }

    void clear() {
        rows.removeAllViews();
    }

    /** Un peu d'air entre deux groupes de bandes. */
    void gap() {
        rows.addView(new View(getContext()), new LinearLayout.LayoutParams(0, Ui.dp(getContext(), GAP_DP)));
    }

    /** « > network too big to scan whole » */
    void note(String text, boolean alert) {
        rows.addView(Ui.mono(getContext(), text, TextSize.LEGEND, alert ? Palette.ALERTE_TEXTE : Palette.BRUME), Ui.margins(Ui.fill(), getContext(), 0, GAP_DP));
    }

    /** L'étiquette d'un port : le nombre, noir sur blanc, ou blanc sur rouge. */
    TextView key(String text, boolean red) {
        TextView key = Ui.title(getContext(), text, KEY_SP, red ? Palette.CRAIE : Palette.NOIR);
        key.setGravity(Gravity.CENTER);
        key.setBackgroundColor(red ? Palette.ALERTE : Palette.CRAIE);
        key.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(getContext(), KEY_DP), LinearLayout.LayoutParams.MATCH_PARENT));
        return key;
    }

    /** L'étiquette d'un appareil : son icône, noire sur blanc ; ce PC à l'inverse, bord cyan. */
    ImageView key(String icon, String said, boolean self) {
        ImageView key = Pixels.icon(getContext(), icon, ICON_DP);
        int width = Ui.dp(getContext(), ICON_KEY_DP);
        int inset = (width - key.getLayoutParams().width) / 2;
        key.setPadding(inset, 0, inset, 0);
        key.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (self) {
            key.setBackground(Blocks.edged(getContext(), Palette.CYAN));
        } else {
            key.setBackgroundColor(Palette.CRAIE);
            key.setColorFilter(Pixels.ON_LIGHT);
        }
        key.setContentDescription(said);
        key.setLayoutParams(new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.MATCH_PARENT));
        return key;
    }

    /** Une bande : l'étiquette, le texte, et à droite une mention. */
    View strip(View key, String text, String side, float sideSize, int sideInk, boolean chosen, Runnable onTap) {
        Context c = getContext();
        LinearLayout strip = Ui.row(c);
        strip.addView(key);
        LinearLayout right = Ui.column(c);
        LinearLayout line = Ui.row(c);
        TextView main = Ui.oneLine(Ui.mono(c, text, TextSize.SMALL, Palette.CRAIE));
        line.addView(main, Ui.weight(1));
        TextView note = Ui.mono(c, side, sideSize, sideInk);
        note.setSingleLine(true);
        LinearLayout.LayoutParams noteParams = Ui.wrap();
        noteParams.leftMargin = Ui.dp(c, SIDE_GAP_DP);
        line.addView(note, noteParams);
        line.setPadding(Ui.dp(c, TEXT_LEFT_DP), 0, Ui.dp(c, SIDE_GAP_DP), 0);
        if (chosen) line.setBackgroundColor(Palette.ACIER);
        right.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        right.addView(Blocks.rule(c), Blocks.ruleParams(c));
        strip.addView(right, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        strip.setOnClickListener(v -> {
            Sfx.select(c);
            onTap.run();
        });
        int height = Math.max(Ui.dp(c, STRIP_DP), Math.round(Pixels.sp(c, STRIP_SP)));
        rows.addView(strip, Ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height), c, 0, GAP_DP));
        return strip;
    }

    /** La fiche sous la dernière bande, à remplir avec Blocks.fact ; bar est la couleur de son trait. */
    TableLayout facts(int bar) {
        Context c = getContext();
        LinearLayout box = Ui.row(c);
        box.setBackgroundColor(Palette.VOILE);
        View edge = new View(c);
        edge.setBackgroundColor(bar);
        box.addView(edge, new LinearLayout.LayoutParams(Ui.dp(c, FACT_BAR_DP), LinearLayout.LayoutParams.MATCH_PARENT));
        TableLayout facts = Blocks.facts(c);
        facts.setPadding(Ui.dp(c, TEXT_LEFT_DP), 0, Ui.dp(c, TEXT_LEFT_DP), 0);
        box.addView(facts, Ui.weight(1));
        // Collée à sa bande
        rows.addView(box, Ui.margins(Ui.fill(), c, -GAP_DP, GAP_DP));
        return facts;
    }

    /** Fait défiler jusqu'à une bande, une fois la liste en place. */
    void reveal(View strip) {
        post(() -> smoothScrollTo(0, strip.getTop() - Ui.dp(getContext(), PAD_DP)));
    }
}
