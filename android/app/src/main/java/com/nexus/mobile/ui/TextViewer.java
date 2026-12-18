package com.nexus.mobile.ui;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Limits;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.TextPageView;

import java.util.Locale;

/**
 * Un fichier texte du PC en plein écran, par-dessus la page (FILES · OPEN) : son nom, sa
 * taille et son nombre de lignes, puis le texte numéroté. Lecture seule ; rien n'est gardé
 * sur le téléphone. Retour (ou la croix) ferme.
 */
final class TextViewer {

    private static final float PAD_X_DP = 20;
    private static final float PAD_TOP_DP = 12;
    private static final float PAD_BOTTOM_DP = 8;
    private static final float CLOSE_DP = 24;
    private static final float RULE_DP = 1;

    private final FrameLayout layer;
    private final TextView title;
    private final TextView facts;
    private final TextPageView page;

    TextViewer(NexusActivity activity, FrameLayout parent) {
        layer = new FrameLayout(activity);
        layer.setBackgroundColor(Palette.NOIR);
        layer.setClickable(true);
        LinearLayout column = Ui.column(activity);

        LinearLayout top = Ui.row(activity);
        top.setPadding(Ui.dp(activity, PAD_X_DP), Ui.dp(activity, PAD_TOP_DP), Ui.dp(activity, PAD_X_DP), Ui.dp(activity, PAD_BOTTOM_DP));
        LinearLayout names = Ui.column(activity);
        title = Ui.title(activity, "", TextSize.HEADING, Palette.CRAIE);
        names.addView(title, Ui.fill());
        facts = Ui.mono(activity, "", TextSize.CAPTION, Palette.ALERTE_TEXTE);
        names.addView(facts, Ui.fill());
        top.addView(names, Ui.weight(1));
        ImageView close = Pixels.icon(activity, "cross_circled", CLOSE_DP);
        close.setContentDescription("Close");
        close.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        close.setOnClickListener(v -> close());
        top.addView(close);
        column.addView(top, Ui.fill());
        View rule = new View(activity);
        rule.setBackgroundColor(Palette.ACIER);
        column.addView(rule, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, RULE_DP)));

        page = new TextPageView(activity, Ui.mono(activity));
        column.addView(page, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        layer.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.TOP));
        layer.setVisibility(View.GONE);
        parent.addView(layer, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    /** truncated : seul le début du fichier est arrivé (le premier Mo). */
    void show(String name, long size, String text, boolean truncated) {
        title.setText(name);
        page.setText(text);
        int count = page.lineCount();
        facts.setText(String.format(Locale.ROOT, "%s · %s%s · READ ONLY",
                Format.bytes(size), Format.plural(count, "line"), truncated ? " · FIRST " + Format.limit(Limits.TEXT_PREVIEW_BYTES) : "").toUpperCase(Locale.ROOT));
        layer.setVisibility(View.VISIBLE);
        layer.bringToFront();
    }

    boolean isOpen() {
        return layer.getVisibility() == View.VISIBLE;
    }

    void close() {
        layer.setVisibility(View.GONE);
        page.setText("");
    }
}
