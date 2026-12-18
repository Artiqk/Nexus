package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.OverScroller;

import java.util.Locale;

/**
 * Un texte en lecture seule, en police à chasse fixe, avec les numéros de ligne à gauche.
 * Seules les lignes visibles sont dessinées, et seulement leur morceau visible : un fichier
 * de 1 Mo défile aussi vite qu'un petit. On le fait défiler dans les deux sens (avec
 * l'élan), et on l'agrandit en pinçant.
 */
public class TextPageView extends View {

    private static final float TEXT_SP = 13;
    private static final float MIN_ZOOM = 0.6f;
    private static final float MAX_ZOOM = 3f;
    private static final float PAD_DP = 12;
    /** Entre les numéros et le texte. */
    private static final float GUTTER_GAP_DP = 14;
    private static final String TAB = "    ";

    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ScaleGestureDetector pinch;
    private final GestureDetector gestures;
    private final OverScroller scroller;
    private final float baseSize;
    private final float pad;
    private final float gutterGap;
    private String[] lines = new String[0];
    private int longest;
    private float zoom = 1f;
    private float scrollLeft;
    private float scrollTop;

    public TextPageView(Context context, Typeface mono) {
        super(context);
        baseSize = Pixels.sp(context, TEXT_SP);
        pad = Pixels.dp(context, PAD_DP);
        gutterGap = Pixels.dp(context, GUTTER_GAP_DP);
        text.setTypeface(mono);
        text.setColor(Palette.CRAIE);
        number.setTypeface(mono);
        number.setColor(Palette.TRAIT);
        number.setTextAlign(Paint.Align.RIGHT);
        applyZoom();
        scroller = new OverScroller(context);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAround(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                scroller.forceFinished(true);
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent first, MotionEvent e, float dx, float dy) {
                moveTo(scrollLeft + dx, scrollTop + dy);
                return true;
            }

            @Override
            public boolean onFling(MotionEvent first, MotionEvent e, float vx, float vy) {
                scroller.fling(Math.round(scrollLeft), Math.round(scrollTop), Math.round(-vx), Math.round(-vy),
                        0, Math.round(maxLeft()), 0, Math.round(maxTop()));
                postInvalidateOnAnimation();
                return true;
            }
        });
    }

    /** Le texte à afficher ; les tabulations deviennent quatre espaces. */
    public void setText(String value) {
        String[] split = value.split("\r?\n|\r", -1);
        longest = 0;
        for (int i = 0; i < split.length; i++) {
            split[i] = split[i].replace("\t", TAB);
            longest = Math.max(longest, split[i].length());
        }
        lines = split;
        zoom = 1f;
        applyZoom();
        scrollLeft = 0;
        scrollTop = 0;
        scroller.forceFinished(true);
        invalidate();
    }

    public int lineCount() {
        return lines.length;
    }

    private void applyZoom() {
        text.setTextSize(baseSize * zoom);
        number.setTextSize(baseSize * zoom);
    }

    private float charWidth() {
        return text.measureText("M");
    }

    private float lineHeight() {
        return text.getFontSpacing();
    }

    private float gutter() {
        String widest = String.format(Locale.ROOT, "%d", Math.max(1, lines.length));
        return pad + number.measureText(widest) + gutterGap;
    }

    private float maxLeft() {
        return Math.max(0, longest * charWidth() + pad - (getWidth() - gutter()));
    }

    private float maxTop() {
        return Math.max(0, lines.length * lineHeight() + 2 * pad - getHeight());
    }

    /** Pas View.scrollTo : le canevas ne bouge pas, seul le texte est décalé au dessin. */
    private void moveTo(float left, float top) {
        // Un geste aberrant (vitesse infinie) ne doit pas perdre la position
        if (Float.isNaN(left) || Float.isNaN(top)) return;
        scrollLeft = Math.max(0, Math.min(maxLeft(), left));
        scrollTop = Math.max(0, Math.min(maxTop(), top));
        invalidate();
    }

    /** Agrandit en gardant sous les doigts la même ligne et la même colonne. */
    private void zoomAround(float target, float fx, float fy) {
        float next = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, target));
        if (next == zoom) return;
        float oldGutter = gutter();
        float column = (scrollLeft + fx - oldGutter) / charWidth();
        float row = (scrollTop + fy - pad) / lineHeight();
        zoom = next;
        applyZoom();
        moveTo(column * charWidth() - fx + gutter(), row * lineHeight() - fy + pad);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        pinch.onTouchEvent(event);
        if (!pinch.isInProgress()) gestures.onTouchEvent(event);
        return true;
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            moveTo(scroller.getCurrX(), scroller.getCurrY());
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        moveTo(scrollLeft, scrollTop);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(Palette.NOIR);
        if (lines.length == 0) return;
        float height = lineHeight();
        float charW = charWidth();
        float gutter = gutter();
        float baseline = -text.ascent();
        int first = Math.max(0, (int) ((scrollTop - pad) / height));
        int last = Math.min(lines.length - 1, (int) ((scrollTop - pad + getHeight()) / height) + 1);
        // Seules les colonnes visibles de chaque ligne
        int fromColumn = (int) (scrollLeft / charW);
        int columns = (int) ((getWidth() - gutter) / charW) + 2;
        canvas.save();
        canvas.clipRect(gutter - gutterGap / 2, 0, getWidth(), getHeight());
        for (int i = first; i <= last; i++) {
            String line = lines[i];
            if (fromColumn >= line.length()) continue;
            float y = pad + i * height - scrollTop + baseline;
            String part = line.substring(fromColumn, Math.min(line.length(), fromColumn + columns));
            canvas.drawText(part, gutter + fromColumn * charW - scrollLeft, y, text);
        }
        canvas.restore();
        for (int i = first; i <= last; i++) {
            float y = pad + i * height - scrollTop + baseline;
            canvas.drawText(Integer.toString(i + 1), gutter - gutterGap, y, number);
        }
    }
}
