package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewTreeObserver;

/**
 * Fond des écrans : un pavage sans espace de grands hexagones très sombres, chacun divisé
 * en six par ses diagonales. Une case « principale » (le chargeur, ou l'icône de la
 * commande) peut être placée : le pavage s'aligne sur elle et elle reste vide.
 */
public class HexBackdrop extends Drawable {

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint main = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float r;
    private float mainX = Float.NaN;
    private float mainY = Float.NaN;
    private boolean hasMain;
    private boolean inverted;
    private View followed;

    public HexBackdrop(Context context) {
        r = Hex.tile(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Hex.line(context));
        line.setColor(Hex.FOND);
        main.setStyle(Paint.Style.STROKE);
        main.setStrokeWidth(Hex.mainLine(context));
        main.setColor(Hex.TRAIT);
    }

    /** Aligne le pavage sur une case vide centrée en (x, y), coordonnées du dessin. */
    public void setMain(float x, float y) {
        if (x == mainX && y == mainY && hasMain) return;
        mainX = x;
        mainY = y;
        hasMain = true;
        invalidateSelf();
    }

    /** Écran inversé (BLINK, FLASH) : fond craie, traits en négatif, pavage à la même place. */
    public void setInverted(boolean value) {
        if (inverted == value) return;
        inverted = value;
        line.setColor(value ? negative(Hex.FOND) : Hex.FOND);
        main.setColor(value ? negative(Hex.TRAIT) : Hex.TRAIT);
        invalidateSelf();
    }

    public boolean inverted() {
        return inverted;
    }

    private static int negative(int color) {
        return 0xFF000000 | (~color & 0x00FFFFFF);
    }

    /**
     * Pose ce fond sur host et garde sa case principale centrée sur target, même quand
     * target bouge (défilement, mise en page). Une cible INVISIBLE garde sa place (le chargeur
     * ou une capture la remplace) : le pavage ne bouge pas. Seule une cible GONE le recentre.
     */
    public void follow(final View host, final View target) {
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
                    setMain(b[0] - a[0] + t.getWidth() / 2f, b[1] - a[1] + t.getHeight() / 2f);
                } else if (hasMain) {
                    clearMain();
                }
                return true;
            }
        });
    }

    /** Vrai si la vue occupe sa place à l'écran, même INVISIBLE (pas GONE, parents affichés). */
    private static boolean placed(View view) {
        if (view.getVisibility() == View.GONE || view.getWindowToken() == null) return false;
        android.view.ViewParent parent = view.getParent();
        while (parent instanceof View) {
            if (((View) parent).getVisibility() != View.VISIBLE) return false;
            parent = parent.getParent();
        }
        return true;
    }

    /** Change la vue suivie par follow() (par exemple le chargeur, puis l'icône). */
    public void retarget(View target) {
        followed = target;
    }

    public void clearMain() {
        hasMain = false;
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        canvas.drawColor(inverted ? 0xFFF1F3F4 : 0xFF000000);
        float w = r * (float) Math.sqrt(3);
        float dy = 1.5f * r;
        float ox = hasMain ? mainX : b.exactCenterX();
        float oy = hasMain ? mainY : b.exactCenterY();
        int rows = (int) Math.ceil(b.height() / dy) + 4;
        int cols = (int) Math.ceil(b.width() / w) + 4;
        int firstRow = (int) Math.floor((b.top - oy) / dy) - 1;
        int firstCol = (int) Math.floor((b.left - ox) / w) - 1;
        for (int row = firstRow; row < firstRow + rows; row++) {
            float cy = oy + row * dy;
            float shift = (row & 1) != 0 ? w / 2 : 0;
            for (int col = firstCol; col < firstCol + cols; col++) {
                float cx = ox + col * w + shift;
                if (hasMain && row == 0 && col == 0) continue;
                canvas.drawPath(Hex.outline(cx, cy, r), line);
                for (int k = 0; k < 3; k++) {
                    canvas.drawLine(Hex.x(cx, r, k), Hex.y(cy, r, k), Hex.x(cx, r, k + 3), Hex.y(cy, r, k + 3), line);
                }
            }
        }
        // La case principale en dernier : les bords fins de ses voisines passeraient sinon
        // au milieu de son trait épais, qui paraîtrait creux par endroits
        if (hasMain) canvas.drawPath(Hex.outline(ox, oy, r), main);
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
