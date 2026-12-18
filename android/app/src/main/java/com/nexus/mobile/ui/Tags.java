package com.nexus.mobile.ui;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.widget.TextView;

import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.widget.Palette;

/**
 * Les étiquettes « \\NAME » : noir sur blanc, alignées à gauche, en police pixel. Elles
 * remplacent les lignes de « //// » au-dessus des noms (onglets, commandes, menu).
 */
final class Tags {

    static final String PREFIX = "\\\\";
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

    /** Noir sur blanc ; l'inverse quand l'écran s'inverse sous le doigt. */
    static void paint(TextView view, boolean inverted) {
        view.setBackgroundColor(inverted ? Palette.NOIR : Palette.CRAIE);
        view.setTextColor(inverted ? Palette.CRAIE : Palette.NOIR);
    }
}
