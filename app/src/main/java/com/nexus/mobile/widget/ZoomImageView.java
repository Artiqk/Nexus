package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * Une image en plein écran qu'on agrandit en pinçant ou d'un double toucher, et qu'on
 * déplace du doigt une fois agrandie. Elle ne sort jamais du cadre.
 */
public class ZoomImageView extends View {

    private static final float MAX = 6f;
    private static final float DOUBLE = 2.5f;
    /** Au-delà, un double tap ramène l'image à sa taille d'origine. */
    private static final float ZOOMED = 1.05f;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix matrix = new Matrix();
    private final ScaleGestureDetector pinch;
    private final GestureDetector gestures;
    private Bitmap bitmap;
    /** Agrandissement par-dessus l'image ajustée à l'écran (1 = entière). */
    private float zoom = 1f;
    /** Décalage du centre de l'image, en pixels de l'écran. */
    private float panX;
    private float panY;

    public ZoomImageView(Context context) {
        super(context);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAround(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (zoom > ZOOMED) {
                    zoom = 1f;
                    panX = 0;
                    panY = 0;
                    invalidate();
                } else {
                    zoomAround(DOUBLE, e.getX(), e.getY());
                }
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
        });
        setClickable(true);
        setContentDescription("Screenshot, pinch or double tap to zoom");
    }

    public void setBitmap(Bitmap value) {
        bitmap = value;
        zoom = 1f;
        panX = 0;
        panY = 0;
        invalidate();
    }

    public float zoom() {
        return zoom;
    }

    /** Agrandit en gardant le point (fx, fy) de l'écran sous le doigt. */
    private void zoomAround(float target, float fx, float fy) {
        float next = Math.max(1f, Math.min(MAX, target));
        float ratio = next / zoom;
        float cx = getWidth() / 2f + panX;
        float cy = getHeight() / 2f + panY;
        panX = fx + (cx - fx) * ratio - getWidth() / 2f;
        panY = fy + (cy - fy) * ratio - getHeight() / 2f;
        zoom = next;
        clamp();
        invalidate();
    }

    private float fit() {
        if (bitmap == null || getWidth() == 0) return 1f;
        return Math.min(getWidth() / (float) bitmap.getWidth(), getHeight() / (float) bitmap.getHeight());
    }

    private void clamp() {
        if (bitmap == null) return;
        float s = fit() * zoom;
        float maxX = Math.max(0, (bitmap.getWidth() * s - getWidth()) / 2f);
        float maxY = Math.max(0, (bitmap.getHeight() * s - getHeight()) / 2f);
        panX = Math.max(-maxX, Math.min(maxX, panX));
        panY = Math.max(-maxY, Math.min(maxY, panY));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bitmap == null) return;
        float s = fit() * zoom;
        matrix.reset();
        matrix.postTranslate(-bitmap.getWidth() / 2f, -bitmap.getHeight() / 2f);
        matrix.postScale(s, s);
        matrix.postTranslate(getWidth() / 2f + panX, getHeight() / 2f + panY);
        canvas.drawBitmap(bitmap, matrix, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        pinch.onTouchEvent(event);
        if (!pinch.isInProgress()) gestures.onTouchEvent(event);
        if (event.getPointerCount() > 1 || zoom > 1f) getParent().requestDisallowInterceptTouchEvent(true);
        return true;
    }
}
