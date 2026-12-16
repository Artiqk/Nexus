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

    /** Un bloc de glitch, en dp : jamais moins de deux pixels écran. */
    private static final int BLOCK_DP = 2;
    private static final int MIN_BLOCK_PX = 2;
    /** Décalage maximal d'une bande, en blocs. */
    private static final int JITTER_BLOCKS = 4;
    /** Le fantôme gris : opacité (sur 255) et décalage, en blocs. */
    private static final int GHOST_ALPHA = 70;
    private static final int GHOST_BLOCKS = 2;
    /** Quatre à sept bandes, de hauteur variable de trois blocs. */
    private static final int MIN_BANDS = 4;
    private static final int EXTRA_BANDS = 4;
    private static final int BAND_SPREAD_BLOCKS = 3;
    /** Deux bandes sur trois bougent. */
    private static final int STILL_ONE_IN = 3;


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
        postDelayed(next, Timing.IDLE_GLITCH_MIN_MS + random.nextInt((int) Timing.IDLE_GLITCH_SPREAD_MS));
    }

    /** Déclenche un glitch maintenant, par exemple quand une commande aboutit. */
    public void glitch() {
        removeCallbacks(next);
        if (!Pixels.calm(getContext())) {
            until = SystemClock.uptimeMillis() + Timing.GLITCH_MS;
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
        int unit = Math.max(MIN_BLOCK_PX, Pixels.dp(getContext(), BLOCK_DP));
        int jitter = unit * JITTER_BLOCKS;

        // Fantôme gris, décalé d'un bloc
        canvas.saveLayerAlpha(0, 0, width, height, GHOST_ALPHA);
        canvas.translate(random.nextBoolean() ? unit * GHOST_BLOCKS : -unit * GHOST_BLOCKS, 0);
        super.onDraw(canvas);
        canvas.restore();

        // Le texte, découpé en bandes horizontales décalées
        int bands = MIN_BANDS + random.nextInt(EXTRA_BANDS);
        int top = 0;
        for (int i = 0; i < bands; i++) {
            int bottom = i == bands - 1 ? height : top + Math.max(unit, (height - top) / (bands - i) + random.nextInt(unit * BAND_SPREAD_BLOCKS) - unit);
            canvas.save();
            canvas.clipRect(0, top, width, bottom);
            if (random.nextInt(STILL_ONE_IN) > 0) canvas.translate((random.nextInt(jitter * 2 + 1) - jitter) / unit * unit, 0);
            super.onDraw(canvas);
            canvas.restore();
            top = bottom;
            if (top >= height) break;
        }
        postInvalidateOnAnimation();
    }
}
