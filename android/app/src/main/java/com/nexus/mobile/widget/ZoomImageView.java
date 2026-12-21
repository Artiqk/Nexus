package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.OverScroller;

/**
 * Une image en plein écran qu'on agrandit en pinçant ou d'un double toucher, et qu'on
 * déplace du doigt une fois agrandie (elle glisse encore un peu au lâcher). Elle ne sort jamais du cadre.
 */
public class ZoomImageView extends View {

    /** Jusqu'à 4 pixels du téléphone pour un pixel de l'image, et au moins 6 fois l'image ajustée. */
    private static final float MAX_PIXEL = 4f;
    private static final float MAX = 6f;
    /** Un double toucher remplit l'écran, et agrandit au moins d'autant. */
    private static final float DOUBLE = 2.5f;
    /** Au-delà, un double tap ramène l'image à sa taille d'origine. */
    private static final float ZOOMED = 1.05f;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix matrix = new Matrix();
    private final ScaleGestureDetector pinch;
    private final GestureDetector gestures;
    private final OverScroller glide;
    private Bitmap bitmap;
    /** Agrandissement par-dessus l'image ajustée à l'écran (1 = entière). */
    private float zoom = 1f;
    /** Décalage du centre de l'image, en pixels de l'écran. */
    private float panX;
    private float panY;
    private Listener listener;
    /** Le trajet depuis la vignette : sa place (coordonnées de la vue), et la part faite (1 : arrivée). */
    private RectF origin;
    private float grown = 1f;

    /** Ce que la page autour de l'image veut savoir. */
    public interface Listener {
        /** Un toucher simple sur l'image. */
        void onTap();

        /** L'image vient d'être agrandie (true) ou de revenir entière (false). */
        void onZoomed(boolean zoomed);
    }

    public ZoomImageView(Context context) {
        super(context);
        glide = new OverScroller(context);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAround(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        // Sinon, glisser après un double toucher agrandirait encore l'image
        pinch.setQuickScaleEnabled(false);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                glide.forceFinished(true);
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (listener != null) listener.onTap();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                zoomAround(zoom > ZOOMED ? 1f : Math.max(DOUBLE, fill()), e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                panX -= dx;
                panY -= dy;
                clamp();
                invalidate();
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                int x = Math.round(reachX());
                int y = Math.round(reachY());
                glide.fling(Math.round(panX), Math.round(panY), Math.round(vx), Math.round(vy), -x, x, -y, y);
                postInvalidateOnAnimation();
                return true;
            }
        });
        setClickable(true);
        setContentDescription("Screenshot, pinch or double tap to zoom");
    }

    public void setBitmap(Bitmap value) {
        bitmap = value;
        glide.forceFinished(true);
        zoom = 1f;
        panX = 0;
        panY = 0;
        invalidate();
    }

    public void setListener(Listener value) {
        listener = value;
    }

    /** L'image entre sa vignette (from ; null : elle ne bouge pas) et sa place à l'écran, p de 0 à 1. */
    public void setGrown(RectF from, float p) {
        origin = from;
        grown = p;
        invalidate();
    }

    public float zoom() {
        return zoom;
    }

    /** Agrandit en gardant le point (fx, fy) de l'écran sous le doigt. */
    private void zoomAround(float target, float fx, float fy) {
        boolean before = zoom > ZOOMED;
        float next = Math.max(1f, Math.min(Math.max(MAX, MAX_PIXEL / fit()), target));
        float ratio = next / zoom;
        float cx = getWidth() / 2f + panX;
        float cy = getHeight() / 2f + panY;
        panX = fx + (cx - fx) * ratio - getWidth() / 2f;
        panY = fy + (cy - fy) * ratio - getHeight() / 2f;
        zoom = next;
        clamp();
        invalidate();
        boolean after = zoom > ZOOMED;
        if (before != after && listener != null) listener.onZoomed(after);
    }

    private float fit() {
        if (bitmap == null || getWidth() == 0) return 1f;
        return Math.min(getWidth() / (float) bitmap.getWidth(), getHeight() / (float) bitmap.getHeight());
    }

    /** L'agrandissement qui remplit l'écran, sans bande noire. */
    private float fill() {
        if (bitmap == null) return 1f;
        return Math.max(getWidth() / (float) bitmap.getWidth(), getHeight() / (float) bitmap.getHeight()) / fit();
    }

    /** De combien l'image peut se décaler de chaque côté sans quitter le bord. */
    private float reachX() {
        return bitmap == null ? 0 : Math.max(0, (bitmap.getWidth() * fit() * zoom - getWidth()) / 2f);
    }

    private float reachY() {
        return bitmap == null ? 0 : Math.max(0, (bitmap.getHeight() * fit() * zoom - getHeight()) / 2f);
    }

    private void clamp() {
        float maxX = reachX();
        float maxY = reachY();
        panX = Math.max(-maxX, Math.min(maxX, panX));
        panY = Math.max(-maxY, Math.min(maxY, panY));
    }

    @Override
    public void computeScroll() {
        if (!glide.computeScrollOffset()) return;
        panX = glide.getCurrX();
        panY = glide.getCurrY();
        clamp();
        postInvalidateOnAnimation();
    }

    private float mix(float a, float b) {
        return a + (b - a) * grown;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bitmap == null) return;
        float s = fit() * zoom;
        matrix.reset();
        matrix.postTranslate(-bitmap.getWidth() / 2f, -bitmap.getHeight() / 2f);
        matrix.postScale(s, s);
        matrix.postTranslate(getWidth() / 2f + panX, getHeight() / 2f + panY);
        if (origin != null && grown < 1) {
            RectF at = new RectF(0, 0, bitmap.getWidth(), bitmap.getHeight());
            matrix.mapRect(at);
            at.set(mix(origin.left, at.left), mix(origin.top, at.top), mix(origin.right, at.right), mix(origin.bottom, at.bottom));
            canvas.drawBitmap(bitmap, null, at, paint);
            return;
        }
        canvas.drawBitmap(bitmap, matrix, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        pinch.onTouchEvent(event);
        // Toujours les deux : à deux doigts, l'image suit aussi leur déplacement
        gestures.onTouchEvent(event);
        if (event.getPointerCount() > 1 || zoom > 1f) getParent().requestDisallowInterceptTouchEvent(true);
        return true;
    }
}
