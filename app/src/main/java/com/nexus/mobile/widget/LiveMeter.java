package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.View;

/**
 * Une jauge en direct du PROFILER : le nom, un détail, l'historique des 20 dernières
 * mesures en petites barres, la valeur en grand, et dessous une barre en segments.
 */
public class LiveMeter extends View {

    private static final int HISTORY = 20;
    private static final int SEGMENTS = 24;
    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;

    private final String name;
    private final float[] history = new float[HISTORY];
    private int samples;
    private float level = -1;
    private String value = "--";
    private String detail = "";
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint block = new Paint();

    public LiveMeter(Context context, String name, Typeface pixel, Typeface mono) {
        super(context);
        this.name = name;
        title.setTypeface(pixel);
        title.setColor(CRAIE);
        title.setTextSize(Pixels.dp(context, 24));
        big.setTypeface(pixel);
        big.setColor(CRAIE);
        big.setTextSize(Pixels.dp(context, 32));
        big.setTextAlign(Paint.Align.RIGHT);
        small.setTypeface(mono);
        small.setColor(BRUME);
        small.setTextSize(Pixels.dp(context, 11));
        setContentDescription(name);
    }

    /** Une nouvelle mesure. level de 0 à 1, ou négatif si inconnue. */
    public void set(float newLevel, String newValue, String newDetail) {
        level = newLevel;
        value = newValue;
        detail = newDetail == null ? "" : newDetail;
        System.arraycopy(history, 1, history, 0, HISTORY - 1);
        history[HISTORY - 1] = newLevel;
        samples = Math.min(HISTORY, samples + 1);
        setContentDescription(name + " " + value + (detail.isEmpty() ? "" : ", " + detail));
        invalidate();
    }

    public float level() {
        return level;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), 62));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float barTop = Pixels.dp(getContext(), 44);
        float barH = Pixels.dp(getContext(), 12);
        float base = barTop - Pixels.dp(getContext(), 10);

        canvas.drawText(name, 0, base, title);
        float detailX = Pixels.dp(getContext(), 66);
        canvas.drawText(detail, detailX, base, small);
        canvas.drawText(value, w, base, big);

        // Historique : 20 petites barres entre le détail et la valeur
        float valueLeft = w - big.measureText(value) - Pixels.dp(getContext(), 12);
        float histW = Pixels.dp(getContext(), 104);
        float histLeft = valueLeft - histW;
        float detailRight = detailX + small.measureText(detail) + Pixels.dp(getContext(), 10);
        if (histLeft > detailRight) {
            float step = histW / HISTORY;
            float maxH = Pixels.dp(getContext(), 16);
            for (int i = HISTORY - samples; i < HISTORY; i++) {
                float v = history[i];
                float h = v < 0 ? Pixels.dp(getContext(), 1) : Math.max(Pixels.dp(getContext(), 2), v * maxH);
                block.setColor(i == HISTORY - 1 ? CRAIE : BRUME);
                float x = histLeft + i * step;
                canvas.drawRect(x, base - h, x + step - Pixels.dp(getContext(), 1.5f), base, block);
            }
        }

        // La barre en segments
        float gap = Pixels.dp(getContext(), 2);
        float segW = (w - gap * (SEGMENTS - 1)) / SEGMENTS;
        int filled = level < 0 ? 0 : (int) Math.ceil(Math.min(1, level) * SEGMENTS - 0.0001f);
        for (int i = 0; i < SEGMENTS; i++) {
            block.setColor(i < filled ? CRAIE : Hex.ACIER);
            float x = i * (segW + gap);
            canvas.drawRect(x, barTop, x + segW, barTop + barH, block);
        }
    }
}
