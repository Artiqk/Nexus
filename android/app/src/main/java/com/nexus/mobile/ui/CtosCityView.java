package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

import com.nexus.mobile.widget.Hex;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.TimerBar;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * CITY : la vraie carte autour de soi, dessinée façon Nexus sur du noir, et la case
 * principale posée sur la case du centre. TRAFFIC montre les feux (rouges et verts qui
 * changent), BLACKOUT les fenêtres allumées des bâtiments. Toucher la case lance une vague
 * cyan qui éteint tout ce qu'elle touche (les feux clignotent ensuite à l'orange) ; la
 * toucher encore rallume, des bords vers le centre. Glisser de côté change de programme.
 * Rien de réel n'est touché : la carte est un dessin.
 */
final class CtosCityView extends View {

    interface Listener {
        void onProgram(int program);

        /** Toucher la case quand il n'y a pas (encore) de carte : réessayer. */
        void onRetry();

        /** Le doigt est sur la case (l'écran s'inverse) ou l'a quittée. */
        void onPressed(boolean down);
    }

    static final int TRAFFIC = 0;
    static final int BLACKOUT = 1;
    static final String[] NAMES = {"TRAFFIC", "BLACKOUT"};
    static final String[] ICONS = {"traffic_b2", "power"};

    // Couleurs de la carte : propres au dessin de la ville (feux, fenêtres), pas à l'interface
    private static final int ROAD = 0xFF2E3439;
    private static final int ROAD_MAJOR = 0xFF3A4147;
    private static final int BUILDING = 0xFF111416;
    private static final int BUILDING_EDGE = 0xFF262B30;
    private static final int GREEN = 0xFF22E07A;
    private static final int RED = 0xFFFF2A2A;
    private static final int AMBER = 0xFFFFB000;
    private static final int DEAD = 0xFF2A2F33;
    private static final int WINDOW = 0xFFFFD27A;

    private static final long REVEAL_MS = 1200;
    private static final long WAVE_MS = 1400;
    private static final long DARK_MS = 400;
    private static final long BLINK_MS = 500;
    private static final long CYCLE_MS = 8000;
    private static final float SWIPE_DP = 60;
    private static final int RINGS = 3;
    private static final float RING_GAP_DP = 55;
    private static final float WINDOW_M2 = 160;
    private static final int MAX_WINDOWS = 5;

    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dots = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pixels = new Paint();
    private final TextPaint status;
    private final TextPaint hint;
    private final TextPaint sim;
    private final TimerBar bar;
    private final Rect box = new Rect();
    private final boolean calm;

    private CtosMap map;
    private Bitmap base;
    private int baseW;
    private int baseH;
    private long revealStart;
    /** Feux et fenêtres, en pixels de la vue, et leur distance au centre. */
    private float[] lights = new float[0];
    private float[] lightD = new float[0];
    private int[] lightPhase = new int[0];
    private float[] windows = new float[0];
    private float[] windowD = new float[0];
    private float maxD = 1;

    private int program = TRAFFIC;
    private final boolean[] down = new boolean[2];
    private final long[] downAt = {-1, -1};
    private final long[] upAt = {-1, -1};

    /** Chargement : la légende de la barre (null : pas de chargement) et son début. */
    private String loading;
    private long loadStart;
    /** Pas de carte : ce qui l'explique (« NO MAP · OFFLINE »), ou null. */
    private String problem;
    private String problemHint;

    /** Le doigt sur la case : tout l'écran s'inverse, comme la page de commande. */
    private boolean pressed;
    private final Paint negative = new Paint();
    private float downX;
    private float downY;

