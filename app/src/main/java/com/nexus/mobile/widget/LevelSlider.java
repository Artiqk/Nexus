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

    public interface Listener {
        void onLevel(int level);
    }

    private static final int SEGMENTS = 20;

    private final Paint block = new Paint();
    private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path marker = new Path();
    private int level = DEFAULT_LEVEL;
    /** Niveau actuel du PC, ou -1 s'il n'est pas (encore) connu. */
    private int current = -1;
    private boolean inverted;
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

    public void setLevel(int value) {
        level = Math.max(0, Math.min(MAX, Math.round(value / (float) STEP) * STEP));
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
        setContentDescription("Volume " + level + " percent, drag to change");
    }

    private float left() {
        return Pixels.dp(getContext(), SIDE_DP);
    }

    private float barTop() {
        return Pixels.dp(getContext(), BAR_TOP_DP);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), HEIGHT_DP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int main = inverted ? Palette.NOIR : Palette.CRAIE;
        int off = inverted ? Palette.ACIER_SUR_BLANC : Palette.ACIER;
        big.setColor(main);
        canvas.drawText(level + "%", getWidth() / 2f, Pixels.dp(getContext(), BIG_BASELINE_DP), big);

        float x0 = left();
        float w = getWidth() - 2 * x0;
        float gap = Pixels.dp(getContext(), GAP_DP);
        float sw = (w - gap * (SEGMENTS - 1)) / SEGMENTS;
        float top = barTop();
        float h = Pixels.dp(getContext(), BAR_DP);
        int filled = level / STEP;
        for (int i = 0; i < SEGMENTS; i++) {
            block.setColor(i < filled ? main : off);
            float x = x0 + i * (sw + gap);
            canvas.drawRect(x, top, x + sw, top + h, block);
        }

        // Le niveau actuel du PC : un petit triangle rouge au-dessus de la barre
        if (current >= 0) {
            float mx = x0 + w * current / (float) MAX;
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
            float tx = Math.max(0, Math.min(getWidth() - tw, mx - tw / 2));
            canvas.drawText(now, tx, top - Pixels.dp(getContext(), NOW_BASELINE_DP), small);
        }

        small.setColor(inverted ? Palette.ENCRE_DOUCE : Palette.BRUME);
        float y = top + h + Pixels.dp(getContext(), SCALE_BELOW_DP);
        canvas.drawText("0", x0, y, small);
        String half = String.valueOf(MAX / 2);
        canvas.drawText(half, x0 + w / 2 - small.measureText(half) / 2, y, small);
        String all = String.valueOf(MAX);
        canvas.drawText(all, x0 + w - small.measureText(all), y, small);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                // fall through
            case MotionEvent.ACTION_MOVE: {
                float w = getWidth() - 2 * left();
                int next = Math.round(Math.max(0, Math.min(1, (event.getX() - left()) / w)) * (MAX / STEP)) * STEP;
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
