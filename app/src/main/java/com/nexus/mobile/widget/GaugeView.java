package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.View;

/**
 * Une jauge du HUD, style terminal : libellé, valeur en grand, barre en segments de pixels
 * et historique des dernières mesures en colonnes. Rouge au-delà du seuil d'alerte.
 */
public class GaugeView extends View {

    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int ACIER = 0xFF343A3F;
    private static final int ALERTE = 0xFFFF0000;
    private static final int SEGMENTS = 24;
    private static final int HISTORY = 60;

    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint unit = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint block = new Paint();
    private final float[] history = new float[HISTORY];
    private final String name;
    private final float danger;
    private int count;
    private float level = -1;
    private String value = "--";
    private String detail = "";

    /** danger : part (0 à 1) au-delà de laquelle la jauge passe au rouge. */
    public GaugeView(Context context, String name, float danger, Typeface pixel, Typeface mono) {
        super(context);
        this.name = name;
        this.danger = danger;
        label.setTypeface(pixel);
        label.setColor(BRUME);
        label.setTextSize(Pixels.dp(context, 22));
        big.setTypeface(mono);
        big.setColor(CRAIE);
        big.setTextSize(Pixels.dp(context, 30));
        unit.setTypeface(mono);
        unit.setColor(BRUME);
        unit.setTextSize(Pixels.dp(context, 12));
    }

    /** level : 0 à 1, ou négatif si inconnu (la barre reste vide). */
    public void set(float level, String value, String detail) {
        this.level = level;
        this.value = value;
        this.detail = detail;
        System.arraycopy(history, 1, history, 0, HISTORY - 1);
        history[HISTORY - 1] = Math.max(0, level);
        count = Math.min(HISTORY, count + 1);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), 128));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int dot = Math.max(2, Pixels.dp(getContext(), 2));
        boolean hot = level >= danger;
        float top = label.getTextSize();
        canvas.drawText(name, 0, top, label);
        big.setColor(hot ? ALERTE : CRAIE);
        float valueWidth = big.measureText(value);
        canvas.drawText(value, w - valueWidth, top + Pixels.dp(getContext(), 4), big);
        canvas.drawText(detail, 0, top + unit.getTextSize() * 1.6f, unit);

        // Barre en segments
        float barTop = top + Pixels.dp(getContext(), 22);
        int barHeight = Pixels.dp(getContext(), 14);
        float gap = dot;
        float segment = (w - gap * (SEGMENTS - 1)) / SEGMENTS;
        int lit = level < 0 ? 0 : Math.round(level * SEGMENTS);
        for (int i = 0; i < SEGMENTS; i++) {
            boolean on = i < lit;
            block.setColor(!on ? ACIER : i >= danger * SEGMENTS ? ALERTE : CRAIE);
            float x = i * (segment + gap);
            canvas.drawRect(x, barTop, x + segment, barTop + barHeight, block);
        }

        // Historique : une colonne de pixels par mesure
        float histTop = barTop + barHeight + Pixels.dp(getContext(), 10);
        float histHeight = getHeight() - histTop - dot;
        float column = w / (float) HISTORY;
        block.setColor(ACIER);
        canvas.drawRect(0, getHeight() - dot, w, getHeight(), block);
        for (int i = HISTORY - count; i < HISTORY; i++) {
            float h = Math.max(dot, Math.round(history[i] * histHeight / dot) * dot);
            block.setColor(history[i] >= danger ? ALERTE : BRUME);
            float x = i * column;
            canvas.drawRect(x, getHeight() - dot - h, x + Math.max(dot, column - dot), getHeight() - dot, block);
        }
    }
}
