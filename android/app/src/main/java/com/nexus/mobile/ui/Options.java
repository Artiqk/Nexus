package com.nexus.mobile.ui;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.alerts.AlertService;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.IntroOverlay;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.RailSwitch;
import com.nexus.mobile.widget.Timing;

/**
 * Les options du téléphone : sons et alertes. Sur la feuille « This phone »
 * de la liste des PC, la roue dentée : on l'ouvre même quand tous les PC sont éteints.
 */
final class Options {

    private static final float ROW_PAD_DP = 8;
    private static final float STATE_PAD_X_DP = 12;
    private static final float STATE_PAD_Y_DP = 8;
    private static final float STEP_DP = 3;
    private static final float STATE_GAP_DP = 12;
    private static final float FONT_RAIL_DP = 132;
    private static final int NOTIFICATIONS_REQUEST = 1;

    interface Switch {
        void set(boolean on);
    }

    private Options() {
    }

    /** Les options, l'une sous l'autre ; restyle redessine l'écran quand la police des titres change. */
    static LinearLayout panel(final NexusActivity activity, Runnable restyle) {
        LinearLayout box = Ui.column(activity);
        box.addView(toggle(activity, "Sounds", "Cues on success, failure and hold", Prefs.sounds(activity),
                on -> Prefs.setSounds(activity, on)), Ui.fill());
        LinearLayout alerts = Ui.column(activity);
        showAlerts(activity, alerts);
        box.addView(alerts, Ui.fill());
        box.addView(opening(activity), Ui.fill());
        box.addView(toggle(activity, "Command wave", "Squares spread while a command runs", Prefs.commandWave(activity),
                on -> Prefs.setCommandWave(activity, on)), Ui.fill());
        box.addView(titleFont(activity, restyle), Ui.fill());
        box.addView(link(activity, "Hold to run", "Commands you hold 0.5 s",
                () -> activity.startActivity(new android.content.Intent(activity, HoldSettingsActivity.class))), Ui.fill());
        return box;
    }

    /** Une ligne d'option : le libellé et l'explication ; le réglage s'ajoute à droite. */
    private static LinearLayout labelled(NexusActivity activity, String name, String description) {
        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, ROW_PAD_DP), 0, Ui.dp(activity, ROW_PAD_DP));
        LinearLayout texts = Ui.column(activity);
        TextView title = Ui.text(activity, name, TextSize.LEAD, Palette.CRAIE);
        title.setTypeface(Ui.bold(activity));
        texts.addView(title, Ui.fill());
        texts.addView(Ui.text(activity, description, TextSize.SMALL, Palette.BRUME), Ui.fill());
        row.addView(texts, Ui.weight(1));
        return row;
    }

    /** Une entrée qui ouvre une page de réglages : libellé, explication, et « > ». */
    static View link(final NexusActivity activity, String name, String description, final Runnable open) {
        LinearLayout row = labelled(activity, name, description);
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
        return toggle(activity, name, description, initial, onText, offText, false, onChange);
    }

    /** bothValid : deux choix et non un ON / OFF, la pastille reste blanche des deux côtés. */
    private static LinearLayout toggle(final NexusActivity activity, String name, String description, boolean initial,
                                       final String onText, final String offText, final boolean bothValid, final Switch onChange) {
        LinearLayout row = labelled(activity, name, description);
        final TextView state = Ui.mono(activity, "", TextSize.NOTE, Palette.NOIR);
        state.setGravity(Gravity.CENTER);
        state.setPadding(Ui.dp(activity, STATE_PAD_X_DP), Ui.dp(activity, STATE_PAD_Y_DP), Ui.dp(activity, STATE_PAD_X_DP), Ui.dp(activity, STATE_PAD_Y_DP));
        final boolean[] on = {initial};
        final Runnable paint = () -> {
            state.setText(on[0] ? onText : offText);
            boolean white = on[0] || bothValid;
            state.setTextColor(white ? Palette.NOIR : Palette.BRUME);
            state.setBackground(new CoinDrawable(white ? Palette.CRAIE : Palette.ACIER, Ui.dp(activity, STEP_DP)));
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

    /** Les styles de l'animation d'ouverture, dans l'ordre où un toucher les fait défiler. */
    private static final int[] OPENING = {IntroOverlay.IRIS, IntroOverlay.WAVE, 0};
    private static final String[] OPENING_LABELS = {"IRIS", "WAVE", "OFF "};

    /** L'animation d'ouverture : un toucher passe à la suivante (IRIS, WAVE, OFF). */
    private static View opening(final NexusActivity activity) {
        LinearLayout row = toggle(activity, "Opening animation", "Terminal lines, then the menu opens", true, "", "", true, on -> { });
        final TextView state = (TextView) row.getChildAt(row.getChildCount() - 1);
        final int[] at = {0};
        int current = Prefs.openingStyle(activity);
        while (OPENING[at[0]] != current) at[0]++;
        final Runnable paint = () -> {
            boolean off = OPENING[at[0]] == 0;
            state.setText(OPENING_LABELS[at[0]]);
            state.setTextColor(off ? Palette.BRUME : Palette.NOIR);
            state.setBackground(new CoinDrawable(off ? Palette.ACIER : Palette.CRAIE, Ui.dp(activity, STEP_DP)));
        };
        paint.run();
        row.setOnClickListener(v -> {
            Sfx.select(activity);
            at[0] = (at[0] + 1) % OPENING.length;
            paint.run();
            Prefs.setOpeningStyle(activity, OPENING[at[0]]);
        });
        return row;
    }

    /** La police des titres : PIXEL ou SANS. L'écran est redessiné une fois le rail arrivé. */
    private static View titleFont(final NexusActivity activity, final Runnable restyle) {
        LinearLayout row = labelled(activity, "Title font", "Titles, tags and buttons");
        RailSwitch rail = new RailSwitch(activity, Ui.pixel(activity), Ui.mono(activity), "Title font", "", "PIXEL", "SANS").width(FONT_RAIL_DP);
        rail.setRight(Prefs.sansTitles(activity));
        rail.setListener(sans -> {
            Ui.setSansTitles(activity, sans);
            rail.removeCallbacks(restyle);
            rail.postDelayed(restyle, Timing.RAIL_SWITCH_MS);
        });
        LinearLayout.LayoutParams params = Ui.wrap();
        params.leftMargin = Ui.dp(activity, STATE_GAP_DP);
        row.addView(rail, params);
        return row;
    }

    /** La ligne Alerts, redessinée si Android refuse les notifications : elle ne reste pas sur ON. */
    private static void showAlerts(NexusActivity activity, LinearLayout slot) {
        slot.removeAllViews();
        slot.addView(toggle(activity, "Alerts", "PC on or off, sign-in, new device",
                AlertService.enabled(activity), on -> setAlerts(activity, on, slot)), Ui.fill());
    }

    private static void setAlerts(NexusActivity activity, boolean on, LinearLayout slot) {
        Prefs.setAlerts(activity, on);
        if (on && !AlertService.canNotify(activity)) {
            activity.afterPermission(() -> setAlerts(activity, true, slot), () -> {
                Prefs.setAlerts(activity, false);
                showAlerts(activity, slot);
                activity.toast("Alerts need notifications. Allow them for this app in Android settings.");
            });
            activity.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATIONS_REQUEST);
            return;
        }
        AlertService.sync(activity);
        activity.toast(on ? "Listening for alerts" : "Alerts off");
    }
}
