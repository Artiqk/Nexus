package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/**
 * Animation d'ouverture A, de HACK au menu (0,6 s en tout) : l'écran se déchire (bandes
 * décalées, fantômes rouge et cyan, une ligne de balayage blanche), puis le noir, où la
 * grille d'hexagones pousse depuis le centre pendant que le nom du PC s'écrit lettre par
 * lettre. Ensuite le menu paraît (son titre se déchiffre, voir SimpleMenu). Un toucher
 * n'importe où passe directement au menu.
 */
public class IntroOverlay extends View {

    /** La déchirure. */
    public static final long GLITCH_MS = 120;
    /** Le noir et la grille, jusqu'au menu. */
    public static final long REVEAL_MS = 350;
    private static final int BANDS = 7;
    private static final float BAND_MAX_DP = 46;
    private static final float SHIFT_MAX_DP = 28;
    private static final float SCAN_DP = 2;
    private static final float NAME_DP = 34;
    private static final float NAME_LEFT_DP = 20;
    private static final float NAME_TOP_DP = 48;
    private static final float GRID_LINE_DP = 1;
    private static final int GRID_ALPHA = 150;
    private static final int GHOST_ALPHA = 140;
    private static final int RINGS = 4;

    public interface Done {
        void done();
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private final String name;
    private final long start = SystemClock.uptimeMillis();
    private Done done;
    private boolean over;
    private boolean ticked;

    public IntroOverlay(Context context, String name, Typeface pixel) {
        super(context);
        this.name = name;
        text.setTypeface(pixel);
        text.setColor(Palette.CRAIE);
        text.setTextSize(Pixels.dp(context, NAME_DP));
        setClickable(true);
        setContentDescription("Opening animation, tap to skip");
    }

    public void setDone(Done value) {
        done = value;
    }

    /** Fin de l'animation (ou toucher) : une seule fois. */
    public void finish() {
        if (over) return;
        over = true;
        if (done != null) done.done();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) finish();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long t = SystemClock.uptimeMillis() - start;
        if (t >= REVEAL_MS) {
            canvas.drawColor(Palette.NOIR);
            finish();
            return;
        }
        if (t < GLITCH_MS) drawGlitch(canvas, t);
        else drawReveal(canvas, (t - GLITCH_MS) / (float) (REVEAL_MS - GLITCH_MS));
        postInvalidateOnAnimation();
    }

    /** Bandes horizontales décalées, fantômes rouge et cyan, une ligne blanche qui descend. */
    private void drawGlitch(Canvas canvas, long t) {
        int w = getWidth();
        int h = getHeight();
        canvas.drawColor(Palette.NOIR & 0x99FFFFFF);
        for (int i = 0; i < BANDS; i++) {
            float top = random.nextFloat() * h;
            float band = Pixels.dp(getContext(), BAND_MAX_DP) * (0.2f + random.nextFloat());
            float shift = (random.nextFloat() - 0.5f) * 2 * Pixels.dp(getContext(), SHIFT_MAX_DP);
            paint.setColor(i % 2 == 0 ? Palette.ALERTE : Palette.CYAN);
            paint.setAlpha(GHOST_ALPHA);
            canvas.drawRect(Math.max(0, shift), top, Math.min(w, w + shift), top + band, paint);
        }
        paint.setColor(Palette.BLANC);
        float y = h * t / (float) GLITCH_MS;
        canvas.drawRect(0, y, w, y + Pixels.dp(getContext(), SCAN_DP), paint);
    }

    /** Le noir ; la grille pousse depuis le centre, le nom s'écrit. */
    private void drawReveal(Canvas canvas, float p) {
        canvas.drawColor(Palette.NOIR);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float reach = (float) Math.hypot(cx, cy) * p;
        paint.setColor(Palette.CYAN);
        paint.setAlpha(Math.round(GRID_ALPHA * (1 - p * 0.5f)));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Pixels.dp(getContext(), GRID_LINE_DP));
        for (int ring = 1; ring <= RINGS; ring++) {
            float r = reach * ring / RINGS;
            canvas.drawPath(Hex.outline(cx, cy, r), paint);
        }
        // Les trois grands axes de la grille
        for (int k = 0; k < Hex.SIDES / 2; k++) {
            canvas.drawLine(Hex.x(cx, reach, k), Hex.y(cy, reach, k), Hex.x(cx, reach, k + Hex.SIDES / 2), Hex.y(cy, reach, k + Hex.SIDES / 2), paint);
        }
        paint.setStyle(Paint.Style.FILL);
        int letters = Math.min(name.length(), Math.round(name.length() * Math.min(1, p * 1.3f)));
        String typed = name.substring(0, letters);
        float x = Pixels.dp(getContext(), NAME_LEFT_DP);
        float baseline = Pixels.dp(getContext(), NAME_TOP_DP);
        canvas.drawText(typed, x, baseline, text);
        if (letters < name.length()) {
            // Le curseur, un bloc blanc après la dernière lettre
            float left = x + text.measureText(typed);
            paint.setColor(Palette.CRAIE);
            canvas.drawRect(left, baseline - text.getTextSize() * 0.8f, left + text.getTextSize() * 0.45f, baseline, paint);
        }
        if (letters > 0 && !ticked) {
            ticked = true;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }
}
