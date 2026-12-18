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

    /** Dernière position, partagée : un nouveau chargeur reprend là où le précédent s'est arrêté. */
    private static int lastStep;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint();
    private final float r;
    private final boolean calm;
    private int step = lastStep;
    /** Un pas par tic, jamais deux : le triangle ne saute ni ne revient en arrière. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            step = (step + 1) % Hex.SIDES;
            lastStep = step;
            invalidate();
            postDelayed(this, Timing.LOADER_STEP_MS);
        }
    };

    /** Le triangle pâle d'avant le chargeur avance du même pas : le chargeur reprend sa place. */
    public static int sharedStep() {
        return lastStep;
    }

    public static void advanceShared() {
        lastStep = (lastStep + 1) % Hex.SIDES;
    }

    public HexLoader(Context context) {
        super(context);
        r = Hex.tile(context);
        calm = Pixels.calm(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Hex.mainLine(context));
        stroke.setColor(Palette.TRAIT);
        stroke.setStrokeJoin(Paint.Join.MITER);
        fill.setColor(Palette.CRAIE);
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
        Hex.cross(canvas, cx, cy, r * Hex.CROSS_RATIO, stroke);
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
        step = lastStep;
        invalidate();
        if (!calm && isShown()) postDelayed(tick, Timing.LOADER_STEP_MS);
    }
}
