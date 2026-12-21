package com.nexus.mobile.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Routine;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;

/** Une étape d'une routine (sa page, son éditeur) : numéro, icône, nom, valeur, HOLD si elle se tient, un trait dessous. */
final class StepRow extends LinearLayout {

    private static final float ICON_DP = 16;
    private static final float NUMBER_DP = 22;
    private static final float GAP_DP = 10;
    private static final float PAD_DP = 6;
    private static final float VALUE_MAX_DP = 140;
    private static final float RULE_DP = 1;

    private final TextView number;
    private final ImageView icon;
    private final TextView name;
    private final TextView value;
    private final TextView hold;
    private final Paint rule = new Paint();
    /** Le nom de la commande, tel qu'il s'affiche. */
    final String label;
    private final String idle;
    private final boolean held;

    StepRow(NexusActivity activity, int position, Routine.Step step, float heightDp) {
        super(activity);
        Catalogue.Command def = Session.catalogue().command(step.cmdId);
        label = def == null ? step.cmdId : def.label;
        idle = step.value();
        held = def != null && Prefs.holdToRun(activity, def);
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        setMinimumHeight(Ui.dp(activity, heightDp));
        int pad = Ui.dp(activity, PAD_DP);
        setPadding(pad, 0, pad, 0);
        setWillNotDraw(false);

        number = Ui.mono(activity, String.valueOf(position + 1), TextSize.LEGEND, Palette.BRUME);
        addView(number, new LayoutParams(Ui.dp(activity, NUMBER_DP), LayoutParams.WRAP_CONTENT));
        icon = Pixels.icon(activity, def == null ? Catalogue.UNKNOWN_ICON : def.icon, ICON_DP);
        LayoutParams iconParams = new LayoutParams(icon.getLayoutParams().width, icon.getLayoutParams().height);
        iconParams.rightMargin = Ui.dp(activity, GAP_DP);
        addView(icon, iconParams);
        name = Ui.mono(activity, label, TextSize.SMALL, Palette.CRAIE);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        addView(name, Ui.weight(1));
        value = Ui.mono(activity, idle, TextSize.LEGEND, Palette.BRUME);
        value.setSingleLine(true);
        value.setEllipsize(TextUtils.TruncateAt.END);
        value.setMaxWidth(Ui.dp(activity, VALUE_MAX_DP));
        addView(value, Ui.wrap());
        hold = Ui.mono(activity, "HOLD", TextSize.LEGEND, Palette.ALERTE_TEXTE);
        LayoutParams holdParams = Ui.wrap();
        holdParams.leftMargin = Ui.dp(activity, GAP_DP);
        addView(hold, holdParams);
        rest(false);
    }

    /** Au repos : la valeur et HOLD ; onLight : sur du blanc (étape choisie, ou écran inversé). */
    void rest(boolean onLight) {
        value.setText(idle);
        Ui.gone(hold, !held);
        ink(onLight, false);
    }

    /** Pendant et après une course : où en est l'étape, à la place de sa valeur. */
    void mark(String text, int color, boolean dim, boolean onLight) {
        value.setText(text);
        Ui.gone(hold, true);
        ink(onLight, dim);
        if (!onLight) value.setTextColor(color);
    }

    private void ink(boolean onLight, boolean dim) {
        rule.setColor(onLight ? Palette.ACIER_SUR_BLANC : Palette.GRAPHITE);
        invalidate();
        number.setTextColor(onLight ? Palette.NOIR : Palette.BRUME);
        icon.setColorFilter(onLight ? Pixels.ON_LIGHT : null);
        name.setTextColor(onLight ? Palette.NOIR : dim ? Palette.TRAIT : Palette.CRAIE);
        value.setTextColor(onLight ? Palette.NOIR : Palette.BRUME);
        hold.setTextColor(onLight ? Palette.ALERTE_SUR_BLANC : Palette.ALERTE_TEXTE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawRect(0, getHeight() - Ui.dp(getContext(), RULE_DP), getWidth(), getHeight(), rule);
    }
}
