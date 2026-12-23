package com.nexus.mobile.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/**
 * Le passage d'une page à l'autre : la case principale vient vers nous. À l'ouverture elle
 * grandit depuis la case du centre jusqu'à dépasser l'écran, la nouvelle page dedans ; au
 * retour elle rétrécit jusqu'à la case du centre, la page d'avant autour. La page quittée est
 * une image, posée par-dessus la nouvelle.
 */
public final class HexZoom extends Drawable {

    /** Le halo pâle sous le bord, et son opacité (30 %). */
    private static final float GLOW_DP = 16;
    private static final int GLOW_ALPHA = 77;
    private static final int OPAQUE = 255;
    /** Près de la case du centre, les deux pages se fondent dans l'hexagone sur cette part du trajet. */
    private static final float FADE = 0.15f;

    private final Bitmap old;
    private final boolean opening;
    private final float tile;
    private final float line;
    private final float glow;
    private final Paint image = new Paint();
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float cx;
    private float cy;
    /** Le rayon qui couvre tout l'écran, halo compris. */
    private float cover;
    /** 0 : sur la case du centre ; 1 : l'écran est couvert. */
    private float at;

    private HexZoom(View page, Bitmap old, boolean opening) {
        this.old = old;
        this.opening = opening;
        at = opening ? 0 : 1;
        tile = Hex.tile(page.getContext());
        line = Hex.mainLine(page.getContext());
        glow = Pixels.dp(page.getContext(), GLOW_DP);
        edge.setStyle(Paint.Style.STROKE);
        edge.setColor(Palette.CYAN);
    }

    /** Joue le passage sur page dès qu'elle est prête à se dessiner ; old : l'image de la page quittée. */
    public static void play(final ViewGroup page, final Bitmap old, final boolean opening) {
        final HexZoom zoom = new HexZoom(page, old, opening);
        // Au retour, la page est déjà posée : cachée tout de suite, elle ne paraît pas avant l'hexagone
        if (page.getWidth() == old.getWidth()) zoom.cover(page);
        page.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                page.getViewTreeObserver().removeOnPreDrawListener(this);
                // L'écran a changé de largeur entre-temps (rotation, écran partagé) : l'image ne correspond plus
                if (page.getWidth() == old.getWidth()) zoom.start(page);
                else page.getOverlay().remove(zoom);
                return true;
            }
        });
        page.invalidate();
    }

    private void cover(ViewGroup page) {
        setBounds(0, 0, page.getWidth(), page.getHeight());
        // Le centre de la fenêtre, comme le pavage (HexBackdrop) : page peut commencer sous la barre d'état
        int[] here = new int[2];
        page.getLocationInWindow(here);
        cx = page.getRootView().getWidth() / 2f - here[0];
        cy = page.getRootView().getHeight() / 2f - here[1];
        double corner = Math.hypot(Math.max(cx, page.getWidth() - cx), Math.max(cy, page.getHeight() - cy));
        cover = (float) (corner + glow) / Hex.HALF_WIDTH;
        page.getOverlay().add(this);
    }

    private void start(final ViewGroup page) {
        cover(page);
        ValueAnimator run = ValueAnimator.ofFloat(at, 1 - at).setDuration(opening ? Timing.PAGE_OPEN_MS : Timing.PAGE_BACK_MS);
        run.setInterpolator(Timing.IN_OUT);
        run.addUpdateListener(a -> {
            at = (float) a.getAnimatedValue();
            invalidateSelf();
        });
        run.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                page.getOverlay().remove(HexZoom.this);
                old.recycle();
            }
        });
        run.start();
    }

    @Override
    public void draw(Canvas canvas) {
        Path hex = Hex.outline(cx, cy, tile + (cover - tile) * at);
        float grown = Math.min(1, at / FADE);
        if (opening) {
            canvas.save();
            canvas.clipOutPath(hex);
            canvas.drawBitmap(old, 0, 0, null);
            canvas.restore();
        }
        image.setAlpha(Math.round(OPAQUE * (opening ? 1 - grown : grown)));
        canvas.save();
        canvas.clipPath(hex);
        canvas.drawBitmap(old, 0, 0, image);
        canvas.restore();
        edge.setAlpha(GLOW_ALPHA);
        edge.setStrokeWidth(glow);
        canvas.drawPath(hex, edge);
        edge.setAlpha(OPAQUE);
        edge.setStrokeWidth(line);
        canvas.drawPath(hex, edge);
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
