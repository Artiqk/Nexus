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

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean toPhone;
    private boolean inverted;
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
        setContentDescription("Direction: " + (toPhone ? TO_PHONE : TO_PC));
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(Pixels.dp(getContext(), WIDTH_DP), Pixels.dp(getContext(), TOUCH_HEIGHT_DP));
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
        float h = Pixels.dp(getContext(), HEIGHT_DP);
        float top = (getHeight() - h) / 2f;
        float half = getWidth() / 2f;
        float inset = line.getStrokeWidth() / 2f;
        String[] labels = {TO_PC, TO_PHONE};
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
