package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * Animation d'ouverture, de HACK au menu : écran noir où quatre lignes de connexion se
 * tapent, puis le menu (déjà dessiné dessous) se dévoile, soit par un hexagone cyan qui
 * s'ouvre au centre (IRIS), soit par une onde cyan qui traverse le pavage (WAVE). Au début
 * du dévoilement, le menu joue sa propre entrée (voir SimpleMenu.intro). Un toucher
 * n'importe où passe directement au menu.
 */
public class IntroOverlay extends View {

    public static final int IRIS = 1;
    public static final int WAVE = 2;

    /** Une ligne de connexion commence tous les LINE_MS et se tape en TYPE_MS. */
    private static final long LINE_MS = 110;
    private static final long TYPE_MS = 70;
    /** Les lignes, plus un temps sur « > ready ». */
    private static final long LOG_MS = 480;
    private static final long IRIS_MS = 340;
    private static final long WAVE_MS = 660;
    private static final long BLINK_MS = 80;
    private static final long PULSE_MS = 100;
    private static final float TEXT_SP = 12;
    private static final float LOG_LEFT_DP = 24;
    /** La première ligne, en part de la hauteur de l'écran. */
    private static final float LOG_TOP = 0.42f;
    private static final float LOG_STEP_DP = 22;
    private static final float CURSOR_W_DP = 7;
    private static final float IRIS_START_DP = 30;
    private static final float EDGE_DP = 3;
    private static final float GLOW_DP = 16;
    private static final int GLOW_ALPHA = 77;
    private static final int BAND_FILL_ALPHA = 26;
    private static final float PULSE_FROM_DP = 20;
    private static final float PULSE_GROW_DP = 120;

    public interface Done {
        void done();
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] lines;
    private final int style;
    private final float tile;
    private final long start = SystemClock.uptimeMillis();
    private Runnable reveal;
    private Done done;
    private boolean revealed;
    private boolean over;
    private boolean ticked;

    public IntroOverlay(Context context, int style, String name, Typeface mono) {
        super(context);
        this.style = style;
        lines = new String[]{"> handshake " + name.toLowerCase(Locale.ROOT), "> session key ...... ok", "> commands mounted", "> ready"};
        tile = Hex.tile(context);
        text.setTypeface(mono);
        text.setTextSize(Pixels.sp(context, TEXT_SP));
        setClickable(true);
        setContentDescription("Opening animation, tap to skip");
    }

    /** Durée totale du style : de quoi garantir la fin si aucune image n'est dessinée. */
    public static long total(int style) {
        return LOG_MS + (style == WAVE ? WAVE_MS : IRIS_MS);
    }

    /** Appelé une fois, quand le menu commence à se dévoiler (ou au toucher). */
    public void setReveal(Runnable value) {
        reveal = value;
    }

    public void setDone(Done value) {
        done = value;
    }

    private void startReveal() {
        if (revealed) return;
        revealed = true;
        if (reveal != null) reveal.run();
    }

    /** Fin de l'animation (ou toucher) : une seule fois. */
    public void finish() {
        if (over) return;
        over = true;
        startReveal();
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
        if (over || t >= total(style)) {
            finish();
            return;
        }
        if (t < LOG_MS) {
            canvas.drawColor(Palette.NOIR);
            drawLog(canvas, t);
        } else {
            startReveal();
            float p = (t - LOG_MS) / (float) (style == WAVE ? WAVE_MS : IRIS_MS);
            if (style == WAVE) drawWave(canvas, p, t - LOG_MS);
            else drawIris(canvas, p);
        }
        postInvalidateOnAnimation();
    }

