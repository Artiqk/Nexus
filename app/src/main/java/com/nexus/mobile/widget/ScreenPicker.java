package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Le choix des écrans pour SCREENSHOT : un petit hexagone numéroté par écran, rempli de
 * blanc quand il est choisi, et « SCREENS » dessous. Il en reste toujours au moins un :
 * toucher le dernier choisi est refusé (Listener.onRefused).
 */
public class ScreenPicker extends View {

    public interface Listener {
        /** Le choix a changé : « 1,2 », ou « 2 ». */
        void onChange(String screens);

        /** On a voulu retirer le dernier écran choisi. */
        void onRefused();
    }

    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int NOIR = 0xFF000000;
    private static final int ENCRE_DOUCE = 0xFF4D565C;

    private final float r;
    private final float gap;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint number = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint caption = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private boolean[] chosen = new boolean[0];
    private boolean inverted;
    private Listener listener;

    public ScreenPicker(Context context, Typeface pixel) {
        super(context);
        r = Pixels.dp(context, 17);
        gap = Pixels.dp(context, 20);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Pixels.dp(context, 1.5f));
        number.setTypeface(pixel);
        number.setTextSize(Pixels.dp(context, 22));
        number.setTextAlign(Paint.Align.CENTER);
        caption.setTypeface(pixel);
        caption.setTextSize(Pixels.dp(context, 14));
        caption.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
    }

    public void setListener(Listener value) {
        listener = value;
    }

    /** count écrans ; selection « 1,2 » (null ou vide : tous). */
    public void set(int count, String selection) {
        chosen = new boolean[Math.max(0, count)];
        boolean any = false;
        if (selection != null && !selection.isEmpty()) {
            for (String part : selection.split(",")) {
                try {
                    int n = Integer.parseInt(part.trim());
                    if (n >= 1 && n <= count) {
                        chosen[n - 1] = true;
                        any = true;
                    }
                } catch (NumberFormatException ignored) {
                    // Un choix ancien illisible : on repart de tous les écrans
                }
            }
        }
        if (!any) for (int i = 0; i < chosen.length; i++) chosen[i] = true;
        updateDescription();
        requestLayout();
        invalidate();
    }

    public int count() {
        return chosen.length;
    }

    /** « 1,2 » ; vide si tous les écrans sont choisis (la capture par défaut). */
    public String selection() {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < chosen.length; i++) if (chosen[i]) parts.add(String.valueOf(i + 1));
        if (parts.size() == chosen.length) return "";
        return android.text.TextUtils.join(",", parts);
    }

    public void setInverted(boolean value) {
        inverted = value;
        invalidate();
    }

    private float hexWidth() {
        return r * (float) Math.sqrt(3);
    }

    private float startX() {
        float total = chosen.length * hexWidth() + Math.max(0, chosen.length - 1) * gap;
        return (getWidth() - total) / 2f + hexWidth() / 2f;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int height = (int) Math.ceil(2 * r + Pixels.dp(getContext(), 22));
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), resolveSize(height, heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int on = inverted ? NOIR : CRAIE;
        int off = inverted ? ENCRE_DOUCE : BRUME;
        float cy = r + Pixels.dp(getContext(), 1);
        float x0 = startX();
        for (int i = 0; i < chosen.length; i++) {
            float cx = x0 + i * (hexWidth() + gap);
            if (chosen[i]) {
                fill.setColor(on);
                canvas.drawPath(Hex.outline(cx, cy, r), fill);
            }
            line.setColor(chosen[i] ? on : off);
            canvas.drawPath(Hex.outline(cx, cy, r), line);
            number.setColor(chosen[i] ? (inverted ? CRAIE : NOIR) : off);
            canvas.drawText(String.valueOf(i + 1), cx, cy - (number.descent() + number.ascent()) / 2, number);
        }
        caption.setColor(off);
        canvas.drawText("SCREENS", getWidth() / 2f, 2 * r + Pixels.dp(getContext(), 18), caption);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) return true;
        if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
        float x0 = startX();
        for (int i = 0; i < chosen.length; i++) {
            float cx = x0 + i * (hexWidth() + gap);
            if (Math.abs(event.getX() - cx) <= hexWidth() / 2 + gap / 2) {
                toggle(i);
                return true;
            }
        }
        return true;
    }

    /** Change l'écran i (à partir de 0), sauf s'il est le dernier choisi. */
    public void toggle(int i) {
        if (i < 0 || i >= chosen.length) return;
        if (chosen[i]) {
            int count = 0;
            for (boolean c : chosen) if (c) count++;
            if (count == 1) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                if (listener != null) listener.onRefused();
                return;
            }
        }
        chosen[i] = !chosen[i];
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        updateDescription();
        invalidate();
        if (listener != null) listener.onChange(selection());
    }

    private void updateDescription() {
        StringBuilder text = new StringBuilder("Screens to capture: ");
        boolean first = true;
        for (int i = 0; i < chosen.length; i++) {
            if (!chosen[i]) continue;
            if (!first) text.append(", ");
            text.append(i + 1);
            first = false;
        }
        setContentDescription(text.toString().toLowerCase(Locale.ROOT));
    }
}
