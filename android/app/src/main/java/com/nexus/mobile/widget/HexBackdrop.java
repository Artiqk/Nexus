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
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;

/**
 * Fond des écrans : un pavage sans espace de grands hexagones, chacun divisé en six par ses
 * diagonales, avec des facettes grises ou hachurées tirées au sort (toujours les mêmes pour
 * une même case). Depuis 0.14, le pavage est construit autour du centre de l'écran : il est
 * au même endroit sur toutes les pages. La case « principale » (l'icône de la commande, le
 * chargeur, l'hexagone HACK) est posée sur la case du centre (follow), et seulement si la
 * page n'a pas la place, le pavage la suit ailleurs.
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
    /** Appui maintenu : part de la case principale remplie, de 0 à 1. */
    private float fill;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Texture : une part sur deux un peu plus claire (facettes), et des lignes de balayage. */
    private final Paint facetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint facetLight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hatchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scanPaint = new Paint();
    private final int[] here = new int[2];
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

    /**
     * Battement : une vague de carrés part de la case principale à beatStart, puis toutes les
     * WAVE_BEAT_MS jusqu'à beatEnd. Les vagues déjà parties finissent leur course. -1 : aucune.
     */
    private long beatStart = -1;
    private long beatEnd;
    private final Paint wavePaint = new Paint();
    private final float square;
    /** Portée de la vague, en rayons de case : assez pour sortir de l'écran. */
    private static final float WAVE_REACH = 6;
    private static final float WAVE_SQUARE_DP = 16;
    /** Le front : une bande de deux carrés et demi. */
    private static final float WAVE_BAND = 2.5f;
    /** La traînée : environ un carré sur trois (sur 1024), moins clair que le front. */
    private static final int TRAIL_SHARE = 358;
    private static final float TRAIL_ALPHA = 0.45f;
    private static final int GHOST_ALPHA = 34;

    /** Facettes : grises (deux tons) ou hachurées, tirées au sort ; le reste reste noir. */
    private static final int FACET_ALPHA = 5;
    private static final int FACET_LIGHT_ALPHA = 10;
    /** Parts du tirage (sur 100) : au-dessus de DIM grise, de LIGHT gris clair, de HATCH hachurée. */
    private static final int DIM_FROM = 55;
    private static final int LIGHT_FROM = 80;
    private static final int HATCH_FROM = 91;
    private static final float HATCH_PERIOD_DP = 4;
    private static final int HATCH_DEGREES = 30;
    private static final int HATCH_COLOR = 0xFF16181B;
    private static final int HATCH_GAP_COLOR = 0xFF050606;
    private static final int SCAN_ALPHA = 7;
    /** Traits du pavage : GRILLE à 70 % (0.22), pour que le fond ne gêne plus la lecture. */
    static final int GRID_COLOR = 0xFF1B1E21;
    private static final float SCAN_PERIOD_DP = 3;

    public HexBackdrop(Context context) {
        r = Hex.tile(context);
        square = Pixels.dp(context, WAVE_SQUARE_DP);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Hex.line(context));
        line.setColor(GRID_COLOR);
        main.setStyle(Paint.Style.STROKE);
        main.setStrokeWidth(Hex.mainLine(context));
        main.setColor(Palette.TRAIT);
        fillPaint.setColor(Palette.ALERTE);
        facetPaint.setColor(Palette.BLANC);
        facetPaint.setAlpha(FACET_ALPHA);
        facetLight.setColor(Palette.BLANC);
        facetLight.setAlpha(FACET_LIGHT_ALPHA);
        blackPaint.setColor(Palette.NOIR);
        // Hachures : des traits fins tous les quelques dp, inclinés comme les côtés des cases
        int hp = Math.max(3, Math.round(Pixels.dp(context, HATCH_PERIOD_DP)));
        Bitmap hatch = Bitmap.createBitmap(hp, hp, Bitmap.Config.ARGB_8888);
        int stroke = Math.max(1, hp / 3);
        for (int y = 0; y < hp; y++) for (int x = 0; x < hp; x++) hatch.setPixel(x, y, x < stroke ? HATCH_COLOR : HATCH_GAP_COLOR);
        BitmapShader hatchShader = new BitmapShader(hatch, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        android.graphics.Matrix rotate = new android.graphics.Matrix();
        rotate.setRotate(HATCH_DEGREES);
        hatchShader.setLocalMatrix(rotate);
        hatchPaint.setShader(hatchShader);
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

    /** L'envoi : une vague part tout de suite, puis bat tant que stopBeat() n'est pas appelé. */
    public void startBeat() {
        if (!hasMain) return;
        beatStart = SystemClock.uptimeMillis();
        beatEnd = beatStart;
        invalidateSelf();
    }

    /** Plus de nouvelle vague ; celles qui sont parties finissent. */
    public void stopBeat() {
        if (beatStart >= 0) beatEnd = Math.min(beatEnd, SystemClock.uptimeMillis());
    }

    /** Minuterie d'alimentation : le bord de la case principale en cyan, qui se vide jusqu'à 0. -1 l'efface. */
    public void setDrain(float value) {
        if (value == drain) return;
        drain = value;
        invalidateSelf();
    }

    /** Clignote le bord principal en blanc (retour visuel sur un tap) : l'écran se referme juste après. */
    public void flash() {
        drainPaint.setColor(Palette.BLANC);
        main.setColor(Palette.BLANC);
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

    /** Rouge pour lancer en maintenant (par défaut), blanc pour HACK. */
    public void setFillColor(int color) {
        fillPaint.setColor(color);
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

    /** Cache la case principale (une case ordinaire du pavage à sa place) le temps que celle du menu arrive. */
    public void showMain(boolean value) {
        if (highlight == value) return;
        highlight = value;
        invalidateSelf();
    }

    /** Écran inversé (BLINK, FLASH) : fond craie, traits en négatif, pavage à la même place. */
    public void setInverted(boolean value) {
        if (inverted == value) return;
        inverted = value;
        line.setColor(value ? Palette.negative(Palette.GRILLE) : GRID_COLOR);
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
     * Pose ce fond sur host et met target sur la case du centre de l'écran : target (et ce
     * qui bouge avec elle, mover) glisse jusqu'au centre, sans que l'hexagone sorte de bounds
     * (vues de la même fenêtre). Si bounds est trop petite, target reste à sa place et le
     * pavage la suit. Une cible INVISIBLE garde sa place ; seule une cible GONE l'efface.
     */
    public void follow(final View host, final View target, final View mover, final View bounds) {
        highlight = true;
        above = false;
        host.setBackground(this);
        final int[] a = new int[2];
        final int[] b = new int[2];
        final int[] c = new int[2];
        final float margin = main.getStrokeWidth();
        host.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                View t = target;
                if (placed(t) && t.getWidth() > 0) {
                    host.getLocationInWindow(a);
                    t.getLocationInWindow(b);
                    bounds.getLocationInWindow(c);
                    float moved = mover.getTranslationY();
                    float natural = b[1] - moved + t.getHeight() / 2f;
                    float top = c[1] - (bounds == mover ? moved : 0);
                    float lo = top + r + margin;
                    float hi = top + bounds.getHeight() - r - margin;
                    float want = host.getRootView().getHeight() / 2f;
                    float y = lo <= hi ? Math.max(lo, Math.min(hi, want)) : natural;
                    float shift = Math.round(y - natural);
                    if (Math.abs(shift - moved) >= 1) mover.setTranslationY(shift);
                    setMain(b[0] - a[0] + t.getWidth() / 2f, natural + shift - a[1]);
                } else if (hasMain) {
                    clearMain();
                }
                return true;
            }
        });
    }

    public void follow(final View host, final View target) {
        follow(host, target, target, host);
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
                View t = target;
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

    /** Le centre de l'écran (de la fenêtre), en coordonnées du dessin ; null sans vue hôte. */
    private float[] screenCenter() {
        if (!(getCallback() instanceof View)) return null;
        View host = (View) getCallback();
        if (host.getWindowToken() == null) return null;
        View root = host.getRootView();
        host.getLocationInWindow(here);
        return new float[]{root.getWidth() / 2f - here[0], root.getHeight() / 2f - here[1]};
    }

    /** Tirage fixe d'une part de case (0 à 99) : la même case garde ses facettes partout. */
    private static int roll(int row, int col, int k) {
        int h = row * 73856093 ^ col * 19349663 ^ (k + 1) * 83492791;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return (h & 0x7fffffff) % 100;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        canvas.drawColor(inverted ? Palette.CRAIE : Palette.NOIR);
        float w = r * (float) Math.sqrt(3);
        float dy = 1.5f * r;
        float[] center = hasMain ? null : screenCenter();
        float ox = hasMain ? mainX : center != null ? center[0] : b.exactCenterX();
        float oy = hasMain ? mainY : center != null ? center[1] : b.exactCenterY();
        int rows = (int) Math.ceil(b.height() / dy) + SPARE;
        int cols = (int) Math.ceil(b.width() / w) + SPARE;
        int firstRow = (int) Math.floor((b.top - oy) / dy) - 1;
        int firstCol = (int) Math.floor((b.left - ox) / w) - 1;
        boolean skipMain = hasMain && highlight;
        if (!inverted) {
            // Les facettes d'abord, puis le balayage, puis les traits par-dessus
            Path dim = new Path();
            Path light = new Path();
            Path hatched = new Path();
            for (int row = firstRow; row < firstRow + rows; row++) {
                float cy = oy + row * dy;
                float shift = (row & 1) != 0 ? w / 2 : 0;
                for (int col = firstCol; col < firstCol + cols; col++) {
                    if (skipMain && row == 0 && col == 0) continue;
                    float cx = ox + col * w + shift;
                    for (int k = 0; k < Hex.SIDES; k++) {
                        int v = roll(row, col, k);
                        if (v >= HATCH_FROM) hatched.addPath(Hex.slice(cx, cy, r, k));
                        else if (v >= LIGHT_FROM) light.addPath(Hex.slice(cx, cy, r, k));
                        else if (v >= DIM_FROM) dim.addPath(Hex.slice(cx, cy, r, k));
                    }
                }
            }
            canvas.drawPath(dim, facetPaint);
            canvas.drawPath(light, facetLight);
            canvas.drawPath(hatched, hatchPaint);
            canvas.drawRect(b, scanPaint);
        }
        for (int row = firstRow; row < firstRow + rows; row++) {
            float cy = oy + row * dy;
            float shift = (row & 1) != 0 ? w / 2 : 0;
            for (int col = firstCol; col < firstCol + cols; col++) {
                float cx = ox + col * w + shift;
                if (skipMain && row == 0 && col == 0) continue;
                canvas.drawPath(Hex.outline(cx, cy, r), line);
                for (int k = 0; k < 3; k++) {
                    canvas.drawLine(Hex.x(cx, r, k), Hex.y(cy, r, k), Hex.x(cx, r, k + 3), Hex.y(cy, r, k + 3), line);
                }
            }
        }
        if (beatStart >= 0) drawWaves(canvas, b, ox, oy);
        // La case principale en dernier : les bords fins de ses voisines passeraient sinon
        // au milieu de son trait épais, qui paraîtrait creux par endroits
        if (skipMain) {
            // Dedans : noir, sans facettes ni hachures, avec ses trois diagonales comme le pavage
            if (!down && !done) {
                if (!inverted) canvas.drawPath(Hex.outline(ox, oy, r), blackPaint);
                for (int k = 0; k < 3; k++) {
                    canvas.drawLine(Hex.x(ox, r, k), Hex.y(oy, r, k), Hex.x(ox, r, k + 3), Hex.y(oy, r, k + 3), line);
                }
            }
            // Chaque triangle paraît au début de son tour : le dernier se voit avant la fin du maintien
            int parts = (int) Math.ceil(fill * Hex.SIDES);
            for (int k = 0; k < parts; k++) canvas.drawPath(Hex.slice(ox, oy, r, k), fillPaint);
            if (ghost >= 0 && !down) canvas.drawPath(Hex.slice(ox, oy, r, ghost), ghostPaint);
            canvas.drawPath(Hex.outline(ox, oy, r), down ? downPaint : done ? donePaint : main);
            if (done && !down) Hex.check(canvas, ox, oy, r, crossPaint);
            // La croix ±30°, au trait épais du bord : toujours là (sous l'icône, pendant le
            // maintien, l'activité ou la minuterie), sauf quand la coche ou la croix noire la remplace
            if (!done && !down) Hex.cross(canvas, ox, oy, r * Hex.CROSS_RATIO, main);
            if (drain > 0 && !done && !down) {
                android.graphics.PathMeasure measure = new android.graphics.PathMeasure(Hex.outline(ox, oy, r), true);
                Path left = new Path();
                measure.getSegment(0, measure.getLength() * Math.min(1, drain), left, true);
                canvas.drawPath(left, drainPaint);
            }
            // Agent tombé : la croix noire suit les diagonales du pavage (±30°), comme celle du chargeur
            if (down) Hex.cross(canvas, ox, oy, r * Hex.CROSS_RATIO, crossPaint);
        }
    }

    /**
     * Les vagues de carrés, en forme d'hexagone autour de (ox, oy) : le front pâlit en
     * s'étendant, la traînée s'efface. Un carré touché par plusieurs vagues garde la plus forte.
     */
    private void drawWaves(Canvas canvas, Rect b, float ox, float oy) {
        long now = SystemClock.uptimeMillis();
        long life = Timing.WAVE_MS + Timing.WAVE_TRAIL_MS;
        long last = Math.min(now, beatEnd) - beatStart;
        if (now - beatStart - (last - last % Timing.WAVE_BEAT_MS) > life) {
            beatStart = -1;
            return;
        }
        long first = Math.max(0, (now - beatStart - life) / Timing.WAVE_BEAT_MS);
        long lastWave = last / Timing.WAVE_BEAT_MS;
        float reach = r * WAVE_REACH;
        float gap = Math.max(1, square / 5);
        wavePaint.setColor(inverted ? Palette.NOIR : Palette.CRAIE);
        int nx = (int) (Math.max(ox - b.left, b.right - ox) / square) + 1;
        int ny = (int) (Math.max(oy - b.top, b.bottom - oy) / square) + 1;
        for (int j = -ny; j <= ny; j++) {
            for (int i = -nx; i <= nx; i++) {
                float ax = Math.abs(i * square);
                float ay = Math.abs(j * square);
                // Le « rayon » hexagonal du carré : la case de ce rayon passe par lui
                float h = Math.max(ax / Hex.HALF_WIDTH, ay + ax * Hex.SLOPE);
                if (h <= r || h > reach) continue;
                float near = 1 - (h - r) / (reach - r);
                boolean trail = (((i * 73856093) ^ (j * 19349663)) & 1023) < TRAIL_SHARE;
                float alpha = 0;
                for (long n = first; n <= lastWave; n++) {
                    long age = now - beatStart - n * Timing.WAVE_BEAT_MS;
                    float front = r + (reach - r) * Math.min(1, (float) age / Timing.WAVE_MS);
                    if (h > front) continue;
                    if (age < Timing.WAVE_MS && h > front - square * WAVE_BAND) {
                        alpha = Math.max(alpha, near);
                    } else if (trail) {
                        float since = age - (1 - near) * Timing.WAVE_MS;
                        alpha = Math.max(alpha, TRAIL_ALPHA * near * Math.max(0, 1 - since / Timing.WAVE_TRAIL_MS));
                    }
                }
                if (alpha <= 0) continue;
                wavePaint.setAlpha((int) (255 * alpha));
                float x = ox + i * square;
                float y = oy + j * square;
                canvas.drawRect(x - square / 2 + gap / 2, y - square / 2 + gap / 2, x + square / 2 - gap / 2, y + square / 2 - gap / 2, wavePaint);
            }
        }
        invalidateSelf();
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
