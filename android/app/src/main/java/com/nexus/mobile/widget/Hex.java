package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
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
    /** Épaisseur du trait de l'hexagone principal (icône de commande, chargeur, HACK). */
    public static final float MAIN_DP = 4;
    /** Six sommets, six côtés, six parts. */
    public static final int SIDES = 6;
    /** La croix du chargeur : demi-longueur, en fraction du rayon. */
    public static final float CROSS_RATIO = 0.42f;
    /** Demi-largeur d'un hexagone pointe en haut, en fraction du rayon : √3 / 2. */
    public static final float HALF_WIDTH = (float) (Math.sqrt(3) / 2);
    /** Pente des côtés obliques : la hauteur perdue par unité d'écart horizontal, 1 / √3. */
    public static final float SLOPE = (float) (1 / Math.sqrt(3));

    /** Le sommet 0 est en haut ; les suivants tournent dans le sens des aiguilles d'une montre. */
    private static final int TOP_DEGREES = -90;
    private static final int STEP_DEGREES = 360 / SIDES;
    /** Les branches de la croix suivent l'axe des sommets latéraux. */
    private static final int CROSS_DEGREES = 30;
    /** En dessous, les traits deviennent flous : épaisseur minimale en pixels écran. */
    private static final float MIN_LINE_PX = 2;
    private static final float MIN_MAIN_LINE_PX = 3;

    private Hex() {
    }

    /** Épaisseur de la coche cyan et de la croix noire sur la case rouge. */
    public static final float MARK_DP = 20;

    public static float markLine(Context context) {
        return Pixels.dp(context, MARK_DP);
    }

    /** La coche d'ACCESS GRANTED et de la commande réussie, en part du rayon. */
    private static final float CHECK_SIZE = 0.36f;
    private static final float CHECK_START_Y = 0.05f;
    private static final float CHECK_ELBOW_X = 0.3f;
    private static final float CHECK_ELBOW_Y = 0.72f;
    private static final float CHECK_END_Y = 0.6f;

    /** La coche centrée dans une case de rayon r (trait donné par paint, en général markLine). */
    public static void check(Canvas canvas, float cx, float cy, float r, Paint paint) {
        float u = r * CHECK_SIZE;
        Path path = new Path();
        path.moveTo(cx - u, cy + u * CHECK_START_Y);
        path.lineTo(cx - u * CHECK_ELBOW_X, cy + u * CHECK_ELBOW_Y);
        path.lineTo(cx + u, cy - u * CHECK_END_Y);
        canvas.drawPath(path, paint);
    }

    public static float tile(Context context) {
        return Pixels.dp(context, TILE_DP);
    }

    public static float line(Context context) {
        return Math.max(MIN_LINE_PX, Pixels.dp(context, LINE_DP));
    }

    public static float mainLine(Context context) {
        return Math.max(MIN_MAIN_LINE_PX, Pixels.dp(context, MAIN_DP));
    }

    /** Sommet k (0 = en haut, puis dans le sens des aiguilles d'une montre). */
    public static float x(float cx, float r, int k) {
        return cx + r * (float) Math.cos(Math.toRadians(TOP_DEGREES + STEP_DEGREES * k));
    }

    public static float y(float cy, float r, int k) {
        return cy + r * (float) Math.sin(Math.toRadians(TOP_DEGREES + STEP_DEGREES * k));
    }

    public static Path outline(float cx, float cy, float r) {
        Path path = new Path();
        path.moveTo(x(cx, r, 0), y(cy, r, 0));
        for (int k = 1; k < SIDES; k++) path.lineTo(x(cx, r, k), y(cy, r, k));
        path.close();
        return path;
    }

    /** Le triangle entre le centre et les sommets k et k + 1. */
    public static Path slice(float cx, float cy, float r, int k) {
        Path path = new Path();
        path.moveTo(cx, cy);
        path.lineTo(x(cx, r, k), y(cy, r, k));
        path.lineTo(x(cx, r, (k + 1) % SIDES), y(cy, r, (k + 1) % SIDES));
        path.close();
        return path;
    }

    /** La croix du chargeur, centrée en (cx, cy), de demi-longueur half. */
    public static void cross(Canvas canvas, float cx, float cy, float half, Paint paint) {
        for (int angle : new int[]{-CROSS_DEGREES, CROSS_DEGREES}) {
            float dx = half * (float) Math.cos(Math.toRadians(angle));
            float dy = half * (float) Math.sin(Math.toRadians(angle));
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, paint);
        }
    }
}
