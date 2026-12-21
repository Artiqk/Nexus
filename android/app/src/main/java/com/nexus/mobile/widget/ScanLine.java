package com.nexus.mobile.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/**
 * Le passage d'une page à l'autre : une ligne cyan balaie l'écran. À l'ouverture elle descend
 * et découvre la nouvelle page au-dessus d'elle ; au retour elle remonte et découvre la page
 * d'avant en dessous. La page quittée est une image, posée par-dessus la nouvelle.
 */
public final class ScanLine extends Drawable {

    private static final float LINE_DP = 2;
    /** La traînée pâle derrière la ligne, et son opacité (12 %). */
    private static final float TRAIL_DP = 28;
    private static final int TRAIL_ALPHA = 31;

    private final Bitmap old;
    private final boolean opening;
    private final float line;
    private final float trail;
    private final Paint paint = new Paint();
    /** La hauteur de la ligne, en part de la page. */
    private float at;

    private ScanLine(View page, Bitmap old, boolean opening) {
        this.old = old;
        this.opening = opening;
        at = opening ? 0 : 1;
        line = Pixels.dp(page.getContext(), LINE_DP);
        trail = Pixels.dp(page.getContext(), TRAIL_DP);
    }

    /** Joue le balayage sur page dès qu'elle est prête à se dessiner ; old : l'image de la page quittée. */
    public static void play(final ViewGroup page, final Bitmap old, final boolean opening) {
        final ScanLine scan = new ScanLine(page, old, opening);
        // Au retour, la page est déjà posée : cachée tout de suite, elle ne paraît pas avant la ligne
        if (page.getWidth() == old.getWidth()) scan.cover(page);
        page.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                page.getViewTreeObserver().removeOnPreDrawListener(this);
                // L'écran a changé de largeur entre-temps (rotation, écran partagé) : l'image ne correspond plus
                if (page.getWidth() == old.getWidth()) scan.start(page);
                else page.getOverlay().remove(scan);
                return true;
            }
        });
        page.invalidate();
    }

    private void cover(ViewGroup page) {
        setBounds(0, 0, page.getWidth(), page.getHeight());
        page.getOverlay().add(this);
    }

    private void start(final ViewGroup page) {
        cover(page);
        ValueAnimator run = ValueAnimator.ofFloat(at, 1 - at).setDuration(opening ? Timing.SCAN_OPEN_MS : Timing.SCAN_BACK_MS);
        run.setInterpolator(Timing.IN_OUT);
        run.addUpdateListener(a -> {
            at = (float) a.getAnimatedValue();
            invalidateSelf();
        });
        run.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                page.getOverlay().remove(ScanLine.this);
                old.recycle();
            }
        });
        run.start();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        float y = b.height() * at;
        canvas.save();
        if (opening) canvas.clipRect(0, y, b.width(), b.height());
        else canvas.clipRect(0, 0, b.width(), y);
        canvas.drawBitmap(old, 0, 0, null);
        canvas.restore();
        paint.setColor(Palette.CYAN);
        paint.setAlpha(TRAIL_ALPHA);
        canvas.drawRect(0, opening ? y - trail : y, b.width(), opening ? y : y + trail, paint);
        paint.setColor(Palette.CYAN);
        canvas.drawRect(0, y - line / 2, b.width(), y + line / 2, paint);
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
