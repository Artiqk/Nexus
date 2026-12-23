package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Le curseur de VOLUME : la valeur en grand, 20 segments (pas de 5 %), un repère rouge pour
 * le niveau actuel du PC, et l'échelle 0 / 50 / 100. On glisse (ou on touche) pour choisir.
 */
public class LevelSlider extends View {

    // Niveaux : de 0 à 100 %, par pas de 5 (un segment de la barre par pas)
    private static final int MAX = 100;
    private static final int STEP = 5;
    private static final int DEFAULT_LEVEL = 50;
    // Tailles, en dp
    private static final float BIG_DP = 58;
    private static final float SMALL_DP = 11;
    private static final float SIDE_DP = 4;
    private static final float BAR_TOP_DP = 86;
    private static final float HEIGHT_DP = 140;
    private static final float BIG_BASELINE_DP = 50;
    private static final float GAP_DP = 3;
    private static final float BAR_DP = 30;
    private static final float MARKER_HALF_DP = 6;
    private static final float MARKER_TOP_DP = 11;
    private static final float MARKER_TIP_DP = 3;
    private static final float NOW_BASELINE_DP = 15;
    private static final float SCALE_BELOW_DP = 16;

    // Sous l'hexagone (beside) : le nombre et « now » de part et d'autre de sa pointe
    private static final float BESIDE_BIG_DP = 48;
    private static final float BESIDE_BASELINE_DP = 38;
    private static final float BESIDE_BAR_TOP_DP = 48;
    private static final float BESIDE_HEIGHT_DP = 96;
    /** Ce que le curseur prend à la place de l'hexagone, de chaque côté de sa pointe. */
    public static final int BESIDE_OVERLAP_DP = 34;

    public interface Listener {
        void onLevel(int level);
    }

    private static final int SEGMENTS = 20;

    private final Paint block = new Paint();
    private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path marker = new Path();
    private int level = DEFAULT_LEVEL;
    /** VOLUME : 0 à 100 %, par 5. La minuterie d'alimentation : 5 à 180 MIN, par 5. */
    private int min = 0;
    private int max = MAX;
    private int step = STEP;
    private String unit = "%";
    private String name = "Volume";
    /** Niveau actuel du PC, ou -1 s'il n'est pas (encore) connu. */
    private int current = -1;
    private boolean inverted;
    private boolean beside;
    private Listener listener;

    public LevelSlider(Context context, Typeface pixel, Typeface mono) {
        super(context);
        big.setTypeface(pixel);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTextSize(Pixels.dp(context, BIG_DP));
        small.setTypeface(mono);
        small.setTextSize(Pixels.dp(context, SMALL_DP));
        setClickable(true);
        updateDescription();
    }

    public void setListener(Listener value) {
        listener = value;
    }

    /** Page d'une commande : remonte de chaque côté de la pointe de l'hexagone, qui reste au centre de l'écran. */
    public LevelSlider beside() {
        beside = true;
        big.setTextAlign(Paint.Align.LEFT);
        big.setTextSize(Pixels.dp(getContext(), BESIDE_BIG_DP));
        return this;
    }

    /** Change l'échelle (la minuterie) ; unit s'affiche après le nombre, name sert à la lecture d'écran. */
    public void setRange(int from, int to, int by, String suffix, String spoken, float bigDp) {
        min = from;
        max = to;
        step = by;
        unit = suffix;
        name = spoken;
        big.setTextSize(Pixels.dp(getContext(), bigDp));
        setLevel(level);
    }

    public void setLevel(int value) {
        level = Math.max(min, Math.min(max, min + Math.round((value - min) / (float) step) * step));
        updateDescription();
        invalidate();
    }

    public int level() {
        return level;
    }

    public void setCurrent(int value) {
        current = value;
        invalidate();
    }

    /** Pendant les clignotements, le curseur s'inverse avec l'écran. */
    public void setInverted(boolean value) {
        inverted = value;
        invalidate();
    }

    private void updateDescription() {
        setContentDescription(name + " " + level + ("%".equals(unit) ? " percent" : " minutes") + ", drag to change");
    }

    private float left() {
        return Pixels.dp(getContext(), SIDE_DP);
    }

    private float barTop() {
        return Pixels.dp(getContext(), beside ? BESIDE_BAR_TOP_DP : BAR_TOP_DP);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), beside ? BESIDE_HEIGHT_DP : HEIGHT_DP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int main = inverted ? Palette.NOIR : Palette.CRAIE;
        int off = inverted ? Palette.ACIER_SUR_BLANC : Palette.ACIER;
        big.setColor(main);
        float x0 = left();
        canvas.drawText(level + unit, beside ? x0 : getWidth() / 2f, Pixels.dp(getContext(), beside ? BESIDE_BASELINE_DP : BIG_BASELINE_DP), big);

        float w = getWidth() - 2 * x0;
        float gap = Pixels.dp(getContext(), GAP_DP);
        float sw = (w - gap * (SEGMENTS - 1)) / SEGMENTS;
        float top = barTop();
        float h = Pixels.dp(getContext(), BAR_DP);
        int filled = Math.round(SEGMENTS * (level - min) / (float) (max - min));
        for (int i = 0; i < SEGMENTS; i++) {
            block.setColor(i < filled ? main : off);
            float x = x0 + i * (sw + gap);
            canvas.drawRect(x, top, x + sw, top + h, block);
        }

        // Le niveau actuel du PC : un petit triangle rouge au-dessus de la barre
        if (current >= 0) {
            float mx = x0 + w * (current - min) / (float) (max - min);
            float s = Pixels.dp(getContext(), MARKER_HALF_DP);
            marker.reset();
            marker.moveTo(mx - s, top - Pixels.dp(getContext(), MARKER_TOP_DP));
            marker.lineTo(mx + s, top - Pixels.dp(getContext(), MARKER_TOP_DP));
            marker.lineTo(mx, top - Pixels.dp(getContext(), MARKER_TIP_DP));
            marker.close();
            block.setColor(Palette.ALERTE_TEXTE);
            canvas.drawPath(marker, block);
            String now = "now " + current + "%";
            small.setColor(Palette.ALERTE_TEXTE);
            float tw = small.measureText(now);
            float tx = beside ? getWidth() - x0 - tw : Math.max(0, Math.min(getWidth() - tw, mx - tw / 2));
            canvas.drawText(now, tx, top - Pixels.dp(getContext(), NOW_BASELINE_DP), small);
        }

        small.setColor(inverted ? Palette.ENCRE_DOUCE : Palette.BRUME);
        float y = top + h + Pixels.dp(getContext(), SCALE_BELOW_DP);
        canvas.drawText(String.valueOf(min), x0, y, small);
        if (min == 0) {
            String half = String.valueOf(max / 2);
            canvas.drawText(half, x0 + w / 2 - small.measureText(half) / 2, y, small);
        }
        String all = String.valueOf(max);
        canvas.drawText(all, x0 + w - small.measureText(all), y, small);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Au-dessus de la barre, c'est l'hexagone qu'on touche
                if (beside && event.getY() < barTop() - Pixels.dp(getContext(), MARKER_TOP_DP)) return false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                // fall through
            case MotionEvent.ACTION_MOVE: {
                float w = getWidth() - 2 * left();
                int next = min + Math.round(Math.max(0, Math.min(1, (event.getX() - left()) / w)) * ((max - min) / (float) step)) * step;
                if (next != level) {
                    level = next;
                    updateDescription();
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    invalidate();
                    if (listener != null) listener.onLevel(level);
                }
                return true;
            }
            default:
                return true;
        }
    }
}
