package com.nexus.mobile.ui;

import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.R;
import com.nexus.mobile.alerts.AlertService;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.IntroOverlay;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.RailSwitch;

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
    private static final int NOTIFICATIONS_REQUEST = 1;
    private static final float PREVIEW_DP = 32;
    private static final float RAIL_DP = 126;
    /** Les activity-alias du manifeste, une par icône. */
    private static final String ICON_DEFAULT = "com.nexus.mobile.IconDefault";
    private static final String ICON_NODE = "com.nexus.mobile.IconNode";

    interface Switch {
        void set(boolean on);
    }

    private Options() {
    }

    /** Les options, l'une sous l'autre. */
    static LinearLayout panel(final NexusActivity activity) {
        LinearLayout box = Ui.column(activity);
        box.addView(toggle(activity, "Sounds", "Cues on success, failure and hold", Prefs.sounds(activity),
                on -> Prefs.setSounds(activity, on)), Ui.fill());
        LinearLayout alerts = Ui.column(activity);
        showAlerts(activity, alerts);
        box.addView(alerts, Ui.fill());
        box.addView(opening(activity), Ui.fill());
        box.addView(appIcon(activity), Ui.fill());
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

    /**
     * L'icône du lanceur : \\N (par défaut) ou NODE. Chaque icône est un activity-alias du
     * manifeste ; on en active un seul. Le lanceur peut mettre quelques secondes à suivre.
     */
    private static View appIcon(final NexusActivity activity) {
        final PackageManager pm = activity.getPackageManager();
        final ComponentName standard = new ComponentName(activity, ICON_DEFAULT);
        final ComponentName node = new ComponentName(activity, ICON_NODE);
        final ImageView preview = new ImageView(activity);
        final Runnable paint = () -> preview.setImageResource(
                pm.getComponentEnabledSetting(node) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ? R.mipmap.ic_launcher_node : R.mipmap.ic_launcher);
        boolean isNode = pm.getComponentEnabledSetting(node) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        LinearLayout row = labelled(activity, "App icon", "Home screen icon");
        RailSwitch rail = new RailSwitch(activity, Ui.pixel(activity), Ui.mono(activity), "App icon", "", "\\\\N", "NODE").width(RAIL_DP);
        rail.setRight(isNode);
        rail.setListener(right -> {
            // Activer d'abord la nouvelle entrée : il en reste toujours une dans le lanceur
            pm.setComponentEnabledSetting(right ? node : standard, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(right ? standard : node, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            paint.run();
            activity.toast("Icon changes in a few seconds");
        });
        // L'aperçu de l'icône choisie, juste avant le rail
        paint.run();
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = Ui.dp(activity, PREVIEW_DP);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
        params.gravity = Gravity.CENTER_VERTICAL;
        params.leftMargin = Ui.dp(activity, STATE_GAP_DP);
        row.addView(preview, params);
        LinearLayout.LayoutParams railParams = Ui.wrap();
        railParams.leftMargin = Ui.dp(activity, STATE_GAP_DP);
        row.addView(rail, railParams);
        return row;
    }

    /** La ligne Alerts, redessinée si Android refuse les notifications : elle ne reste pas sur ON. */
    private static void showAlerts(NexusActivity activity, LinearLayout slot) {
        slot.removeAllViews();
        slot.addView(toggle(activity, "Alerts", "PC online, offline, sign-in, unlock",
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
