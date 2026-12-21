package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

import com.nexus.mobile.widget.Hex;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.TimerBar;

/**
 * Un plein écran CTOS (intrusion, transfert, trace, autodestruction) : une vue dessinée à la
 * main, image après image, sur une ligne du temps. Commandes cachées : volume bas saute au
 * prochain temps fort (skip), tenir le coin haut gauche 2 s quitte. Rien de réel ne se passe.
 */
abstract class CtosFull extends View {

    interface Exit {
        /** finished : le programme est allé au bout (sinon on l'a quitté par le coin). */
        void exit(boolean finished);
    }

    private static final long CORNER_HOLD_MS = 2000;
    private static final float CORNER_DP = 72;
    private static final float SIDE_DP = 20;
    /** L'icône de la page : sa boîte de 176 dp, 92 % de sa hauteur (BigIconView). */
    private static final float ICON_BOX_DP = 176;
    private static final float ICON_HEIGHT_FILL = 0.92f;

    private final long start = SystemClock.uptimeMillis();
    private long shift;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Exit exit;
    private boolean stopped;
    private boolean leaving;
    private final TimerBar bar;
    private final Rect box = new Rect();
    private final Paint pixels = new Paint();
    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final boolean calm;
    final float side;
    /** Le pavage discret derrière (null : fond noir uni). */
    private HexBackdrop grid;

    CtosFull(Context context, Exit exit) {
        super(context);
        this.exit = exit;
        calm = Pixels.calm(context);
        side = dp(SIDE_DP);
        bar = new TimerBar(context, Ui.text(context), Ui.mono(context), Ui.bold(context));
        pixels.setFilterBitmap(false);
        stroke.setStyle(Paint.Style.STROKE);
        setClickable(true);
        setKeepScreenOn(true);
    }

    /** Le pavage du fond, aligné sur la case du centre. */
    void withGrid() {
        grid = new HexBackdrop(getContext());
    }

    final float dp(float value) {
        return Pixels.dp(getContext(), value);
    }

    /** Le temps du programme, en ms, sauts compris. */
    final long t() {
        return SystemClock.uptimeMillis() - start + shift;
    }

    /** Le prochain temps fort après t, ou -1 s'il n'y en a plus. */
    abstract long nextBeat(long t);

    abstract void paint(Canvas canvas, long t);

    /** Un toucher n'importe où (hors coin). */
    void tapped() {
    }

    /** Volume bas : saute au prochain temps fort. */
    final void skip() {
        long now = t();
        long next = nextBeat(now);
        if (next > now) shift += next - now;
        invalidate();
    }

    final void finish(boolean finished) {
        if (stopped) return;
        stopped = true;
        handler.removeCallbacksAndMessages(null);
        exit.exit(finished);
    }

