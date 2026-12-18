package com.nexus.mobile.ui;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.alerts.AlertService;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.Palette;

/**
 * Les options du téléphone : sons et alertes. Les mêmes sur la feuille « This
 * phone » de la liste des PC et dans l'onglet SETTINGS des pages de commandes.
 */
final class Options {

    private static final float TOP_DP = 4;
    private static final float BOTTOM_DP = 16;
    private static final float NOTE_TOP_DP = 14;
    private static final float ROW_PAD_DP = 8;
    private static final float STATE_PAD_X_DP = 12;
    private static final float STATE_PAD_Y_DP = 8;
    private static final float STEP_DP = 3;
    private static final float STATE_GAP_DP = 12;
    /** Un geste vers la droite compte s'il est nettement plus horizontal que vertical. */
    private static final float DOMINANT_RATIO = 1.2f;
    private static final int NOTIFICATIONS_REQUEST = 1;

    interface Switch {
        void set(boolean on);
    }

    private Options() {
    }

    /** Les options, l'une sous l'autre. */
    static LinearLayout panel(final NexusActivity activity) {
        LinearLayout box = Ui.column(activity);
        box.addView(toggle(activity, "Sounds", "Short cues on success, failure, hold and access granted", Prefs.sounds(activity),
                on -> Prefs.setSounds(activity, on)), Ui.fill());
        box.addView(toggle(activity, "Alerts",
                "Notify when a PC goes online or offline, or someone signs in or unlocks it. Keeps a small notification while listening.",
                Prefs.alerts(activity), on -> setAlerts(activity, on)), Ui.fill());
        box.addView(toggle(activity, "Opening animation", "Glitch and decrypt from HACK to the menu, 0.6 s. A tap skips it. Android's \"remove animations\" turns it off too.",
                Prefs.openingAnimation(activity), on -> Prefs.setOpeningAnimation(activity, on)), Ui.fill());
        box.addView(link(activity, "Hold to run", "Choose which commands you hold 0.5 s before they run",
                () -> activity.startActivity(new android.content.Intent(activity, HoldSettingsActivity.class))), Ui.fill());
        return box;
    }

    /** Le libellé et l'icône de l'onglet SETTINGS (la roue dentée de la liste des PC). */
    static final String TAB_LABEL = "Settings";
    static final String TAB_ICON = "process";

    /**
     * Le contenu de l'onglet SETTINGS : les options, et où trouver le reste. Glisser vers la
     * droite revient à la page précédente (back), comme dans le menu en hexagones.
     */
    static View tab(final NexusActivity activity, int sideDp, View top, final Runnable back) {
        final android.view.GestureDetector swipe = new android.view.GestureDetector(activity,
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onFling(android.view.MotionEvent a, android.view.MotionEvent b, float vx, float vy) {
                        if (a == null || vx <= 0 || Math.abs(vx) < Math.abs(vy) * DOMINANT_RATIO) return false;
                        back.run();
                        return true;
                    }
                });
        LinearLayout box = Ui.column(activity);
        int side = Ui.dp(activity, sideDp);
        box.setPadding(side, Ui.dp(activity, TOP_DP), side, Ui.dp(activity, BOTTOM_DP));
        // La fiche du PC et ses dernières commandes, au-dessus des options
        if (top != null) box.addView(top, Ui.margins(Ui.fill(), activity, 0, NOTE_TOP_DP));
        box.addView(panel(activity), Ui.fill());
        box.addView(Ui.text(activity, "Pairing, server and battery settings are behind the gear on the PC list.", TextSize.SMALL, Palette.BRUME),
                Ui.margins(Ui.fill(), activity, NOTE_TOP_DP, 0));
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

    /** Une entrée qui ouvre une page de réglages : libellé, explication, et « > ». */
    static View link(final NexusActivity activity, String name, String description, final Runnable open) {
        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, ROW_PAD_DP), 0, Ui.dp(activity, ROW_PAD_DP));
        LinearLayout texts = Ui.column(activity);
        TextView title = Ui.text(activity, name, TextSize.LEAD, Palette.CRAIE);
        title.setTypeface(Ui.bold(activity));
        texts.addView(title, Ui.fill());
        texts.addView(Ui.text(activity, description, TextSize.SMALL, Palette.BRUME), Ui.fill());
        row.addView(texts, Ui.weight(1));
        row.addView(Ui.mono(activity, ">", TextSize.LEAD, Palette.CRAIE), Ui.wrap());
        row.setOnClickListener(v -> {
            Sfx.select(activity);
            open.run();
        });
        return row;
    }

    /** Une option : libellé, explication, et un interrupteur ON / OFF inversé quand actif. */
    static View toggle(NexusActivity activity, String name, String description, boolean initial, final Switch onChange) {
        return toggle(activity, name, description, initial, "ON ", "OFF", onChange);
    }

    /** Une option à deux états ; onText s'affiche en blanc, offText en gris. */
    static View toggle(final NexusActivity activity, String name, String description, boolean initial,
                       final String onText, final String offText, final Switch onChange) {
        LinearLayout row = Ui.row(activity);
        row.setPadding(0, Ui.dp(activity, ROW_PAD_DP), 0, Ui.dp(activity, ROW_PAD_DP));
        LinearLayout texts = Ui.column(activity);
        TextView title = Ui.text(activity, name, TextSize.LEAD, Palette.CRAIE);
        title.setTypeface(Ui.bold(activity));
        texts.addView(title, Ui.fill());
        texts.addView(Ui.text(activity, description, TextSize.SMALL, Palette.BRUME), Ui.fill());
        row.addView(texts, Ui.weight(1));
        final TextView state = Ui.mono(activity, "", TextSize.NOTE, Palette.NOIR);
        state.setGravity(Gravity.CENTER);
        state.setPadding(Ui.dp(activity, STATE_PAD_X_DP), Ui.dp(activity, STATE_PAD_Y_DP), Ui.dp(activity, STATE_PAD_X_DP), Ui.dp(activity, STATE_PAD_Y_DP));
        final boolean[] on = {initial};
        final Runnable paint = () -> {
            state.setText(on[0] ? onText : offText);
            state.setTextColor(on[0] ? Palette.NOIR : Palette.BRUME);
            state.setBackground(new CoinDrawable(on[0] ? Palette.CRAIE : Palette.ACIER, Ui.dp(activity, STEP_DP)));
        };
        paint.run();
        row.setOnClickListener(v -> {
            Sfx.select(activity);
            on[0] = !on[0];
            paint.run();
            onChange.set(on[0]);
        });
        LinearLayout.LayoutParams params = Ui.wrap();
        params.leftMargin = Ui.dp(activity, STATE_GAP_DP);
        row.addView(state, params);
        return row;
    }

    static void setAlerts(NexusActivity activity, boolean on) {
        Prefs.setAlerts(activity, on);
        if (on && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                && activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATIONS_REQUEST);
        }
        AlertService.sync(activity);
        activity.toast(on ? "Listening for alerts" : "Alerts off");
    }
}
