package com.nexus.mobile.ui;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.alerts.AlertService;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.widget.IntroOverlay;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.RailSwitch;
import com.nexus.mobile.widget.Timing;
import com.nexus.mobile.widget.WeightBar;

/**
 * Les options du téléphone : sons et alertes. Sur la feuille « This phone »
 * de la liste des PC, la roue dentée : on l'ouvre même quand tous les PC sont éteints.
 */
final class Options {

    private static final float ROW_PAD_DP = 8;
    private static final float RAIL_GAP_DP = 12;
    private static final float SWITCH_RAIL_DP = 88;
    private static final float OPENING_RAIL_DP = 150;
    private static final int NOTIFICATIONS_REQUEST = 1;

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
        if (Prefs.titleFont(activity) != Ui.PIXEL) box.addView(titleWeight(activity, restyle), Ui.fill());
        box.addView(link(activity, "Hold to run", "Commands you hold 0.5 s",
                () -> activity.startActivity(new android.content.Intent(activity, HoldSettingsActivity.class))), Ui.fill());
        box.addView(link(activity, "Fingerprint lock", "PCs that ask for it at UNLOCK",
                () -> activity.startActivity(new android.content.Intent(activity, LockSettingsActivity.class))), Ui.fill());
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

    /** Une ligne d'option avec son rail à droite. */
    private static View withRail(NexusActivity activity, String name, String description, RailSwitch rail) {
        LinearLayout row = labelled(activity, name, description);
        LinearLayout.LayoutParams params = Ui.wrap();
        params.leftMargin = Ui.dp(activity, RAIL_GAP_DP);
        row.addView(rail, params);
        return row;
    }

    /** Un rail sans légende : le nom de l'option est déjà à gauche. */
    private static RailSwitch rail(NexusActivity activity, String name, float widthDp, String... labels) {
        return new RailSwitch(activity, Ui.pixel(activity), Ui.mono(activity), name, "", labels).width(widthDp);
    }

    /** Une option : libellé, explication, et un rail OFF | ON. */
    static View toggle(NexusActivity activity, String name, String description, boolean initial, RailSwitch.Listener onChange) {
        RailSwitch rail = rail(activity, name, SWITCH_RAIL_DP, "OFF", "ON");
        rail.setRight(initial);
        rail.setListener(onChange);
        return withRail(activity, name, description, rail);
    }

    /** Les styles de l'animation d'ouverture, dans l'ordre du rail. */
    private static final int[] OPENING = {IntroOverlay.IRIS, IntroOverlay.WAVE, 0};

    /** L'animation d'ouverture : IRIS, WAVE ou OFF. */
    private static View opening(final NexusActivity activity) {
        RailSwitch rail = rail(activity, "Opening animation", OPENING_RAIL_DP, "IRIS", "WAVE", "OFF");
        int at = 0;
        while (OPENING[at] != Prefs.openingStyle(activity)) at++;
        rail.setChoice(at);
        rail.setChoiceListener(choice -> Prefs.setOpeningStyle(activity, OPENING[choice]));
        return withRail(activity, "Opening animation", "From UNLOCK to the menu", rail);
    }

    /** La police des titres, sur sa propre ligne (quatre choix). L'écran est redessiné une fois le rail arrivé. */
    private static View titleFont(final NexusActivity activity, final Runnable restyle) {
        RailSwitch rail = new RailSwitch(activity, Ui.pixel(activity), Ui.mono(activity), "Title font", "",
                "PIXEL", "PLEX", "INTER", "ALBERT").wide();
        rail.setChoice(Prefs.titleFont(activity));
        rail.setChoiceListener(font -> {
            Ui.setTitleFont(activity, font);
            rail.removeCallbacks(restyle);
            rail.postDelayed(restyle, Timing.RAIL_SWITCH_MS);
        });
        LinearLayout box = Ui.column(activity);
        box.addView(labelled(activity, "Title font", "Titles, tags and buttons"), Ui.fill());
        box.addView(rail, Ui.fill());
        return box;
    }

    /** La graisse des titres : le nombre suit le doigt, l'écran est redessiné quand il se lève. */
    private static View titleWeight(final NexusActivity activity, final Runnable restyle) {
        int font = Prefs.titleFont(activity);
        int max = Ui.maxWeight(font);
        int weight = Math.min(Prefs.titleWeight(activity), max);
        LinearLayout row = labelled(activity, "Title weight", "How bold the titles are");
        final TextView value = Ui.title(activity, String.valueOf(weight), TextSize.HEADING, Palette.CRAIE);
        row.addView(value, Ui.wrap());
        WeightBar bar = new WeightBar(activity, weight, max, new WeightBar.Listener() {
            @Override
            public void onDrag(int next) {
                value.setText(String.valueOf(next));
                value.setTypeface(Ui.title(activity, font, next));
            }

            @Override
            public void onPick(int next) {
                Ui.setTitleWeight(activity, next);
                restyle.run();
            }
        });
        LinearLayout ends = Ui.row(activity);
        ends.setPadding(0, 0, 0, Ui.dp(activity, ROW_PAD_DP));
        ends.addView(Ui.mono(activity, "100", TextSize.SMALL, Palette.BRUME), Ui.weight(1));
        ends.addView(Ui.mono(activity, String.valueOf(max), TextSize.SMALL, Palette.BRUME), Ui.wrap());
        LinearLayout box = Ui.column(activity);
        box.addView(row, Ui.fill());
        box.addView(bar, Ui.fill());
        box.addView(ends, Ui.fill());
        return box;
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