    /** Les lignes se tapent l'une après l'autre ; un curseur clignote après la dernière lettre. */
    private void drawLog(Canvas canvas, long t) {
        float x = Pixels.dp(getContext(), LOG_LEFT_DP);
        float top = getHeight() * LOG_TOP;
        float step = Pixels.dp(getContext(), LOG_STEP_DP);
        float endX = -1;
        float endY = 0;
        for (int i = 0; i < lines.length; i++) {
            long since = t - i * LINE_MS;
            if (since < 0) break;
            String line = lines[i];
            String typed = line.substring(0, (int) Math.min(line.length(), since * line.length() / TYPE_MS));
            text.setColor(i == lines.length - 1 ? Palette.CYAN : Palette.BRUME);
            float y = top + i * step;
            canvas.drawText(typed, x, y, text);
            endX = x + text.measureText(typed);
            endY = y;
        }
        if (endX >= 0 && (t / BLINK_MS) % 2 == 0) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Palette.CRAIE);
            float size = text.getTextSize();
            canvas.drawRect(endX + 2, endY - size * 0.9f, endX + 2 + Pixels.dp(getContext(), CURSOR_W_DP), endY + size * 0.15f, paint);
        }
        if (!ticked) {
            ticked = true;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    /** Le noir et les lignes, percés d'un hexagone qui s'ouvre (accéléré) jusqu'à couvrir l'écran. */
    private void drawIris(Canvas canvas, float p) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float from = Pixels.dp(getContext(), IRIS_START_DP);
        // Un hexagone couvre l'écran quand son apothème dépasse la demi-diagonale
        float cover = (float) Math.hypot(cx, cy) / Hex.HALF_WIDTH;
        float r = from + (cover - from) * p * p * p;
        Path hole = Hex.outline(cx, cy, r);
        canvas.save();
        canvas.clipOutPath(hole);
        canvas.drawColor(Palette.NOIR);
        drawLog(canvas, LOG_MS);
        canvas.restore();
        edge(canvas, hole);
    }

    /** Une onde part du centre : le menu paraît dans le disque, les cases du fond qu'elle passe s'allument. */
    private void drawWave(Canvas canvas, float p, long t) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float reach = (float) Math.hypot(cx, cy) + tile;
        float r = reach * (1 - (1 - p) * (1 - p) * (1 - p));
        Path disc = new Path();
        disc.addCircle(cx, cy, r, Path.Direction.CW);
        canvas.save();
        canvas.clipOutPath(disc);
        canvas.drawColor(Palette.NOIR);
        drawLog(canvas, LOG_MS);
        canvas.restore();
        // Le même pavage que HexBackdrop (centré sur l'écran) : les cases au front de l'onde
        float w = tile * (float) Math.sqrt(3);
        float dy = 1.5f * tile;
        int rows = (int) Math.ceil(cy / dy) + 1;
        int cols = (int) Math.ceil(cx / w) + 1;
        paint.setStrokeWidth(Hex.line(getContext()));
        for (int row = -rows; row <= rows; row++) {
            float y = cy + row * dy;
            float shift = (row & 1) != 0 ? w / 2 : 0;
            for (int col = -cols - 1; col <= cols; col++) {
                float x = cx + col * w + shift;
                float behind = r - (float) Math.hypot(x - cx, y - cy);
                if (behind < 0 || behind > tile) continue;
                float glow = 1 - behind / tile;
                Path cell = Hex.outline(x, y, tile);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Palette.CYAN);
                paint.setAlpha(Math.round(BAND_FILL_ALPHA * glow));
                canvas.drawPath(cell, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setAlpha(Math.round(255 * glow));
                canvas.drawPath(cell, paint);
            }
        }
        if (t < PULSE_MS) {
            float q = t / (float) PULSE_MS;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Pixels.dp(getContext(), EDGE_DP));
            paint.setColor(Palette.CYAN);
            paint.setAlpha(Math.round(255 * (1 - q)));
            canvas.drawPath(Hex.outline(cx, cy, Pixels.dp(getContext(), PULSE_FROM_DP + PULSE_GROW_DP * q)), paint);
        }
    }

    /** Le bord de l'iris : un halo cyan large et pâle, puis le trait plein. */
    private void edge(Canvas canvas, Path hole) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Palette.CYAN);
        paint.setAlpha(GLOW_ALPHA);
        paint.setStrokeWidth(Pixels.dp(getContext(), GLOW_DP));
        canvas.drawPath(hole, paint);
        paint.setAlpha(255);
        paint.setStrokeWidth(Pixels.dp(getContext(), EDGE_DP));
        canvas.drawPath(hole, paint);
    }
}
