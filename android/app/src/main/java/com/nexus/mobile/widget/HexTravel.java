package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.View;

/**
 * La case du menu qui voyage : de sa place dans la grille à la case principale, et retour.
 * Posée par-dessus le menu et la page de la commande, elle retient aussi les touchers le
 * temps du trajet.
 */
public final class HexTravel extends View {

    private static final int OPAQUE = 255;
    /** L'icône, noire sur la case blanche, redevient blanche à cette part du trajet. */
    private static final float WHITE_AT = 0.45f;
    /** Le blanc de la case s'efface un peu avant l'arrivée. */
    private static final float FILL_FADE = 1.6f;

    private final Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pixels = new Paint();
    private final Rect box = new Rect();
    private final Bitmap icon;
    private final HexMenuView.Cell from;
    private final float toX;
    private final float toY;
    private final int toScale;
    private final boolean filled;
    private float p;

    /** filled : la case part blanche (elle vient d'être touchée). */
    public HexTravel(Context context, HexMenuView.Cell from, float toX, float toY, int toScale, boolean filled) {
        super(context);
        this.from = from;
        this.toX = toX;
        this.toY = toY;
        this.toScale = toScale;
        this.filled = filled;
        icon = Pixels.bitmap(context, from.icon);
        black.setColor(Palette.NOIR);
        fill.setColor(Palette.CRAIE);
        thin.setStyle(Paint.Style.STROKE);
        thin.setStrokeWidth(Hex.line(context));
        thin.setColor(HexBackdrop.GRID_COLOR);
        cross.setStyle(Paint.Style.STROKE);
        cross.setStrokeWidth(Hex.mainLine(context));
        cross.setColor(Palette.TRAIT);
        edge.setStyle(Paint.Style.STROKE);
        // Un état en cours garde son bord cyan pendant le trajet
        edge.setColor(from.accent ? Palette.CYAN : Palette.TRAIT);
        pixels.setFilterBitmap(false);
        setClickable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** 0 : à sa place dans le menu ; 1 : sur la case principale. */
    public void setProgress(float value) {
        p = value;
        invalidate();
    }

    private float mix(float a, float b) {
        return a + (b - a) * p;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float x = mix(from.x, toX);
        float y = mix(from.y, toY);
        float r = mix(from.r, Hex.tile(getContext()));
        Path outline = Hex.outline(x, y, r);
        canvas.drawPath(outline, black);
        if (filled && p * FILL_FADE < 1) {
            fill.setAlpha(Math.round(OPAQUE * (1 - p * FILL_FADE)));
            canvas.drawPath(outline, fill);
        }
        thin.setAlpha(Math.round(OPAQUE * p));
        for (int k = 0; k < 3; k++) canvas.drawLine(Hex.x(x, r, k), Hex.y(y, r, k), Hex.x(x, r, k + 3), Hex.y(y, r, k + 3), thin);
        cross.setAlpha(Math.round(OPAQUE * p));
        Hex.cross(canvas, x, y, r * Hex.CROSS_RATIO, cross);
        edge.setStrokeWidth(mix(Hex.line(getContext()), Hex.mainLine(getContext())));
        canvas.drawPath(outline, edge);
        // Des multiples entiers seulement : l'icône reste nette pendant tout le trajet
        int size = Pixels.GRID * Math.round(mix(from.scale, toScale));
        int left = Math.round(x - size / 2f);
        int top = Math.round(y - size / 2f);
        box.set(left, top, left + size, top + size);
        pixels.setColorFilter(filled && p < WHITE_AT ? Pixels.ON_LIGHT : null);
        canvas.drawBitmap(icon, null, box, pixels);
    }
}
