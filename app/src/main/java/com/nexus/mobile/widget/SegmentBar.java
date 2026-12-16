package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Une barre en segments carrés, remplie de gauche à droite (progression du HACK). */
public class SegmentBar extends View {

    private static final int SEGMENTS = 24;
    private static final int FULL = 0xFFF1F3F4;

    private final Paint paint = new Paint();
    private float progress;

    public SegmentBar(Context context) {
        super(context);
    }

    public void setProgress(float value) {
        float clamped = Math.max(0, Math.min(1, value));
        if (clamped == progress) return;
        progress = clamped;
        invalidate();
    }

    public float progress() {
        return progress;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), 18));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float gap = Pixels.dp(getContext(), 2);
        float w = (getWidth() - gap * (SEGMENTS - 1)) / SEGMENTS;
        int filled = (int) Math.floor(progress * SEGMENTS + 0.0001f);
        for (int i = 0; i < SEGMENTS; i++) {
            paint.setColor(i < filled ? FULL : Hex.ACIER);
            float x = i * (w + gap);
            canvas.drawRect(x, 0, x + w, getHeight(), paint);
        }
    }
}
