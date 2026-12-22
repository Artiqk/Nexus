package com.nexus.mobile.widget;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Lignes de balayage très discrètes, posées par-dessus tout l'écran. Invisibles sur le
 * noir, elles donnent un grain d'écran cathodique aux zones claires.
 */
public class Scanlines extends Drawable {

    private final Paint paint = new Paint();
    private final int gap;
    private final int line;

    public Scanlines(int gap) {
        this(gap, 1, Palette.BALAYAGE);
    }

    public Scanlines(int gap, int line, int color) {
        this.gap = Math.max(2, gap);
        this.line = line;
        paint.setColor(color);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        for (int y = b.top; y < b.bottom; y += gap) canvas.drawRect(b.left, y, b.right, y + line, paint);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
