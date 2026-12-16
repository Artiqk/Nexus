package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Une commande : son icône et son nom. Appuyée, elle s'inverse (noir sur blanc).
 * Indisponible, elle reste visible mais grisée, et explique pourquoi quand on la touche.
 */
public class Tile extends LinearLayout {

    public static final int CRAIE = 0xFFF1F3F4;
    public static final int NOIR = 0xFF000000;
    private static final int GRIS_INACTIF = 0xFF666F75;

    private final ImageView icon;
    private final TextView label;
    private boolean usable = true;

    public Tile(Context context, String iconName, String text, Typeface font) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Pixels.dp(context, 6);
        setPadding(pad / 2, pad + pad / 3, pad / 2, pad);
        setMinimumHeight(Pixels.dp(context, 84));
        setBackground(CoinDrawable.pressable(0, CRAIE, Pixels.dp(context, 3)));
        setClickable(true);
        setFocusable(true);

        icon = Pixels.icon(context, iconName, 32);
        addView(icon);

        label = new TextView(context);
        label.setText(text);
        label.setTypeface(font);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setLineSpacing(0, 0.95f);
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.topMargin = pad;
        addView(label, params);
        setContentDescription(text);
        refresh();
    }

    /** Une commande indisponible reste cliquable, pour dire pourquoi. */
    public void setUsable(boolean value) {
        usable = value;
        // Indisponible : un léger gris quand on appuie, jamais l'inversion d'une vraie action.
        setBackground(CoinDrawable.pressable(0, value ? CRAIE : 0xFF2A2F33, Pixels.dp(getContext(), 3)));
        refresh();
    }

    public boolean isUsable() {
        return usable;
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        refresh();
    }

    private void refresh() {
        if (icon == null) return;
        boolean inverted = usable && (isPressed() || isSelected());
        label.setTextColor(inverted ? NOIR : usable ? CRAIE : GRIS_INACTIF);
        icon.setColorFilter(inverted ? Pixels.ON_LIGHT : null);
        icon.setImageAlpha(usable ? 255 : 90);
    }
}
