package com.nexus.mobile.widget;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;

/**
 * Un rectangle aux angles en marche d'escalier, comme ceux des icônes
 * (« --coin » dans public/css/tokens.css).
 */
public class CoinDrawable extends Drawable {

    private final Paint paint = new Paint();
    private final Path path = new Path();
    private final int step;

    public CoinDrawable(int color, int step) {
        this.step = step;
        paint.setColor(color);
        paint.setAntiAlias(false);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        int s = step;
        path.reset();
        path.moveTo(b.left, b.top + s);
        path.lineTo(b.left + s, b.top + s);
        path.lineTo(b.left + s, b.top);
        path.lineTo(b.right - s, b.top);
        path.lineTo(b.right - s, b.top + s);
        path.lineTo(b.right, b.top + s);
        path.lineTo(b.right, b.bottom - s);
        path.lineTo(b.right - s, b.bottom - s);
        path.lineTo(b.right - s, b.bottom);
        path.lineTo(b.left + s, b.bottom);
        path.lineTo(b.left + s, b.bottom - s);
        path.lineTo(b.left, b.bottom - s);
        path.close();
    }

    @Override
    public void draw(Canvas canvas) {
        canvas.drawPath(path, paint);
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    /** Un fond qui change de couleur quand on appuie dessus. 0 = transparent. */
    public static StateListDrawable pressable(int normal, int pressed, int step) {
        StateListDrawable states = new StateListDrawable();
        Drawable down = new CoinDrawable(pressed, step);
        states.addState(new int[]{android.R.attr.state_pressed, android.R.attr.state_enabled}, down);
        states.addState(new int[]{android.R.attr.state_selected}, new CoinDrawable(pressed, step));
        states.addState(new int[]{}, normal == 0 ? new CoinDrawable(0, step) : new CoinDrawable(normal, step));
        states.setExitFadeDuration(0);
        return states;
    }
}
