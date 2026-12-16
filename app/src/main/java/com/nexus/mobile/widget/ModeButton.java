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

    private static final float TEXT_SP = 18;
    private static final float PAD_X_DP = 10;
    private static final float PAD_Y_DP = 6;
    private static final float MIN_WIDTH_DP = 78;
    private static final float MIN_HEIGHT_DP = 36;
    private static final float STROKE_DP = 1.5f;


    private final GradientDrawable box = new GradientDrawable();

    public ModeButton(Context context, Typeface pixel) {
        super(context);
        setIdle(false);
        setTypeface(pixel);
        setTextSize(TEXT_SP);
        setIncludeFontPadding(false);
        setGravity(Gravity.CENTER);
        setSingleLine(true);
        int h = Pixels.dp(context, PAD_X_DP);
        setPadding(h, Pixels.dp(context, PAD_Y_DP), h, Pixels.dp(context, PAD_Y_DP));
        setMinWidth(Pixels.dp(context, MIN_WIDTH_DP));
        setMinHeight(Pixels.dp(context, MIN_HEIGHT_DP));
        box.setColor(Palette.TRANSPARENT);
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
        int color = inverted ? Palette.NOIR : Palette.CRAIE;
        setTextColor(color);
        box.setStroke(Pixels.dp(getContext(), STROKE_DP), color);
    }
}
