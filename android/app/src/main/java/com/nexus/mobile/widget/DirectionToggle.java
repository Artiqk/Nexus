package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Le sens d'un échange (CLIPBOARD, TRANSFER) : deux cases collées, PHONE > PC et PC > PHONE.
 * La case choisie est pleine, l'autre seulement tracée. Un toucher sur l'autre case la choisit.
 */
public class DirectionToggle extends View {

    public interface Listener {
        void onChange(boolean toPhone);
    }

    public static final String TO_PC = "PHONE > PC";
    public static final String TO_PHONE = "PC > PHONE";

    private static final float WIDTH_DP = 200;
    private static final float HEIGHT_DP = 26;
    /** La zone de toucher dépasse le dessin, en haut et en bas. */
    private static final float TOUCH_HEIGHT_DP = 40;
    private static final float TEXT_DP = 15;
    private static final float LINE_DP = 1.5f;
    /** La version compacte, en bas de la page d'une commande (PAGE | DETAILS). */
    private static final float SMALL_WIDTH_DP = 132;
    private static final float SMALL_HEIGHT_DP = 22;
    private static final float SMALL_TEXT_DP = 13;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean toPhone;
    private String[] labels = {TO_PC, TO_PHONE};
    private String what = "Direction";
    private float widthDp = WIDTH_DP;
    private float heightDp = HEIGHT_DP;
    private boolean inverted;
    /** Toute la largeur donnée par le parent (\\LIVE | \\LOGS du Profiler). */
    private boolean wide;
    private Listener listener;

    public DirectionToggle(Context context, Typeface pixel) {
        super(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Pixels.dp(context, LINE_DP));
        text.setTypeface(pixel);
        text.setTextSize(Pixels.dp(context, TEXT_DP));
        text.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
        describe();
    }

    /** Un interrupteur PAGE | DETAILS, plus petit : left est l'état « faux ». */
    public static DirectionToggle small(Context context, Typeface pixel, String what, String left, String right) {
        DirectionToggle toggle = new DirectionToggle(context, pixel);
        toggle.labels = new String[]{left, right};
        toggle.what = what;
        toggle.widthDp = SMALL_WIDTH_DP;
        toggle.heightDp = SMALL_HEIGHT_DP;
        toggle.text.setTextSize(Pixels.dp(context, SMALL_TEXT_DP));
        toggle.describe();
        return toggle;
    }

    /** Deux onglets sur toute la largeur : left est l'état « faux ». */
    public static DirectionToggle wide(Context context, Typeface pixel, String what, String left, String right) {
        DirectionToggle toggle = small(context, pixel, what, left, right);
        toggle.wide = true;
        return toggle;
    }

    public void setListener(Listener value) {
        listener = value;
    }

    public boolean toPhone() {
        return toPhone;
    }

    public void setToPhone(boolean value) {
        toPhone = value;
        describe();
        invalidate();
    }

    /** Écran inversé pendant l'appui sur l'icône : noir sur blanc. */
    public void setInverted(boolean value) {
        inverted = value;
        invalidate();
    }

    private void describe() {
        setContentDescription(what + ": " + labels[toPhone ? 1 : 0]);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = wide ? MeasureSpec.getSize(widthSpec) : Pixels.dp(getContext(), widthDp);
        setMeasuredDimension(width, Pixels.dp(getContext(), TOUCH_HEIGHT_DP));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
        boolean right = event.getX() > getWidth() / 2f;
        if (right != toPhone) {
            setToPhone(right);
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (listener != null) listener.onChange(toPhone);
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int on = inverted ? Palette.NOIR : Palette.CRAIE;
        int off = inverted ? Palette.CRAIE : Palette.NOIR;
        float h = Pixels.dp(getContext(), heightDp);
        float top = (getHeight() - h) / 2f;
        float half = getWidth() / 2f;
        float inset = line.getStrokeWidth() / 2f;
        for (int i = 0; i < 2; i++) {
            boolean chosen = (i == 1) == toPhone;
            float left = i * half;
            fill.setColor(chosen ? on : off);
            canvas.drawRect(left, top, left + half, top + h, fill);
            line.setColor(on);
            canvas.drawRect(left + inset, top + inset, left + half - inset, top + h - inset, line);
            text.setColor(chosen ? off : on);
            canvas.drawText(labels[i], left + half / 2f, top + h / 2f - (text.descent() + text.ascent()) / 2f, text);
        }
    }
}
