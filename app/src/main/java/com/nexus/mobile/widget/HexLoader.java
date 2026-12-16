package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * Le chargeur : un hexagone au trait acier, une petite croix au centre, et un triangle
 * blanc qui passe d'une part à la suivante dans le sens des aiguilles d'une montre.
 * Même taille qu'une case du fond, pour s'y loger exactement.
 */
public class HexLoader extends View {

    private static final long STEP_MS = 80;
    /** Dernière position, partagée : un nouveau chargeur reprend là où le précédent s'est arrêté. */
    private static int lastStep;
    private static final int WHITE = 0xFFF1F3F4;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint();
    private final float r;
    private final boolean calm;
    private int step = lastStep;
    /** Un pas par tic, jamais deux : le triangle ne saute ni ne revient en arrière. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            step = (step + 1) % 6;
            lastStep = step;
            invalidate();
            postDelayed(this, STEP_MS);
        }
    };

    public HexLoader(Context context) {
        super(context);
        r = Hex.tile(context);
        calm = Pixels.calm(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Hex.mainLine(context));
        stroke.setColor(Hex.TRAIT);
        stroke.setStrokeJoin(Paint.Join.MITER);
        fill.setColor(WHITE);
    }

    /** Rayon du chargeur, pour aligner le fond sur lui. */
    public float radius() {
        return r;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int size = (int) Math.ceil(2 * r + stroke.getStrokeWidth() * 2);
        setMeasuredDimension(resolveSize(size, widthSpec), resolveSize(size, heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        canvas.drawPath(Hex.slice(cx, cy, r, step), fill);
        canvas.drawPath(Hex.outline(cx, cy, r), stroke);
        // Petite croix, dans l'axe des sommets latéraux
        float c = r * 0.42f;
        for (int angle : new int[]{-30, 30}) {
            float dx = c * (float) Math.cos(Math.toRadians(angle));
            float dy = c * (float) Math.sin(Math.toRadians(angle));
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, stroke);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        restart();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (isAttachedToWindow()) restart();
    }

    /** Ne tourne que visible (et jamais si les animations sont coupées). */
    private void restart() {
        removeCallbacks(tick);
        if (!calm && isShown()) postDelayed(tick, STEP_MS);
    }
}