    CtosCityView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        calm = Pixels.calm(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        dots.setStrokeCap(Paint.Cap.SQUARE);
        pixels.setFilterBitmap(false);
        status = CtosFull.paint(Ui.mono(context), Pixels.dp(context, 14), Palette.BRUME, 0.15f);
        status.setTextAlign(Paint.Align.CENTER);
        hint = CtosFull.paint(Ui.mono(context), Pixels.dp(context, 13), Palette.CRAIE_ENFONCEE, 0.08f);
        hint.setTextAlign(Paint.Align.CENTER);
        sim = CtosFull.paint(Ui.mono(context), Pixels.dp(context, 9), Palette.ENCRE_DOUCE, 0.2f);
        sim.setTextAlign(Paint.Align.RIGHT);
        bar = new TimerBar(context, Ui.text(context), Ui.mono(context), Ui.bold(context));
        negative.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[]{
                -1, 0, 0, 0, 255,
                0, -1, 0, 0, 255,
                0, 0, -1, 0, 255,
                0, 0, 0, 1, 0,
        }));
        setClickable(true);
    }

    private float dp(float v) {
        return Pixels.dp(getContext(), v);
    }

    int program() {
        return program;
    }

    void setProgram(int value) {
        program = value;
        invalidate();
    }

    void setLoading(String legend) {
        if (loading == null) loadStart = SystemClock.uptimeMillis();
        loading = legend;
        problem = null;
        invalidate();
    }

    void setProblem(String state, String hintText) {
        loading = null;
        problem = state;
        problemHint = hintText;
        invalidate();
    }

    void setMap(CtosMap value) {
        map = value;
        loading = null;
        problem = null;
        base = null;
        down[0] = down[1] = false;
        downAt[0] = downAt[1] = upAt[0] = upAt[1] = -1;
        revealStart = calm ? 0 : SystemClock.uptimeMillis();
        invalidate();
    }

    boolean hasMap() {
        return map != null;
    }

    int signals() {
        return map == null ? 0 : map.signals.length / 2;
    }

    int buildings() {
        return map == null ? 0 : map.buildings.size();
    }

    // --- Géométrie ---------------------------------------------------------------------------

    private float cx() {
        return getWidth() / 2f;
    }

    private float cy() {
        int[] at = new int[2];
        getLocationInWindow(at);
        return getRootView().getHeight() / 2f - at[1];
    }

    private float radius() {
        return Hex.tile(getContext());
    }

    /** Pixels par mètre : la demi-diagonale de l'écran couvre les 500 m chargés. */
    private float scale() {
        return (float) Math.hypot(getWidth(), getHeight()) / 2f / CtosMap.RADIUS_M;
    }

    /** Dessine une fois routes et bâtiments, et place feux et fenêtres. */
    private void build() {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0 || map == null) return;
        baseW = w;
        baseH = h;
        float s = scale();
        float ox = cx();
        float oy = cy();
        base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(base);
        c.drawColor(Palette.NOIR);
        Path path = new Path();
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < map.roads.size(); i++) {
                boolean big = map.major.get(i);
                if (big != (pass == 1)) continue;
                float[] line = map.roads.get(i);
                path.reset();
                path.moveTo(ox + line[0] * s, oy + line[1] * s);
                for (int k = 2; k < line.length; k += 2) path.lineTo(ox + line[k] * s, oy + line[k + 1] * s);
                stroke.setColor(big ? ROAD_MAJOR : ROAD);
                stroke.setStrokeWidth(dp(big ? 8 : 4));
                c.drawPath(path, stroke);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        Random random = new Random(Double.doubleToLongBits(map.lat) ^ Double.doubleToLongBits(map.lon));
        List<Float> win = new ArrayList<>();
        stroke.setStrokeWidth(dp(1));
        stroke.setColor(BUILDING_EDGE);
        for (float[] b : map.buildings) {
            path.reset();
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int k = 0; k < b.length; k += 2) {
                float x = ox + b[k] * s;
                float y = oy + b[k + 1] * s;
                if (k == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
            path.close();
            paint.setColor(BUILDING);
            c.drawPath(path, paint);
            c.drawPath(path, stroke);
            // Les fenêtres : une pour WINDOW_M2 m² environ, au hasard dans le bâtiment
            float area = (maxX - minX) * (maxY - minY) / (s * s);
            int n = Math.max(1, Math.min(MAX_WINDOWS, Math.round(area / WINDOW_M2)));
            float padX = (maxX - minX) * 0.2f;
            float padY = (maxY - minY) * 0.2f;
            for (int k = 0; k < n; k++) {
                if (random.nextInt(3) == 0) continue; // toutes ne sont pas allumées
                win.add(minX + padX + random.nextFloat() * (maxX - minX - 2 * padX));
                win.add(minY + padY + random.nextFloat() * (maxY - minY - 2 * padY));
            }
        }
        maxD = (float) Math.hypot(w, h) / 2f + 1;
        windows = new float[win.size()];
        windowD = new float[win.size() / 2];
        for (int i = 0; i < win.size(); i++) windows[i] = win.get(i);
        for (int i = 0; i < windowD.length; i++) windowD[i] = (float) Math.hypot(windows[2 * i] - ox, windows[2 * i + 1] - oy);
        // Les feux, sauf ceux cachés sous la case
        List<Float> keep = new ArrayList<>();
        for (int i = 0; i + 1 < map.signals.length; i += 2) {
            float x = ox + map.signals[i] * s;
            float y = oy + map.signals[i + 1] * s;
            if (Math.hypot(x - ox, y - oy) < radius() + dp(8)) continue;
            keep.add(x);
            keep.add(y);
        }
        lights = new float[keep.size()];
        lightD = new float[keep.size() / 2];
        lightPhase = new int[keep.size() / 2];
        for (int i = 0; i < keep.size(); i++) lights[i] = keep.get(i);
        for (int i = 0; i < lightD.length; i++) {
            lightD[i] = (float) Math.hypot(lights[2 * i] - ox, lights[2 * i + 1] - oy);
            lightPhase[i] = random.nextInt((int) CYCLE_MS);
        }
    }

    // --- États ------------------------------------------------------------------------------

    /** Toucher la case : coupe ou rallume le programme affiché. */
    private void toggle() {
        long now = SystemClock.uptimeMillis();
        int p = program;
        down[p] = !down[p];
        if (down[p]) {
            downAt[p] = calm ? now - WAVE_MS : now;
            upAt[p] = -1;
        } else {
            upAt[p] = calm ? now - WAVE_MS : now;
        }
        Sfx.released(getContext());
        announceForAccessibility(down[p] ? (p == TRAFFIC ? "Signals down" : "Grid down") : (p == TRAFFIC ? "Signals back" : "Power back"));
        invalidate();
    }

    boolean isDown(int p) {
        return down[p];
    }

    /** Quand la vague de coupure a atteint la distance d (ms depuis le début), ou -1. */
    private long hitAt(int p, float d, long now) {
        if (downAt[p] < 0) return -1;
        long kill = downAt[p] + (long) (d / maxD * WAVE_MS);
        if (upAt[p] >= 0) {
            // Retour du courant : des bords vers le centre
            long back = upAt[p] + (long) ((maxD - d) / maxD * WAVE_MS);
            if (now >= back) return -1;
        }
        return now >= kill ? kill : -1;
    }

    // --- Dessin ----------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() == 0) return;
        long now = SystemClock.uptimeMillis();
        boolean animate = false;
        if (map != null && (base == null || baseW != getWidth() || baseH != getHeight())) build();
        if (pressed) canvas.saveLayer(0, 0, getWidth(), getHeight(), negative);
        float ox = cx();
        float oy = cy();
        float r = radius();
        if (base != null) {
            float reveal = revealStart == 0 ? 1 : (now - revealStart) / (float) REVEAL_MS;
            if (reveal < 1) {
                // La carte se dessine du centre vers les bords
                canvas.drawColor(Palette.NOIR);
                canvas.save();
                Path clip = new Path();
                clip.addCircle(ox, oy, maxD * reveal, Path.Direction.CW);
                canvas.clipPath(clip);
                canvas.drawBitmap(base, 0, 0, null);
                canvas.restore();
                animate = true;
            } else {
                canvas.drawBitmap(base, 0, 0, null);
            }
            animate |= program == TRAFFIC ? drawLights(canvas, now) : drawWindows(canvas, now);
        } else {
            canvas.drawColor(Palette.NOIR);
        }
        // Les bandes noires en haut (en-tête) et en bas (rail), pour que le texte se lise
        shade(canvas, 0, dp(150), true);
        shade(canvas, getHeight() - dp(110), getHeight(), false);

        boolean isDown = map != null && down[program];
        long since = isDown ? now - downAt[program] : 0;
        // La vague cyan qui part de la case, et les anneaux tant que c'est coupé
        long waveStart = isDown ? downAt[program] : upAt[program];
        if (map != null && waveStart >= 0 && now - waveStart < WAVE_MS) {
            float k = (now - waveStart) / (float) WAVE_MS;
            float wr = isDown ? r + (maxD - r) * k : maxD - (maxD - r) * k;
            stroke.setColor(Palette.CYAN);
            stroke.setStrokeWidth(dp(3));
            stroke.setAlpha(Math.round(255 * (1 - k * 0.7f)));
            canvas.drawPath(Hex.outline(ox, oy, wr), stroke);
            stroke.setAlpha(255);
            animate = true;
        }
        if (isDown) {
            for (int k = 1; k <= RINGS; k++) {
                stroke.setColor(Palette.CYAN);
                stroke.setStrokeWidth(dp(3 - k * 0.7f));
                stroke.setAlpha(Math.round(255 * (0.7f - k * 0.18f)));
                canvas.drawPath(Hex.outline(ox, oy, r + k * dp(RING_GAP_DP)), stroke);
            }
            stroke.setAlpha(255);
        }
        mainHex(canvas, ox, oy, r, isDown);

        // L'état et l'indice sous la case, sur un fond noir doux
        float y = oy + r + dp(28);
        paint.setColor(0xCC000000);
        canvas.drawRect(0, y - dp(22), getWidth(), y + dp(36), paint);
        String state;
        String next;
        int color = Palette.BRUME;
        if (loading != null) {
            state = "\\\\LOADING MAP";
            next = null;
            paint.setColor(Palette.NOIR);
            canvas.drawRect(0, y + dp(14), getWidth(), y + dp(120), paint);
            drawBar(canvas, y + dp(20), loading, now - loadStart);
            animate = true;
        } else if (problem != null) {
            state = problem;
            next = problemHint;
            color = Palette.ALERTE_TEXTE;
        } else if (map == null) {
            state = "\\\\LOCATING";
            next = "the map loads once, then stays on this phone";
        } else if (program == TRAFFIC) {
            int n = lightD.length;
            state = isDown ? "\\\\" + n + " SIGNALS DOWN · " + clock(since) : n == 0 ? "\\\\NO SIGNALS NEARBY" : "\\\\" + n + " SIGNALS · LIVE";
            next = isDown ? "tap to bring them back" : n == 0 ? "swipe to BLACKOUT" : "tap to take them all down";
        } else {
            state = isDown ? "\\\\GRID DOWN · " + clock(since) : "\\\\" + String.format(Locale.ROOT, "%,d", map.buildings.size()).replace(',', ' ') + " BUILDINGS · POWERED";
            next = isDown ? "tap to restore power" : "tap to cut the grid";
        }
        status.setColor(isDown ? Palette.CYAN : color);
        canvas.drawText(state, ox, y, status);
        if (next != null) canvas.drawText(next, ox, y + dp(24), hint);
        if (isDown) animate = true; // le temps défile
        canvas.drawText("SIM", getWidth() - dp(12), getHeight() - dp(10), sim);
        if (pressed) canvas.restore();
        if (animate || (map != null && !calm)) postInvalidateOnAnimation();
    }

    private void shade(Canvas canvas, float top, float bottom, boolean fromTop) {
        paint.setShader(new LinearGradient(0, top, 0, bottom,
                fromTop ? Palette.NOIR : 0x00000000, fromTop ? 0x00000000 : Palette.NOIR, Shader.TileMode.CLAMP));
        canvas.drawRect(0, top, getWidth(), bottom, paint);
        paint.setShader(null);
    }

    private boolean drawLights(Canvas canvas, long now) {
        int n = lightD.length;
        float size = dp(7);
        for (int i = 0; i < n; i++) {
            long hit = hitAt(TRAFFIC, lightD[i], now);
            int color;
            if (hit >= 0) {
                long after = now - hit;
                color = after < DARK_MS || ((after - DARK_MS) / BLINK_MS) % 2 == 1 ? DEAD : AMBER;
            } else {
                color = ((now + lightPhase[i]) % CYCLE_MS) < CYCLE_MS / 2 ? GREEN : RED;
            }
            dots.setColor(color);
            canvas.drawCircle(lights[2 * i], lights[2 * i + 1], size / 2, dots);
        }
        return n > 0;
    }

    private boolean drawWindows(Canvas canvas, long now) {
        int n = windowD.length;
        float[] lit = new float[n * 2];
        int count = 0;
        for (int i = 0; i < n; i++) {
            if (hitAt(BLACKOUT, windowD[i], now) >= 0) continue;
            lit[count++] = windows[2 * i];
            lit[count++] = windows[2 * i + 1];
        }
        dots.setColor(WINDOW);
        dots.setStrokeWidth(dp(2.5f));
        canvas.drawPoints(lit, 0, count, dots);
        return downAt[BLACKOUT] >= 0 && (now - downAt[BLACKOUT] < WAVE_MS || (upAt[BLACKOUT] >= 0 && now - upAt[BLACKOUT] < WAVE_MS));
    }

    private void mainHex(Canvas canvas, float x, float y, float r, boolean active) {
        Path outline = Hex.outline(x, y, r);
        paint.setColor(Palette.NOIR);
        canvas.drawPath(outline, paint);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        stroke.setColor(Palette.GRILLE);
        stroke.setStrokeWidth(Hex.line(getContext()));
        for (int k = 0; k < 3; k++) canvas.drawLine(Hex.x(x, r, k), Hex.y(y, r, k), Hex.x(x, r, k + 3), Hex.y(y, r, k + 3), stroke);
        stroke.setColor(active ? Palette.CYAN : Palette.TRAIT);
        stroke.setStrokeWidth(Hex.mainLine(getContext()) * (active ? 1.25f : 1));
        canvas.drawPath(outline, stroke);
        stroke.setColor(Palette.TRAIT);
        stroke.setStrokeWidth(Hex.mainLine(getContext()));
        Hex.cross(canvas, x, y, r * Hex.CROSS_RATIO, stroke);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        int s = Pixels.GRID * Math.max(1, (int) (CtosFull.iconSize(getContext()) / Pixels.GRID));
        int left = Math.round(x - s / 2f);
        int top = Math.round(y - s / 2f);
        box.set(left, top, left + s, top + s);
        canvas.drawBitmap(Pixels.bitmap(getContext(), ICONS[program]), null, box, pixels);
    }

    private void drawBar(Canvas canvas, float top, String legend, long elapsed) {
        float side = dp(20);
        bar.set("MAP", legend, elapsed, -1);
        int width = Math.round(getWidth() - 2 * side);
        bar.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        bar.layout(0, 0, width, bar.getMeasuredHeight());
        canvas.save();
        canvas.translate(side, top);
        bar.draw(canvas);
        canvas.restore();
    }

    private static String clock(long ms) {
        long s = ms / 1000;
        return s / 60 + ":" + String.format(Locale.ROOT, "%02d", s % 60);
    }

    private boolean insideHex(float x, float y) {
        float dx = Math.abs(x - cx());
        float dy = Math.abs(y - cy());
        float r = radius();
        return dx <= r * Hex.HALF_WIDTH && dy <= r - dx * Hex.SLOPE;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                press(insideHex(downX, downY));
                return true;
            case MotionEvent.ACTION_MOVE:
                // Sorti de la case : l'inversion s'annule, et rien ne partira
                if (pressed && !insideHex(event.getX(), event.getY())) press(false);
                return true;
            case MotionEvent.ACTION_CANCEL:
                press(false);
                return true;
            case MotionEvent.ACTION_UP:
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                boolean wasPressed = pressed;
                press(false);
                if (Math.abs(dx) > dp(SWIPE_DP) && Math.abs(dx) > Math.abs(dy)) {
                    program = program == TRAFFIC ? BLACKOUT : TRAFFIC;
                    Haptics.tick(this);
                    listener.onProgram(program);
                    invalidate();
                } else if (wasPressed && insideHex(event.getX(), event.getY())) {
                    if (map == null) listener.onRetry();
                    else toggle();
                }
                return true;
            default:
                return true;
        }
    }

    private void press(boolean down) {
        if (pressed == down) return;
        pressed = down;
        listener.onPressed(down);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        base = null;
        super.onDetachedFromWindow();
    }
}
