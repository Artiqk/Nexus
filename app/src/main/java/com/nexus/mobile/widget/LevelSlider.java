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

    public interface Listener {
        void onLevel(int level);
    }

    private static final int SEGMENTS = 20;
    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int ALERTE_TEXTE = 0xFFFF7A70;

    private final Paint block = new Paint();
    private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path marker = new Path();
    private int level = 50;
    /** Niveau actuel du PC, ou -1 s'il n'est pas (encore) connu. */
    private int current = -1;
    private boolean inverted;
    private Listener listener;

    public LevelSlider(Context context, Typeface pixel, Typeface mono) {
        super(context);
        big.setTypeface(pixel);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTextSize(Pixels.dp(context, 58));
        small.setTypeface(mono);
        small.setTextSize(Pixels.dp(context, 11));
        setClickable(true);
        updateDescription();
    }

    public void setListener(Listener value) {
        listener = value;
    }

    public void setLevel(int value) {
        level = Math.max(0, Math.min(100, Math.round(value / 5f) * 5));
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
        return Pixels.dp(getContext(), 4);
    }

    private float barTop() {
        return Pixels.dp(getContext(), 86);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), 140));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int main = inverted ? 0xFF000000 : CRAIE;
        int off = inverted ? 0xFFC9CED1 : Hex.ACIER;
        big.setColor(main);
        canvas.drawText(level + "%", getWidth() / 2f, Pixels.dp(getContext(), 50), big);

        float x0 = left();
        float w = getWidth() - 2 * x0;
        float gap = Pixels.dp(getContext(), 3);
        float sw = (w - gap * (SEGMENTS - 1)) / SEGMENTS;
        float top = barTop();
        float h = Pixels.dp(getContext(), 30);
        int filled = level / 5;
        for (int i = 0; i < SEGMENTS; i++) {
            block.setColor(i < filled ? main : off);
            float x = x0 + i * (sw + gap);
            canvas.drawRect(x, top, x + sw, top + h, block);
        }

        // Le niveau actuel du PC : un petit triangle rouge au-dessus de la barre
        if (current >= 0) {
            float mx = x0 + w * current / 100f;
            float s = Pixels.dp(getContext(), 6);
            marker.reset();
            marker.moveTo(mx - s, top - Pixels.dp(getContext(), 11));
            marker.lineTo(mx + s, top - Pixels.dp(getContext(), 11));
            marker.lineTo(mx, top - Pixels.dp(getContext(), 3));
            marker.close();
            block.setColor(ALERTE_TEXTE);
            canvas.drawPath(marker, block);
            String now = "now " + current + "%";
            small.setColor(ALERTE_TEXTE);
            float tw = small.measureText(now);
            float tx = Math.max(0, Math.min(getWidth() - tw, mx - tw / 2));
            canvas.drawText(now, tx, top - Pixels.dp(getContext(), 15), small);
        }

        small.setColor(inverted ? 0xFF4D565C : BRUME);
        float y = top + h + Pixels.dp(getContext(), 16);
        canvas.drawText("0", x0, y, small);
        String half = "50";
        canvas.drawText(half, x0 + w / 2 - small.measureText(half) / 2, y, small);
        String all = "100";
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
                int next = Math.round(Math.max(0, Math.min(1, (event.getX() - left()) / w)) * 20) * 5;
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