    final void later(Runnable action, long ms) {
        handler.postDelayed(action, ms);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() == 0) return;
        if (grid != null) {
            grid.setBounds(0, 0, getWidth(), getHeight());
            grid.alignTo(cx(), cy());
            grid.draw(canvas);
        } else {
            canvas.drawColor(Palette.NOIR);
        }
        paint(canvas, t());
        if (!stopped) postInvalidateOnAnimation();
    }

    float cx() {
        return getWidth() / 2f;
    }

    /** Le centre de la case principale : le centre de la fenêtre, comme partout. */
    float cy() {
        return getRootView().getHeight() / 2f - topInWindow();
    }

    private float topInWindow() {
        int[] at = new int[2];
        getLocationInWindow(at);
        return at[1];
    }

    float radius() {
        return Hex.tile(getContext());
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                leaving = event.getX() < dp(CORNER_DP) && event.getY() < dp(CORNER_DP);
                if (leaving) handler.postDelayed(() -> finish(false), CORNER_HOLD_MS);
                return true;
            case MotionEvent.ACTION_UP:
                if (leaving) {
                    leaving = false;
                    handler.removeCallbacksAndMessages(null);
                } else if (!stopped) {
                    tapped();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                leaving = false;
                handler.removeCallbacksAndMessages(null);
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopped = true;
        handler.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    // --- Dessin partagé ------------------------------------------------------------------------

    static TextPaint paint(Typeface face, float px, int color, float spacing) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(face);
        p.setTextSize(px);
        p.setColor(color);
        p.setLetterSpacing(spacing);
        return p;
    }

    /** La barre-minuteur, dessinée à la hauteur top, sur toute la largeur moins les marges. */
    final float drawBar(Canvas canvas, float top, String title, String legend, long elapsed, float progress) {
        bar.set(title, legend, elapsed, progress);
        int width = Math.round(getWidth() - 2 * side);
        bar.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        bar.layout(0, 0, width, bar.getMeasuredHeight());
        canvas.save();
        canvas.translate(side, top);
        bar.draw(canvas);
        canvas.restore();
        return top + bar.getMeasuredHeight();
    }

    /** La case principale : noire, ses diagonales, son bord, la croix ±30° et l'icône. */
    final void mainHex(Canvas canvas, float cx, float cy, float r, int edge, String icon) {
        fill.setColor(Palette.NOIR);
        Path outline = Hex.outline(cx, cy, r);
        canvas.drawPath(outline, fill);
        stroke.setColor(Palette.GRILLE);
        stroke.setStrokeWidth(Hex.line(getContext()));
        for (int k = 0; k < 3; k++) canvas.drawLine(Hex.x(cx, r, k), Hex.y(cy, r, k), Hex.x(cx, r, k + 3), Hex.y(cy, r, k + 3), stroke);
        stroke.setColor(edge);
        stroke.setStrokeWidth(Hex.mainLine(getContext()));
        canvas.drawPath(outline, stroke);
        stroke.setColor(Palette.TRAIT);
        Hex.cross(canvas, cx, cy, r * Hex.CROSS_RATIO, stroke);
        if (icon != null) icon(canvas, icon, cx, cy, iconSize(getContext()), null);
    }

    /** La taille de l'icône de la case principale, la même que sur la page (sans rapetisser en plein écran). */
    static float iconSize(Context context) {
        return Pixels.dp(context, ICON_BOX_DP) * ICON_HEIGHT_FILL;
    }

    /** Une part du bord en cyan, de 0 à 1 (l'anneau du transfert). */
    final void ring(Canvas canvas, float cx, float cy, float r, float part, int color) {
        PathMeasure measure = new PathMeasure(Hex.outline(cx, cy, r), true);
        Path done = new Path();
        measure.getSegment(0, measure.getLength() * Math.max(0, Math.min(1, part)), done, true);
        stroke.setColor(color);
        stroke.setStrokeWidth(Hex.mainLine(getContext()) * 1.5f);
        stroke.setStrokeCap(Paint.Cap.SQUARE);
        canvas.drawPath(done, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    /** Une icône 16 px agrandie par un multiple entier, au plus size. */
    final void icon(Canvas canvas, String name, float cx, float cy, float size, android.graphics.ColorFilter filter) {
        int s = Pixels.GRID * Math.max(1, (int) (size / Pixels.GRID));
        int left = Math.round(cx - s / 2f);
        int top = Math.round(cy - s / 2f);
        box.set(left, top, left + s, top + s);
        Bitmap bitmap = Pixels.bitmap(getContext(), name);
        pixels.setColorFilter(filter);
        canvas.drawBitmap(bitmap, null, box, pixels);
    }

    /** Une étiquette noire sur blanc (\\NAME) à gauche, en police pixel. */
    final float tag(Canvas canvas, TextPaint pixel, String text, float top) {
        float pad = dp(3);
        float h = pixel.getTextSize() + 2 * pad;
        fill.setColor(Palette.CRAIE);
        canvas.drawRect(side, top, getWidth() - side, top + h, fill);
        pixel.setColor(Palette.NOIR);
        Paint.FontMetrics m = pixel.getFontMetrics();
        canvas.drawText(text, side + dp(6), top + h / 2 - (m.ascent + m.descent) / 2, pixel);
        return top + h;
    }

    /** Un texte centré horizontalement, base en y. */
    final void center(Canvas canvas, String text, float y, TextPaint p) {
        p.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, cx(), y, p);
        p.setTextAlign(Paint.Align.LEFT);
    }
}
