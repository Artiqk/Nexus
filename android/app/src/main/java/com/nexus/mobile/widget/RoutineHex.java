package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Rect;
import android.view.View;

/**
 * Le grand hexagone d'une routine. Pendant qu'elle joue, son bord se remplit en cyan, une
 * part par étape ; tenu (HOLD TO RUN), il se remplit de rouge ; un échec le passe en rouge.
 */
public class RoutineHex extends View {

    private static final float SIZE_DP = 190;
    private static final float ICON_DP = 72;
    private static final float EDGE_DP = 6;
    private static final int OPAQUE = 255;
    private static final int DIM_ALPHA = 110;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pixels = new Paint();
    private final Rect box = new Rect();
    private final Path part = new Path();
    private String icon = "routine";
    private float progress;
    private float hold;
    private boolean failed;
    private boolean dim;
    private final float sizeDp;
    private final float iconDp;

    /** Le grand hexagone de la page d'une routine. */
    public RoutineHex(Context context) {
        this(context, SIZE_DP, ICON_DP);
    }

    /** Un petit hexagone à icône (choix d'une étape). */
    public RoutineHex(Context context, float sizeDp, float iconDp) {
        super(context);
        this.sizeDp = sizeDp;
        this.iconDp = iconDp;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Hex.mainLine(context));
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Pixels.dp(context, EDGE_DP));
        edge.setStrokeJoin(Paint.Join.MITER);
        edge.setColor(Palette.CYAN);
        fill.setColor(Palette.ALERTE);
        pixels.setFilterBitmap(false);
        setClickable(true);
    }

    public void setIcon(String name) {
        icon = name;
        invalidate();
    }

    /** Part du bord remplie en cyan, de 0 à 1. */
    public void setProgress(float value) {
        progress = value;
        invalidate();
    }

    /** HOLD TO RUN : remplissage rouge de 0 à 1. */
    public void setHold(float value) {
        hold = value;
        invalidate();
    }

    public void setFailed(boolean value) {
        failed = value;
        invalidate();
    }

    /** Pendant la course, l'icône pâlit. */
    public void setDim(boolean value) {
        dim = value;
        invalidate();
    }

    /** Vrai si (x, y) tombe dans l'hexagone. */
    public boolean inside(float x, float y) {
        float r = radius();
        float dx = Math.abs(x - getWidth() / 2f);
        float dy = Math.abs(y - getHeight() / 2f);
        return dx <= r * Hex.HALF_WIDTH && dy <= r - dx * Hex.SLOPE;
    }

    private float radius() {
        float margin = sizeDp < SIZE_DP ? Hex.line(getContext()) : Pixels.dp(getContext(), EDGE_DP);
        return Math.min(getWidth() / (2 * Hex.HALF_WIDTH), getHeight() / 2f) - margin;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int size = Pixels.dp(getContext(), sizeDp);
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? size : MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = radius();
        Path outline = Hex.outline(cx, cy, r);
        if (hold > 0) {
            // Le rouge monte du bas, comme sur la page d'une commande
            canvas.save();
            canvas.clipRect(0, cy + r - 2 * r * hold, getWidth(), getHeight());
            canvas.drawPath(outline, fill);
            canvas.restore();
        }
        stroke.setColor(failed ? Palette.ALERTE : Palette.TRAIT);
        canvas.drawPath(outline, stroke);
        if (progress > 0 && !failed) {
            Path ring = new Path();
            for (int k = 0; k <= Hex.SIDES; k++) {
                // Du sommet du haut, dans le sens des aiguilles d'une montre
                int corner = k % Hex.SIDES;
                float x = Hex.x(cx, r, corner);
                float y = Hex.y(cy, r, corner);
                if (k == 0) ring.moveTo(x, y);
                else ring.lineTo(x, y);
            }
            PathMeasure measure = new PathMeasure(ring, false);
            part.reset();
            measure.getSegment(0, measure.getLength() * Math.min(1, progress), part, true);
            canvas.drawPath(part, edge);
        }
        int scale = Pixels.scale(getContext(), iconDp);
        int size = Pixels.GRID * scale;
        int left = Math.round(cx - size / 2f);
        int top = Math.round(cy - size / 2f);
        box.set(left, top, left + size, top + size);
        pixels.setAlpha(dim ? DIM_ALPHA : OPAQUE);
        canvas.drawBitmap(Pixels.bitmap(getContext(), icon), null, box, pixels);
    }
}
