package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;

/**
 * Le bouton unique SIMPLE / ADV des en-têtes : il montre l'affichage en cours, et un
 * toucher passe à l'autre avec un glitch. Un cadre fin, sans fond, pour rester discret.
 */
public class ModeButton extends GlitchTextView {

    private static final int CRAIE = 0xFFF1F3F4;
    private static final int NOIR = 0xFF000000;

    private final GradientDrawable box = new GradientDrawable();

    public ModeButton(Context context, Typeface pixel) {
        super(context);
        setIdle(false);
        setTypeface(pixel);
        setTextSize(18);
        setIncludeFontPadding(false);
        setGravity(Gravity.CENTER);
        setSingleLine(true);
        int h = Pixels.dp(context, 10);
        setPadding(h, Pixels.dp(context, 6), h, Pixels.dp(context, 6));
        setMinWidth(Pixels.dp(context, 78));
        setMinHeight(Pixels.dp(context, 36));
        box.setColor(0);
        setBackground(box);
        setInverted(false);
    }

    /** true : affichage simple en cours. */
    public void setMode(boolean simple) {
        setText(simple ? "SIMPLE" : "ADV");
        setContentDescription(simple ? "Simple display, tap for advanced" : "Advanced display, tap for simple");
    }

    /** Pendant les clignotements, le bouton s'inverse avec l'écran. */
    public void setInverted(boolean inverted) {
        int color = inverted ? NOIR : CRAIE;
        setTextColor(color);
        box.setStroke(Pixels.dp(getContext(), 1.5f), color);
    }
}
