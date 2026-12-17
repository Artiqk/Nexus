package com.nexus.mobile.ui;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.ModeButton;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Timing;

/**
 * Ce qui revient sur tous les écrans d'un PC : l'en-tête (titre, sous-titre rouge, bouton
 * SIMPLE / ADV).
 */
final class Chrome {

    private static final float PAD_LEFT_DP = 20;
    private static final float PAD_TOP_DP = 12;
    private static final float PAD_RIGHT_DP = 16;
    private static final float PAD_BOTTOM_DP = 8;
    /** La croix de sortie rapide, avant SIMPLE / ADV. */
    private static final float EXIT_DP = 30;
    private static final float EXIT_GAP_DP = 14;

    private Chrome() {
    }

    /**
     * Le bouton SIMPLE / ADV. Un toucher change d'affichage (et s'en souvient) avec un
     * glitch ; then, s'il est donné, passe à l'autre écran juste après.
     */
    static ModeButton mode(final NexusActivity activity, final Runnable then) {
        final ModeButton button = new ModeButton(activity, Ui.pixel(activity));
        button.setMode(Session.simpleDisplay(activity));
        button.setOnClickListener(v -> {
            boolean simple = !Session.simpleDisplay(activity);
            Session.setSimpleDisplay(activity, simple);
            Sfx.select(activity);
            button.setMode(simple);
            button.glitch();
            if (then != null) new Handler(Looper.getMainLooper()).postDelayed(then, Pixels.calm(activity) ? 0 : Timing.MODE_SWITCH_MS);
        });
        return button;
    }

    /** En-tête des écrans secondaires : titre, sous-titre rouge, et le bouton SIMPLE / ADV. */
    static LinearLayout header(NexusActivity activity, String title, String subtitle) {
        return header(activity, title, subtitle, null);
    }

    /** Pareil, et then s'exécute après un changement d'affichage (l'écran se reconstruit). */
    static LinearLayout header(NexusActivity activity, String title, String subtitle, Runnable then) {
        LinearLayout top = Ui.row(activity);
        top.setPadding(Ui.dp(activity, PAD_LEFT_DP), Ui.dp(activity, PAD_TOP_DP), Ui.dp(activity, PAD_RIGHT_DP), Ui.dp(activity, PAD_BOTTOM_DP));
        LinearLayout names = Ui.column(activity);
        names.addView(Ui.title(activity, title, TextSize.TITLE, Palette.CRAIE), Ui.fill());
        names.addView(Ui.mono(activity, subtitle, TextSize.CAPTION, Palette.ALERTE_TEXTE), Ui.fill());
        top.addView(names, Ui.weight(1));
        top.addView(mode(activity, then), Ui.wrap());
        return top;
    }

    /** Une croix dans l'en-tête, juste avant SIMPLE / ADV : quitte l'écran d'un coup. */
    static void addExit(NexusActivity activity, LinearLayout header) {
        ImageView exit = Pixels.icon(activity, "cross_circled", EXIT_DP);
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
        params.rightMargin = Ui.dp(activity, EXIT_GAP_DP);
        header.addView(exit, header.getChildCount() - 1, params);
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
