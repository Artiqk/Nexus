package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Un petit hexagone dessiné, avec la croix du chargeur : la case à cocher des lignes de FILES
 * (vide et grise, ou pleine et blanche) et le bouton de fermeture des écrans-outils (rouge
 * plein, croix noire). Pointe en haut, comme les cases du fond.
 */
public class HexGlyph extends Drawable {

    /** Case à cocher des fichiers (FILES). */
    public static final float BOX_DP = 16;
    /** Bouton de fermeture (en-tête des écrans-outils). */
    public static final float CLOSE_DP = 30;
    /** Bouton d'envoi (SHELL). */
    public static final float SEND_DP = 34;
    private static final float BOX_LINE_DP = 1.5f;
    private static final float CLOSE_LINE_DP = 1.5f;
    /** La croix de la case : la moitié du rayon ; celle du bouton de fermeture, comme dans le main hex. */
    private static final float BOX_CROSS = 0.5f;
    private static final float CLOSE_CROSS = Hex.CROSS_RATIO;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;
    private final float crossRatio;
    private final boolean filled;
    private final boolean outlined;

    private HexGlyph(Context context, float sizeDp, float lineDp, float crossRatio, int fillColor, int edgeColor, int crossColor) {
        size = Pixels.dp(context, sizeDp);
        this.crossRatio = crossRatio;
        filled = fillColor != Palette.TRANSPARENT;
        outlined = edgeColor != Palette.TRANSPARENT;
        fill.setColor(fillColor);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Pixels.dp(context, lineDp));
        edge.setColor(edgeColor);
        cross.setStyle(Paint.Style.STROKE);
        cross.setStrokeWidth(Pixels.dp(context, lineDp));
        cross.setColor(crossColor);
    }

    /** La case d'un fichier : cochée, pleine et blanche ; sinon un contour gris. */
    public static HexGlyph box(Context context, boolean on) {
        return on
                ? new HexGlyph(context, BOX_DP, BOX_LINE_DP, BOX_CROSS, Palette.CRAIE, Palette.CRAIE, Palette.NOIR)
                : new HexGlyph(context, BOX_DP, BOX_LINE_DP, BOX_CROSS, Palette.TRANSPARENT, Palette.TRAIT, Palette.TRAIT);
    }

    /** La case cochée d'une ligne inversée (noir sur blanc). */
    public static HexGlyph boxOnLight(Context context) {
        return new HexGlyph(context, BOX_DP, BOX_LINE_DP, BOX_CROSS, Palette.NOIR, Palette.NOIR, Palette.CRAIE);
    }

    /** Le bouton d'envoi de SHELL, sans croix : blanc quand il y a une commande à envoyer, sinon un contour gris. */
    public static HexGlyph send(Context context, boolean ready) {
        return new HexGlyph(context, SEND_DP, BOX_LINE_DP, 0, ready ? Palette.CRAIE : Palette.TRANSPARENT,
                ready ? Palette.CRAIE : Palette.TRAIT, Palette.TRANSPARENT);
    }

    /** Le bouton de fermeture : hexagone rouge plein, croix noire fine. */
    public static HexGlyph close(Context context) {
        return new HexGlyph(context, CLOSE_DP, CLOSE_LINE_DP, CLOSE_CROSS, Palette.ALERTE, Palette.TRANSPARENT, Palette.NOIR);
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        float inset = outlined ? edge.getStrokeWidth() / 2f : 0;
        float r = Math.min(b.height() / 2f, b.width() / 2f / Hex.HALF_WIDTH) - inset;
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        if (filled) canvas.drawPath(Hex.outline(cx, cy, r), fill);
        if (outlined) canvas.drawPath(Hex.outline(cx, cy, r), edge);
        Hex.cross(canvas, cx, cy, r * crossRatio, cross);
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        edge.setAlpha(alpha);
        cross.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        fill.setColorFilter(filter);
        edge.setColorFilter(filter);
        cross.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
