package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;

import java.util.Locale;

/**
 * Les étiquettes « \\NAME » : noir sur blanc, alignées à gauche, en police pixel. Elles
 * remplacent les lignes de « //// » au-dessus des noms (onglets, commandes, menu).
 */
final class Tags {

    static final String PREFIX = "\\\\";
    /** Les étiquettes-boutons (SEARCH, ADD STEP) et les titres de section. */
    static final float TOOL_SP = 17;
    private static final float ICON_GAP_DP = 4;
    private static final float PAD_X_DP = 6;
    private static final float PAD_Y_DP = 2;

    private Tags() {
    }

    /** « NET_SCAN » ou « Network scan » → « \\NET_SCAN ». */
    static String of(String name) {
        String tag = Catalogue.tagOf(name);
        return tag.startsWith(PREFIX) ? tag : PREFIX + tag;
    }

    /** « \\NETWORK\SMAP » : la catégorie en gris, puis la commande après une seule barre. */
    static CharSequence path(String category, String tag) {
        String head = of(category);
        String name = tag.startsWith(PREFIX) ? tag.substring(PREFIX.length()) : tag;
        SpannableStringBuilder text = new SpannableStringBuilder(head);
        text.setSpan(new ForegroundColorSpan(Palette.CATEGORIE), 0, head.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.append('\\').append(name);
        return text;
    }

    /** Une étiquette sur toute la largeur donnée par son parent. */
    static void style(TextView view, float sp) {
        view.setTypeface(Ui.pixel(view.getContext()));
        view.setTextSize(sp);
        view.setIncludeFontPadding(false);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        int x = Ui.dp(view.getContext(), PAD_X_DP);
        int y = Ui.dp(view.getContext(), PAD_Y_DP);
        view.setPadding(x, y, x, y);
        paint(view, false);
    }

    /** Le titre d'une section : une étiquette de la largeur de son mot. */
    static TextView section(Context context, String name) {
        TextView view = new TextView(context);
        style(view, TOOL_SP);
        view.setText(of(name));
        return view;
    }

    /** Une étiquette-bouton : l'icône 16 px (ou null) puis le mot, alignés à gauche. */
    static TextView tool(Context context, String name, String icon, View.OnClickListener click) {
        TextView view = new TextView(context);
        style(view, TOOL_SP);
        // « ↑ » vient d'une autre police, plus haute : l'étiquette garde sa hauteur
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) view.setFallbackLineSpacing(false);
        view.setText(name);
        view.setClickable(true);
        view.setOnClickListener(click);
        view.setContentDescription(name.toLowerCase(Locale.ROOT));
        if (icon != null) icon(view, icon);
        return view;
    }

    /** L'icône devant le mot, de la couleur du texte, nette. */
    static void icon(TextView view, String name) {
        int size = Math.round(view.getTextSize());
        BitmapDrawable glyph = Pixels.drawable(view.getContext(), name);
        glyph.setBounds(0, 0, size, size);
        glyph.setColorFilter(view.getCurrentTextColor(), PorterDuff.Mode.SRC_IN);
        view.setCompoundDrawables(glyph, null, null, null);
        view.setCompoundDrawablePadding(Ui.dp(view.getContext(), ICON_GAP_DP));
    }

    /** Noir sur blanc ; l'inverse quand l'écran s'inverse sous le doigt. */
    static void paint(TextView view, boolean inverted) {
        view.setBackgroundColor(inverted ? Palette.NOIR : Palette.CRAIE);
        view.setTextColor(inverted ? Palette.CRAIE : Palette.NOIR);
    }
}
