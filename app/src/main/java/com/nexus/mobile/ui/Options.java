package com.nexus.mobile.ui;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.alerts.AlertService;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.widget.CoinDrawable;

/**
 * Les options du téléphone : sons, effet d'envoi, alertes. Les mêmes sur la feuille « This
 * phone » de la liste des PC et dans l'onglet SETTINGS des pages de commandes.
 */
final class Options {

    interface Switch {
        void set(boolean on);
    }

    private Options() {
    }

    /** Les trois options, l'une sous l'autre. */
    static LinearLayout panel(final NexusActivity activity) {
        LinearLayout box = Ui.column(activity);
        box.addView(toggle(activity, "Sounds", "Short beeps on send, success and failure", Prefs.sounds(activity),
                on -> Prefs.setSounds(activity, on)), Ui.fill());
        // FLASH (blanc) : l'écran s'inverse trois fois ; BLINK (gris) : il s'inverse sous le doigt
        box.addView(toggle(activity, "Send effect",
                "FLASH: the screen inverts 3 times when sending. BLINK: the screen inverts while you hold the icon. Simple view only.",
                !Prefs.blink(activity), "FLASH", "BLINK", on -> Prefs.setBlink(activity, !on)), Ui.fill());
        box.addView(toggle(activity, "Alerts",
                "Notify when a PC goes online or offline, or someone signs in or unlocks it. Keeps a small notification while listening.",
                Prefs.alerts(activity), on -> setAlerts(activity, on)), Ui.fill());
        return box;
    }

    /** Le libellé et l'icône de l'onglet SETTINGS (la roue dentée de la liste des PC). */
    static final String TAB_LABEL = "Settings";
    static final String TAB_ICON = "process";

    /**
     * Le contenu de l'onglet SETTINGS : les options, et où trouver le reste. Glisser vers la
     * droite revient à la page précédente (back), comme dans le menu en hexagones.
     */
    static View tab(final NexusActivity activity, int sideDp, final Runnable back) {
        final android.view.GestureDetector swipe = new android.view.GestureDetector(activity,
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onFling(android.view.MotionEvent a, android.view.MotionEvent b, float vx, float vy) {
                        if (a == null || vx <= 0 || Math.abs(vx) < Math.abs(vy) * 1.2f) return false;
                        back.run();
                        return true;
                    }
                });
        LinearLayout box = Ui.column(activity);
        int side = Ui.dp(activity, sideDp);
        box.setPadding(side, Ui.dp(activity, 4), side, Ui.dp(activity, 16));
        box.addView(panel(activity), Ui.fill());
        box.addView(Ui.text(activity, "Pairing, server and battery settings are behind the gear on the PC list.", 13, Ui.BRUME),
                Ui.margins(Ui.fill(), activity, 14, 0));
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity) {
            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                swipe.onTouchEvent(event);
                return super.dispatchTouchEvent(event);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(box);
        return scroll;
    }

    /** Une option : libellé, explication, et un interrupteur ON / OFF inversé quand actif. */
    static View toggle(NexusActivity activity, String name, String description, boolean initial, final Switch onChange) {
        return toggle(activity, name, description, initial, "ON ", "OFF", onChange);
    }

    /** Une option à deux états ; onText s'affiche en blanc, offText en gris. */
    static View toggle(final NexusActivity activity, String name, String description, boolean initial,
                       final String onText, final String offText, final Switch onChange) {
        LinearLayout row = Ui.row(activity);
        row.setPadding(0, Ui.dp(activity, 8), 0, Ui.dp(activity, 8));
        LinearLayout texts = Ui.column(activity);
        TextView title = Ui.text(activity, name, 16, Ui.CRAIE);
        title.setTypeface(Ui.bold(activity));
        texts.addView(title, Ui.fill());
        texts.addView(Ui.text(activity, description, 13, Ui.BRUME), Ui.fill());
        row.addView(texts, Ui.weight(1));
        final TextView state = Ui.mono(activity, "", 14, Ui.NOIR);
        state.setGravity(Gravity.CENTER);
        state.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 12), Ui.dp(activity, 8));
        final boolean[] on = {initial};
        final Runnable paint = () -> {
            state.setText(on[0] ? onText : offText);
            state.setTextColor(on[0] ? Ui.NOIR : Ui.BRUME);
            state.setBackground(new CoinDrawable(on[0] ? Ui.CRAIE : Ui.ACIER, Ui.dp(activity, 3)));
        };
        paint.run();
        row.setOnClickListener(v -> {
            Sfx.select(activity);
            on[0] = !on[0];
            paint.run();
            onChange.set(on[0]);
        });
        LinearLayout.LayoutParams params = Ui.wrap();
        params.leftMargin = Ui.dp(activity, 12);
        row.addView(state, params);
        return row;
    }

    static void setAlerts(NexusActivity activity, boolean on) {
        Prefs.setAlerts(activity, on);
        if (on && android.os.Build.VERSION.SDK_INT >= 33
                && activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        AlertService.sync(activity);
        activity.toast(on ? "Listening for alerts" : "Alerts off");
    }
}
