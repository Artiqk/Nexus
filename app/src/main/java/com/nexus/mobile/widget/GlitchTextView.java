package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.widget.TextView;

import java.util.Random;

/**
 * Un titre qui « décroche » de temps en temps : le texte se découpe en bandes décalées
 * pendant un quart de seconde, avec un fantôme gris. Coupé si les animations le sont.
 */
public class GlitchTextView extends TextView {

    private static final long LENGTH = 260;

    private final Random random = new Random();
    private final Runnable next = this::glitch;
    private long until;
    private boolean idle = true;

    public GlitchTextView(Context context) {
        super(context);
    }

    public GlitchTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /** true : glitch de temps en temps tout seul. false : seulement sur appel de glitch(). */
    public void setIdle(boolean value) {
        idle = value;
        removeCallbacks(next);
        if (value && isAttachedToWindow()) schedule();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (idle) schedule();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(next);
        super.onDetachedFromWindow();
    }

    private void schedule() {
        postDelayed(next, 2500 + random.nextInt(5000));
    }

    /** Déclenche un glitch maintenant, par exemple quand une commande aboutit. */
    public void glitch() {
        removeCallbacks(next);
        if (!Pixels.calm(getContext())) {
            until = SystemClock.uptimeMillis() + LENGTH;
            postInvalidateOnAnimation();
        }
        if (idle) schedule();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (SystemClock.uptimeMillis() > until) {
            super.onDraw(canvas);
            return;
        }
        int width = getWidth();
        int height = getHeight();
        int unit = Math.max(2, Pixels.dp(getContext(), 2));
        int jitter = unit * 4;

        // Fantôme gris, décalé d'un bloc
        canvas.saveLayerAlpha(0, 0, width, height, 70);
        canvas.translate(random.nextBoolean() ? unit * 2 : -unit * 2, 0);
        super.onDraw(canvas);
        canvas.restore();

        // Le texte, découpé en bandes horizontales décalées
        int bands = 4 + random.nextInt(4);
        int top = 0;
        for (int i = 0; i < bands; i++) {
            int bottom = i == bands - 1 ? height : top + Math.max(unit, (height - top) / (bands - i) + random.nextInt(unit * 3) - unit);
            canvas.save();
            canvas.clipRect(0, top, width, bottom);
            if (random.nextInt(3) > 0) canvas.translate((random.nextInt(jitter * 2 + 1) - jitter) / unit * unit, 0);
            super.onDraw(canvas);
            canvas.restore();
            top = bottom;
            if (top >= height) break;
        }
        postInvalidateOnAnimation();
    }
}
