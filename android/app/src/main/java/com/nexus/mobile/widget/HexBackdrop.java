package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewTreeObserver;

/**
 * Fond des écrans : un pavage sans espace de grands hexagones très sombres, chacun divisé
 * en six par ses diagonales. Une case « principale » (le chargeur, ou l'icône de la
 * commande) peut être placée : le pavage s'aligne sur elle et elle reste vide, son contour
 * en évidence. Le pavage peut aussi s'aligner sans case principale (alignAbove : un bouton
 * en losange posé sous la pointe d'une case).
 */
public class HexBackdrop extends Drawable {

    /** Rangées et colonnes en plus autour de l'écran, pour qu'aucun bord ne reste vide. */
    private static final int SPARE = 4;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint main = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float r;
    private float mainX = Float.NaN;
    private float mainY = Float.NaN;
    private boolean hasMain;
    /** La case principale est dessinée, en trait épais ; sinon le pavage est seulement aligné. */
    private boolean highlight = true;
    /** alignAbove : le pavage s'aligne sur le haut de la cible, pas sur son centre. */
    private boolean above;
    private boolean inverted;
    /** HOLD TO RUN : part de la case principale remplie en rouge, de 0 à 1. */
    private float fill;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private View followed;
    /** Texture : une part sur deux un peu plus claire (facettes), et des lignes de balayage. */
    private final Paint facetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scanPaint = new Paint();
    /** L'agent est tombé : case principale rouge pleine, grande croix noire. */
    private boolean down;
    private final Paint downPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Commande réussie : case principale cyan pleine, coche noire, un court instant. */
    private boolean done;
    /** Minuterie : la part du bord cyan qui reste (0 à 1), ou -1 sans minuterie. */
    private float drain = -1;
    private final Paint drainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint donePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Triangle pâle qui tourne dans la case principale pendant l'envoi ; -1 : aucun. */
    private int ghost = -1;
    private final Paint ghostPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int GHOST_ALPHA = 34;

    /** Facettes et balayage : à peine visibles, pour que textes et icônes restent lisibles. */
    private static final int FACET_ALPHA = 9;
    private static final int SCAN_ALPHA = 10;
    private static final float SCAN_PERIOD_DP = 3;
    /** Demi-taille de la croix de la case rouge, en part du rayon (sur chaque axe). */
    private static final float DOWN_CROSS = 0.3f;

