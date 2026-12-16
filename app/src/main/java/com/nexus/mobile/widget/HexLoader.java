package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/**
 * Le chargeur : un hexagone au trait acier, une petite croix au centre, et un triangle
 * blanc qui passe d'une part à la suivante dans le sens des aiguilles d'une montre.
 * Même taille qu'une case du fond, pour s'y loger exactement.
 */
public class HexLoader extends View {

    private static final long STEP_MS = 120;
    private static final int WHITE = 0xFFF1F3F4;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint();
    private final float r;
    private final boolean calm;
    private final long started = SystemClock.uptimeMillis();

    public HexLoader(Context context) {
        super(context);
        r = Hex.tile(context);
        calm = Pixels.calm(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Hex.line(context));
        stroke.setColor(Hex.ACIER);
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
        int step = calm ? 0 : (int) (((SystemClock.uptimeMillis() - started) / STEP_MS) % 6);
        canvas.drawPath(Hex.slice(cx, cy, r, step), fill);
        canvas.drawPath(Hex.outline(cx, cy, r), stroke);
        // Petite croix, dans l'axe des sommets latéraux
        float c = r * 0.42f;
        for (int angle : new int[]{-30, 30}) {
            float dx = c * (float) Math.cos(Math.toRadians(angle));
            float dy = c * (float) Math.sin(Math.toRadians(angle));
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, stroke);
        }
        if (!calm && getVisibility() == VISIBLE) postInvalidateDelayed(STEP_MS);
    }
}
