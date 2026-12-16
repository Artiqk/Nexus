package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Path;

/**
 * Géométrie commune des hexagones de l'interface (pointe en haut) : fond, chargeur, menu.
 * Le fond et le chargeur partagent la même taille : le chargeur est une case du pavage.
 */
public final class Hex {

    /** Rayon (centre → sommet) des grands hexagones : fond et chargeur. */
    public static final float TILE_DP = 130;
    /** Épaisseur des traits. */
    public static final float LINE_DP = 2;
    /** Acier : contour du chargeur et des cases du menu. */
    public static final int ACIER = 0xFF343A3F;
    /** Presque noir : le pavage du fond. */
    public static final int FOND = 0xFF181B1E;
    /** Épaisseur du trait de l'hexagone principal (icône de commande, chargeur, HACK). */
    public static final float MAIN_DP = 4;
    /** Gris du trait de l'hexagone principal, un peu plus clair que l'acier pour ressortir. */
    public static final int TRAIT = 0xFF545C62;

    private Hex() {
    }

    public static float tile(Context context) {
        return Pixels.dp(context, TILE_DP);
    }

    public static float line(Context context) {
        return Math.max(2, Pixels.dp(context, LINE_DP));
    }

    public static float mainLine(Context context) {
        return Math.max(3, Pixels.dp(context, MAIN_DP));
    }

    /** Sommet k (0 = en haut, puis dans le sens des aiguilles d'une montre). */
    public static float x(float cx, float r, int k) {
        return cx + r * (float) Math.cos(Math.toRadians(-90 + 60 * k));
    }

    public static float y(float cy, float r, int k) {
        return cy + r * (float) Math.sin(Math.toRadians(-90 + 60 * k));
    }

    public static Path outline(float cx, float cy, float r) {
        Path path = new Path();
        path.moveTo(x(cx, r, 0), y(cy, r, 0));
        for (int k = 1; k < 6; k++) path.lineTo(x(cx, r, k), y(cy, r, k));
        path.close();
        return path;
    }

    /** Le triangle entre le centre et les sommets k et k + 1. */
    public static Path slice(float cx, float cy, float r, int k) {
        Path path = new Path();
        path.moveTo(cx, cy);
        path.lineTo(x(cx, r, k), y(cy, r, k));
        path.lineTo(x(cx, r, (k + 1) % 6), y(cy, r, (k + 1) % 6));
        path.close();
        return path;
    }
}