    public HexBackdrop(Context context) {
        r = Hex.tile(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Hex.line(context));
        line.setColor(Palette.FOND);
        main.setStyle(Paint.Style.STROKE);
        main.setStrokeWidth(Hex.mainLine(context));
        main.setColor(Palette.TRAIT);
        fillPaint.setColor(Palette.ALERTE);
        facetPaint.setColor(Palette.BLANC);
        facetPaint.setAlpha(FACET_ALPHA);
        int period = Math.max(2, Math.round(Pixels.dp(context, SCAN_PERIOD_DP)));
        Bitmap scan = Bitmap.createBitmap(1, period, Bitmap.Config.ARGB_8888);
        scan.setPixel(0, 0, Palette.BLANC & 0x00FFFFFF | (SCAN_ALPHA << 24));
        scanPaint.setShader(new BitmapShader(scan, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        downPaint.setColor(Palette.ALERTE);
        ghostPaint.setColor(Palette.BLANC);
        ghostPaint.setAlpha(GHOST_ALPHA);
        crossPaint.setStyle(Paint.Style.STROKE);
        crossPaint.setStrokeWidth(Hex.markLine(context));
        crossPaint.setStrokeCap(Paint.Cap.SQUARE);
        crossPaint.setColor(Palette.NOIR);
        donePaint.setColor(Palette.CYAN);
        drainPaint.setStyle(Paint.Style.STROKE);
        drainPaint.setStrokeWidth(Hex.mainLine(context));
        drainPaint.setStrokeCap(Paint.Cap.SQUARE);
        drainPaint.setColor(Palette.CYAN);
    }

    /** Minuterie d'alimentation : le bord de la case principale en cyan, qui se vide jusqu'à 0. -1 l'efface. */
    public void setDrain(float value) {
        if (value == drain) return;
        drain = value;
        invalidateSelf();
    }

    /** La commande a réussi : la case principale devient cyan pleine, avec la coche noire. */
    public void setDone(boolean value) {
        if (done == value) return;
        done = value;
        invalidateSelf();
    }

    /** La part k de la case principale en blanc pâle (-1 pour l'effacer). */
    public void setGhost(int k) {
        if (ghost == k) return;
        ghost = k;
        invalidateSelf();
    }

    /** L'agent s'est déconnecté : la case principale devient rouge pleine, avec une croix noire. */
    public void setDown(boolean value) {
        if (down == value) return;
        down = value;
        invalidateSelf();
    }

    /** Remplit la case principale part après part, dans le sens des aiguilles d'une montre. */
    public void setFill(float value) {
        if (value == fill) return;
        fill = value;
        invalidateSelf();
    }

    /** Aligne le pavage sur une case vide centrée en (x, y), coordonnées du dessin. */
    public void setMain(float x, float y) {
        if (x == mainX && y == mainY && hasMain) return;
        mainX = x;
        mainY = y;
        hasMain = true;
        invalidateSelf();
    }

    /** Aligne le pavage pour qu'une case soit centrée en (x, y), sans la mettre en évidence. */
    public void alignTo(float x, float y) {
        highlight = false;
        above = false;
        setMain(x, y);
    }

    /** Écran inversé (BLINK, FLASH) : fond craie, traits en négatif, pavage à la même place. */
    public void setInverted(boolean value) {
        if (inverted == value) return;
        inverted = value;
        line.setColor(value ? Palette.negative(Palette.FOND) : Palette.FOND);
        main.setColor(value ? Palette.negative(Palette.TRAIT) : Palette.TRAIT);
        invalidateSelf();
    }

    /** Vrai si (x, y), coordonnées du dessin, tombe dans la case principale. */
    public boolean insideMain(float x, float y) {
        if (!hasMain) return false;
        float dx = Math.abs(x - mainX);
        float dy = Math.abs(y - mainY);
        float halfWidth = r * Hex.HALF_WIDTH;
        return dx <= halfWidth && dy <= r - dx * Hex.SLOPE;
    }

    public boolean inverted() {
        return inverted;
    }


    /**
     * Pose ce fond sur host et garde sa case principale centrée sur target, même quand
     * target bouge (défilement, mise en page). Une cible INVISIBLE garde sa place (le chargeur
     * ou une capture la remplace) : le pavage ne bouge pas. Seule une cible GONE le recentre.
     */
    public void follow(final View host, final View target) {
        highlight = true;
        above = false;
        track(host, target);
    }

    /**
     * Pose ce fond sur host, aligné pour que la pointe basse d'une case touche le haut de
     * target, au milieu : un losange aussi large qu'une case, posé là, suit les diagonales
     * du pavage. Aucune case n'est mise en évidence.
     */
    public void alignAbove(final View host, final View target) {
        highlight = false;
        above = true;
        track(host, target);
    }

    private void track(final View host, final View target) {
        host.setBackground(this);
        final int[] a = new int[2];
        final int[] b = new int[2];
        host.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                View t = followed == null ? target : followed;
                if (placed(t) && t.getWidth() > 0) {
                    host.getLocationInWindow(a);
                    t.getLocationInWindow(b);
                    float x = b[0] - a[0] + t.getWidth() / 2f;
                    setMain(x, above ? b[1] - a[1] - r : b[1] - a[1] + t.getHeight() / 2f);
                } else if (hasMain) {
                    clearMain();
                }
                return true;
            }
        });
    }

    /**
     * Vrai si la vue occupe sa place à l'écran, même INVISIBLE, elle ou ses parents (le bas de
     * FILES et PROCESSES est caché tant que rien n'est choisi, mais garde sa place : le pavage
     * ne doit pas sauter quand il apparaît). Seul GONE libère la place.
     */
    private static boolean placed(View view) {
        if (view.getVisibility() == View.GONE || view.getWindowToken() == null) return false;
        android.view.ViewParent parent = view.getParent();
        while (parent instanceof View) {
            if (((View) parent).getVisibility() == View.GONE) return false;
            parent = parent.getParent();
        }
        return true;
    }

    /** Change la vue suivie par follow() (par exemple le chargeur, puis l'icône). */
    public void retarget(View target) {
        followed = target;
    }

    /** Le rayon d'une case du pavage. */
    public float radius() {
        return r;
    }

    /** Le centre de la case principale, coordonnées du dessin, ou NaN s'il n'y en a pas. */
    public float mainX() {
        return hasMain ? mainX : Float.NaN;
    }

    public float mainY() {
        return hasMain ? mainY : Float.NaN;
    }

    public void clearMain() {
        hasMain = false;
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        canvas.drawColor(inverted ? Palette.CRAIE : Palette.NOIR);
        float w = r * (float) Math.sqrt(3);
        float dy = 1.5f * r;
        float ox = hasMain ? mainX : b.exactCenterX();
        float oy = hasMain ? mainY : b.exactCenterY();
        int rows = (int) Math.ceil(b.height() / dy) + SPARE;
        int cols = (int) Math.ceil(b.width() / w) + SPARE;
        int firstRow = (int) Math.floor((b.top - oy) / dy) - 1;
        int firstCol = (int) Math.floor((b.left - ox) / w) - 1;
        if (!inverted) {
            // Les facettes d'abord, puis le balayage, puis les traits par-dessus
            Path facets = new Path();
            for (int row = firstRow; row < firstRow + rows; row++) {
                float cy = oy + row * dy;
                float shift = (row & 1) != 0 ? w / 2 : 0;
                for (int col = firstCol; col < firstCol + cols; col++) {
                    float cx = ox + col * w + shift;
                    for (int k = 0; k < Hex.SIDES; k += 2) facets.addPath(Hex.slice(cx, cy, r, k));
                }
            }
            canvas.drawPath(facets, facetPaint);
            canvas.drawRect(b, scanPaint);
        }
        for (int row = firstRow; row < firstRow + rows; row++) {
            float cy = oy + row * dy;
            float shift = (row & 1) != 0 ? w / 2 : 0;
            for (int col = firstCol; col < firstCol + cols; col++) {
                float cx = ox + col * w + shift;
                if (hasMain && highlight && row == 0 && col == 0) continue;
                canvas.drawPath(Hex.outline(cx, cy, r), line);
                for (int k = 0; k < 3; k++) {
                    canvas.drawLine(Hex.x(cx, r, k), Hex.y(cy, r, k), Hex.x(cx, r, k + 3), Hex.y(cy, r, k + 3), line);
                }
            }
        }
        // La case principale en dernier : les bords fins de ses voisines passeraient sinon
        // au milieu de son trait épais, qui paraîtrait creux par endroits
        if (hasMain && highlight) {
            int parts = (int) Math.floor(fill * Hex.SIDES);
            for (int k = 0; k < parts; k++) canvas.drawPath(Hex.slice(ox, oy, r, k), fillPaint);
            if (ghost >= 0 && !down) canvas.drawPath(Hex.slice(ox, oy, r, ghost), ghostPaint);
            canvas.drawPath(Hex.outline(ox, oy, r), down ? downPaint : done ? donePaint : main);
            if (done && !down) Hex.check(canvas, ox, oy, r, crossPaint);
            if (drain > 0 && !done && !down) {
                android.graphics.PathMeasure measure = new android.graphics.PathMeasure(Hex.outline(ox, oy, r), true);
                Path left = new Path();
                measure.getSegment(0, measure.getLength() * Math.min(1, drain), left, true);
                canvas.drawPath(left, drainPaint);
            }
            if (down) {
                float u = r * DOWN_CROSS;
                canvas.drawLine(ox - u, oy - u, ox + u, oy + u, crossPaint);
                canvas.drawLine(ox - u, oy + u, ox + u, oy - u, crossPaint);
            }
        }
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
