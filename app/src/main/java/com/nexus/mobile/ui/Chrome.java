package com.nexus.mobile.ui;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.ModeButton;
import com.nexus.mobile.widget.Pixels;

/**
 * Ce qui revient sur tous les écrans d'un PC : l'en-tête (titre, sous-titre rouge, bouton
 * SIMPLE / ADV) et le clignotement plein écran avant d'ouvrir un écran de commande.
 */
final class Chrome {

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
            if (then != null) new Handler(Looper.getMainLooper()).postDelayed(then, Pixels.calm(activity) ? 0 : 200);
        });
        return button;
    }

    /** En-tête des écrans secondaires : titre, sous-titre rouge, et le bouton SIMPLE / ADV. */
    static LinearLayout header(NexusActivity activity, String title, String subtitle) {
        LinearLayout top = Ui.row(activity);
        top.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 12), Ui.dp(activity, 16), Ui.dp(activity, 8));
        LinearLayout names = Ui.column(activity);
        names.addView(Ui.title(activity, title, 34, Ui.CRAIE), Ui.fill());
        names.addView(Ui.mono(activity, subtitle, 12, Ui.ALERTE_TEXTE), Ui.fill());
        top.addView(names, Ui.weight(1));
        top.addView(mode(activity, null), Ui.wrap());
        return top;
    }

    /** Le sous-titre d'un en-tête fait par header(). */
    static TextView subtitle(LinearLayout header) {
        return (TextView) ((LinearLayout) header.getChildAt(0)).getChildAt(1);
    }

    /**
     * Tout l'écran s'inverse trois fois (avec le son d'envoi), puis then. Pour les écrans
     * qui n'ont pas leur propre clignotement (affichage avancé).
     */
    static void flash(NexusActivity activity, final Runnable then) {
        Sfx.send(activity);
        if (Pixels.calm(activity)) {
            then.run();
            return;
        }
        if (com.nexus.mobile.data.Prefs.blink(activity)) {
            // Réglage BLINK : pas d'inversion de l'écran, juste un instant avant d'ouvrir
            new Handler(Looper.getMainLooper()).postDelayed(then, 90);
            return;
        }
        final ViewGroup root = activity.root;
        final View veil = new View(activity);
        veil.setBackgroundColor(Ui.CRAIE);
        veil.setClickable(true);
        root.addView(veil, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.FILL));
        final Handler handler = new Handler(Looper.getMainLooper());
        final int[] step = {0};
        handler.post(new Runnable() {
            @Override
            public void run() {
                veil.setVisibility(step[0] % 2 == 0 ? View.VISIBLE : View.INVISIBLE);
                step[0]++;
                if (step[0] < 6) {
                    handler.postDelayed(this, step[0] % 2 == 1 ? 70 : 60);
                } else {
                    root.removeView(veil);
                    then.run();
                }
            }
        });
    }
}
