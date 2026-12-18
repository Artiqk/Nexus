package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Une barre en segments carrés, remplie de gauche à droite (progression du HACK). */
public class SegmentBar extends View {

    private static final int SEGMENTS = 24;
    private static final float HEIGHT_DP = 18;
    private static final float GAP_DP = 2;
    /** Évite qu'un arrondi laisse le dernier segment vide à 100 %. */
    private static final float ROUNDING = 0.0001f;

    private final Paint paint = new Paint();
    private float progress;
    private int color = Palette.CRAIE;

    public SegmentBar(Context context) {
        super(context);
    }

    public void setProgress(float value) {
        float clamped = Math.max(0, Math.min(1, value));
        if (clamped == progress) return;
        progress = clamped;
        invalidate();
    }

    /** La couleur des segments remplis : blanc, ou rouge pour KILL. */
    public void setColor(int value) {
        if (color == value) return;
        color = value;
        invalidate();
    }

    public float progress() {
        return progress;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), HEIGHT_DP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float gap = Pixels.dp(getContext(), GAP_DP);
        float w = (getWidth() - gap * (SEGMENTS - 1)) / SEGMENTS;
        int filled = (int) Math.floor(progress * SEGMENTS + ROUNDING);
        for (int i = 0; i < SEGMENTS; i++) {
            paint.setColor(i < filled ? color : Palette.ACIER);
            float x = i * (w + gap);
            canvas.drawRect(x, 0, x + w, getHeight(), paint);
        }
    }
}
