package com.nexus.mobile.ui;

import android.view.View;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;

/**
 * Ce qui revient sur tous les écrans d'un PC : l'en-tête (titre, sous-titre rouge).
 */
final class Chrome {

    private static final float PAD_LEFT_DP = 20;
    private static final float PAD_TOP_DP = 12;
    private static final float PAD_RIGHT_DP = 16;
    private static final float PAD_BOTTOM_DP = 8;
    /** La croix de sortie rapide (FILES). */
    private static final float EXIT_DP = 30;

    private Chrome() {
    }

    /** En-tête des écrans secondaires : titre et sous-titre rouge. Le geste retour d'Android ferme l'écran. */
    static LinearLayout header(NexusActivity activity, String title, String subtitle) {
        LinearLayout top = Ui.row(activity);
        top.setPadding(Ui.dp(activity, PAD_LEFT_DP), Ui.dp(activity, PAD_TOP_DP), Ui.dp(activity, PAD_RIGHT_DP), Ui.dp(activity, PAD_BOTTOM_DP));
        LinearLayout names = Ui.column(activity);
        names.addView(Ui.title(activity, title, TextSize.TITLE, Palette.CRAIE), Ui.fill());
        names.addView(Ui.mono(activity, subtitle, TextSize.CAPTION, Palette.ALERTE_TEXTE), Ui.fill());
        top.addView(names, Ui.weight(1));
        return top;
    }

    /** Une croix rouge, seule dans le coin de l'en-tête : quitte l'écran d'un coup (FILES). */
    static void addExit(NexusActivity activity, LinearLayout header) {
        ImageView exit = Pixels.icon(activity, "cross_circled", EXIT_DP);
        exit.setColorFilter(Palette.ALERTE, android.graphics.PorterDuff.Mode.SRC_IN);
        exit.setContentDescription("Close");
        exit.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        exit.setOnClickListener(v -> {
            Sfx.select(activity);
            activity.finish();
        });
        // garder la taille donnée par Pixels.icon : en WRAP_CONTENT l'image retombe à 16 px
        int size = exit.getLayoutParams().width;
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
        params.gravity = Gravity.CENTER_VERTICAL;
        header.addView(exit, params);
    }

    /** Le titre d'un en-tête fait par header(). */
    static TextView title(LinearLayout header) {
        return (TextView) ((LinearLayout) header.getChildAt(0)).getChildAt(0);
    }

    /** Le sous-titre d'un en-tête fait par header(). */
    static TextView subtitle(LinearLayout header) {
        return (TextView) ((LinearLayout) header.getChildAt(0)).getChildAt(1);
    }
}
