package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Une seule icône, la plus grande possible, toujours agrandie par un multiple entier.
 * Elle peut s'inverser (noir sur blanc), passer au rouge (action armée), s'éteindre à
 * moitié (indisponible) et se découper en bandes décalées quand elle change.
 */
public class BigIconView extends View {

    /** Part de la largeur, puis de la hauteur, que l'icône peut occuper. */
    private static final float DEFAULT_FILL = 0.62f;
    private static final float HEIGHT_FILL = 0.92f;
    // Le glitch : des bandes d'une à quatre lignes, une sur trois décalée de deux pixels au plus
    private static final int MAX_BAND_ROWS = 4;
    private static final int SHIFT_ONE_IN = 3;
    private static final int MAX_SHIFT = 2;

    public static final int WHITE = 0;
    public static final int BLACK = 1;
    public static final int RED = 2;


    private final Paint paint = new Paint();
    private final Rect source = new Rect();
    private final Rect target = new Rect();
    private final Random random = new Random();
    private final PorterDuffColorFilter red = new PorterDuffColorFilter(Palette.ALERTE, PorterDuff.Mode.SRC_IN);
    private Bitmap bitmap;
    private int tone = WHITE;
    private long glitchUntil;
    /** Part de la largeur que l'icône peut occuper. */
    private float fill = DEFAULT_FILL;

    public BigIconView(Context context) {
        super(context);
        paint.setFilterBitmap(false);
        paint.setAntiAlias(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setIcon(String name) {
        bitmap = Pixels.bitmap(getContext(), name);
        invalidate();
    }

    /** Une image toute faite, de 16 × 16 (une icône modifiée, une étape d'animation). */
    public void setBitmap(Bitmap value) {
        bitmap = value;
        invalidate();
    }

    public void setTone(int value) {
        tone = value;
        paint.setColorFilter(value == BLACK ? Pixels.ON_LIGHT : value == RED ? red : null);
        invalidate();
    }

    public void setFill(float value) {
        fill = value;
        invalidate();
    }

    public void glitch() {
        if (Pixels.calm(getContext())) return;
        glitchUntil = SystemClock.uptimeMillis() + Timing.ICON_GLITCH_MS;
        postInvalidateOnAnimation();
    }

    /** La taille d'un pixel de l'icône, en pixels écran. */
    public int scale() {
        int room = (int) Math.min(getWidth() * fill, getHeight() * HEIGHT_FILL);
        return Math.max(1, room / Pixels.GRID);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bitmap == null) return;
        int s = scale();
        int size = Pixels.GRID * s;
        int left = (getWidth() - size) / 2;
        int top = (getHeight() - size) / 2;
        boolean glitching = SystemClock.uptimeMillis() < glitchUntil;
        if (!glitching) {
            target.set(left, top, left + size, top + size);
            canvas.drawBitmap(bitmap, null, target, paint);
            return;
        }
        // Bandes horizontales d'une à quatre lignes de pixels, décalées d'un ou deux pixels d'icône
        int row = 0;
        while (row < Pixels.GRID) {
            int height = 1 + random.nextInt(MAX_BAND_ROWS);
            int end = Math.min(Pixels.GRID, row + height);
            int shift = random.nextInt(SHIFT_ONE_IN) == 0 ? (random.nextInt(2 * MAX_SHIFT + 1) - MAX_SHIFT) * s : 0;
            source.set(0, row, Pixels.GRID, end);
            target.set(left + shift, top + row * s, left + shift + size, top + end * s);
            canvas.drawBitmap(bitmap, source, target, paint);
            row = end;
        }
        postInvalidateOnAnimation();
    }

    public int tone() {
        return tone;
    }
}
