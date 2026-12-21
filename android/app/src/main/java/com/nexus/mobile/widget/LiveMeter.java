package com.nexus.mobile.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.View;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Une jauge en direct du PROFILER : le nom, un détail, l'historique des 20 dernières
 * mesures en petites barres, la valeur en grand, et dessous une barre en segments.
 */
public class LiveMeter extends View {

    // Tailles, en dp
    private static final float TITLE_DP = 24;
    private static final float BIG_DP = 32;
    private static final float SMALL_DP = 11;
    private static final float HEIGHT_DP = 62;
    private static final float BAR_TOP_DP = 44;
    private static final float BAR_DP = 12;
    /** La ligne du nom et de la valeur, au-dessus de la barre. */
    private static final float BASELINE_ABOVE_BAR_DP = 10;
    private static final float DETAIL_X_DP = 66;
    private static final float VALUE_GAP_DP = 12;
    private static final float HISTORY_WIDTH_DP = 104;
    private static final float DETAIL_GAP_DP = 10;
    private static final float HISTORY_HEIGHT_DP = 16;
    /** Une mesure inconnue : une barre minuscule ; connue : au moins un peu plus. */
    private static final float UNKNOWN_DP = 1;
    private static final float MIN_BAR_DP = 2;
    private static final float HISTORY_GAP_DP = 1.5f;
    private static final float GAP_DP = 2;
    /** Évite qu'un arrondi remplisse un segment de trop. */
    private static final float ROUNDING = 0.0001f;

    private static final int HISTORY = 20;
    private static final int SEGMENTS = 24;

    /** « 31.4 Mb/s » : le nombre, ses décimales, puis l'unité. */
    private static final Pattern NUMBER = Pattern.compile("(\\d+(?:\\.(\\d+))?)(\\D*)");

    private final String name;
    private final float[] history = new float[HISTORY];
    private int samples;
    private float level = -1;
    private String value = "--";
    /** La mesure d'avant : la barre et le nombre en partent, glide va de 0 à 1. */
    private float oldLevel = -1;
    private String oldValue = value;
    private float glide = 1;
    private ValueAnimator run;
    private String detail = "";
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint block = new Paint();

    public LiveMeter(Context context, String name, Typeface pixel, Typeface mono) {
        super(context);
        this.name = name;
        title.setTypeface(pixel);
        title.setColor(Palette.CRAIE);
        title.setTextSize(Pixels.dp(context, TITLE_DP));
        big.setTypeface(pixel);
        big.setColor(Palette.CRAIE);
        big.setTextSize(Pixels.dp(context, BIG_DP));
        big.setTextAlign(Paint.Align.RIGHT);
        small.setTypeface(mono);
        small.setColor(Palette.BRUME);
        small.setTextSize(Pixels.dp(context, SMALL_DP));
        setContentDescription(name);
    }

    /** Une nouvelle mesure. level de 0 à 1, ou négatif si inconnue. */
    public void set(float newLevel, String newValue, String newDetail) {
        if (run != null) run.end();
        oldLevel = level;
        oldValue = value;
        level = newLevel;
        value = newValue;
        detail = newDetail == null ? "" : newDetail;
        System.arraycopy(history, 1, history, 0, HISTORY - 1);
        history[HISTORY - 1] = newLevel;
        samples = Math.min(HISTORY, samples + 1);
        setContentDescription(name + " " + value + (detail.isEmpty() ? "" : ", " + detail));
        if (!Pixels.calm(getContext())) {
            run = ValueAnimator.ofFloat(0, 1).setDuration(Timing.METER_MS);
            run.setInterpolator(Timing.IN_OUT);
            run.addUpdateListener(a -> {
                glide = (float) a.getAnimatedValue();
                invalidate();
            });
            run.start();
        }
        invalidate();
    }

    /** Le nombre entre l'ancienne mesure et la nouvelle ; la nouvelle tout de suite si l'unité change ou s'il manque. */
    private String counted() {
        if (glide >= 1) return value;
        Matcher a = NUMBER.matcher(oldValue);
        Matcher b = NUMBER.matcher(value);
        if (!a.matches() || !b.matches() || !a.group(3).equals(b.group(3))) return value;
        float from = Float.parseFloat(a.group(1));
        float to = Float.parseFloat(b.group(1));
        int decimals = b.group(2) == null ? 0 : b.group(2).length();
        return String.format(Locale.ROOT, "%." + decimals + "f", from + (to - from) * glide) + b.group(3);
    }

    public float level() {
        return level;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), HEIGHT_DP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float barTop = Pixels.dp(getContext(), BAR_TOP_DP);
        float barH = Pixels.dp(getContext(), BAR_DP);
        float base = barTop - Pixels.dp(getContext(), BASELINE_ABOVE_BAR_DP);

        canvas.drawText(name, 0, base, title);
        float detailX = Pixels.dp(getContext(), DETAIL_X_DP);
        canvas.drawText(detail, detailX, base, small);
        canvas.drawText(counted(), w, base, big);

        // Historique : 20 petites barres entre le détail et la valeur
        float valueLeft = w - big.measureText(value) - Pixels.dp(getContext(), VALUE_GAP_DP);
        float histW = Pixels.dp(getContext(), HISTORY_WIDTH_DP);
        float histLeft = valueLeft - histW;
        float detailRight = detailX + small.measureText(detail) + Pixels.dp(getContext(), DETAIL_GAP_DP);
        if (histLeft > detailRight) {
            float step = histW / HISTORY;
            float maxH = Pixels.dp(getContext(), HISTORY_HEIGHT_DP);
            // Tout l'historique glisse d'un cran vers la gauche, la nouvelle barre entre à droite
            float shift = (1 - glide) * step;
            canvas.save();
            canvas.clipRect(histLeft, 0, histLeft + histW, base);
            for (int i = HISTORY - samples; i < HISTORY; i++) {
                float v = history[i];
                float h = v < 0 ? Pixels.dp(getContext(), UNKNOWN_DP) : Math.max(Pixels.dp(getContext(), MIN_BAR_DP), v * maxH);
                block.setColor(i == HISTORY - 1 ? Palette.CRAIE : Palette.BRUME);
                float x = histLeft + i * step + shift;
                canvas.drawRect(x, base - h, x + step - Pixels.dp(getContext(), HISTORY_GAP_DP), base, block);
            }
            canvas.restore();
        }

        // La barre en segments
        float gap = Pixels.dp(getContext(), GAP_DP);
        float segW = (w - gap * (SEGMENTS - 1)) / SEGMENTS;
        float shown = level < 0 || oldLevel < 0 ? level : oldLevel + (level - oldLevel) * glide;
        int filled = shown < 0 ? 0 : (int) Math.ceil(Math.min(1, shown) * SEGMENTS - ROUNDING);
        for (int i = 0; i < SEGMENTS; i++) {
            block.setColor(i < filled ? Palette.CRAIE : Palette.ACIER);
            float x = i * (segW + gap);
            canvas.drawRect(x, barTop, x + segW, barTop + barH, block);
        }
    }
}
