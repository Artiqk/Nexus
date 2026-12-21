package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.View;

/**
 * L'écran HACK de l'affichage simple : la case principale du fond (un hexagone au trait
 * épais, avec sa croix), trois lignes discrètes au-dessus (hôte, IP, agent), et collés à
 * son sommet du bas les deux triangles du fond, remplis de blanc, qui forment le bouton
 * HACK. Maintenir le bouton remplit l'hexagone part par part ; plein, l'accès est accordé.
 * Pendant la lecture du profil, l'hexagone tourne comme le chargeur.
 */
public class BreachView extends View {

    // Tailles, en dp
    private static final float DIAMOND_LINE_DP = 2;
    private static final float SMALL_TEXT_DP = 12;
    private static final float WORD_TEXT_DP = 40;
    /** Largeur utile du mot dans le losange, en part de sa demi-largeur. */
    private static final float WORD_ROOM = 1.1f;
    private static final float LINE_HEIGHT_DP = 18;
    /** Lignes à puces : carré de BULLET_DP, marge de page, capitales espacées. */
    private static final float BULLET_DP = 4;
    private static final float BULLET_SHRINK = 0.75f;
    private static final float BULLET_SIDE_DP = 20;
    private static final float BULLET_GAP_DP = 10;
    private static final float BULLET_TEXT_DP = 11;
    private static final float BULLET_SPACING = 0.2f;
    /** Milieu des capitales, en part de la hauteur au-dessus de la ligne de base. */
    private static final float CAP_MIDDLE = 0.36f;
    /** Entre les lignes de texte et le sommet de l'hexagone. */
    private static final float TEXT_GAP_DP = 22;
    /** Sous l'hexagone : le bouton et la ligne d'état. */
    private static final float BELOW_DP = 40;
    private static final float MIN_TOP_DP = 8;
    /** Marge autour du bouton pour le doigt. */
    private static final float TOUCH_SLOP_DP = 10;
    private static final float STATUS_BELOW_DP = 26;
    
    /** Trois lignes d'information au-dessus de l'hexagone ; les deux premières en blanc. */
    private static final int LINES = 3;
    private static final int WHITE_LINES = 2;
    /** L'hexagone compte six parts. */
    private static final int SLICES = Hex.SIDES;
    /** Évite qu'un 0,999… d'arrondi ne remplisse une part de moins. */
    private static final float ROUNDING = 0.0001f;
    
    // La coche et la croix, en fractions du rayon


    private final float r;
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint diamondLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint word = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path diamond = new Path();
    private final int[] here = new int[2];
    private final Paint checkLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean granted;
    private final String[] lines = new String[LINES];
    private String status = "";
    private boolean statusAlert;
    private float progress;
    private boolean loading = true;
    private boolean pressed;
    private boolean online = true;
    /** Le mot du losange quand HACK est verrouillé : OFFLINE ou UNREACHABLE. */
    private String lockedLabel = "OFFLINE";
    private int step;
    private final Runnable spin = new Runnable() {
        @Override
        public void run() {
            step = (step + 1) % SLICES;
            invalidate();
            if (loading) postDelayed(this, Timing.LOADER_STEP_MS);
        }
    };

    public BreachView(Context context, Typeface pixel, Typeface mono) {
        super(context);
        r = Hex.tile(context);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(Hex.mainLine(context));
        outline.setStrokeJoin(Paint.Join.MITER);
        outline.setColor(Palette.TRAIT);
        fill.setColor(Palette.CRAIE);
        diamondLine.setStyle(Paint.Style.STROKE);
        diamondLine.setStrokeWidth(Pixels.dp(context, DIAMOND_LINE_DP));
        diamondLine.setColor(Palette.CRAIE);
        checkLine.setStyle(Paint.Style.STROKE);
        checkLine.setStrokeWidth(Hex.markLine(context));
        checkLine.setStrokeCap(Paint.Cap.SQUARE);
        checkLine.setStrokeJoin(Paint.Join.MITER);
        checkLine.setColor(Palette.NOIR);
        small.setTypeface(mono);
        small.setTextSize(Pixels.dp(context, SMALL_TEXT_DP));
        word.setTypeface(pixel);
        word.setTextAlign(Paint.Align.CENTER);
        word.setTextSize(Pixels.dp(context, WORD_TEXT_DP));
        setClickable(true);
        setContentDescription("Hold HACK to breach");
    }

    // --- État -------------------------------------------------------------------------------

    /** Les trois lignes au-dessus de l'hexagone (une ligne vide est sautée). */
    public void setLines(String host, String ip, String agent) {
        lines[0] = host;
        lines[1] = ip;
        lines[2] = agent;
        invalidate();
    }

    /** La petite ligne sous le bouton. */
    public void setStatus(String text, boolean alert) {
        status = text == null ? "" : text;
        statusAlert = alert;
        invalidate();
    }

    public void setLoading(boolean value) {
        if (loading == value) return;
        loading = value;
        removeCallbacks(spin);
        if (value && !Pixels.calm(getContext())) postDelayed(spin, Timing.LOADER_STEP_MS);
        invalidate();
    }

    public void setOnline(boolean value) {
        setOnline(value, "OFFLINE");
    }

    /** Hors service : {@code label} remplace HACK dans le losange. */
    public void setOnline(boolean value, String label) {
        online = value;
        lockedLabel = label;
        invalidate();
    }

    /** De 0 à 1 : la part de l'hexagone remplie. */
    public void setProgress(float value) {
        progress = Math.max(0, Math.min(1, value));
        invalidate();
    }

    /** Accès accordé : hexagone cyan et coche noire à la place de la croix. */
    public void setGranted(boolean value) {
        granted = value;
        invalidate();
    }

    public void setPressed2(boolean value) {
        pressed = value;
        invalidate();
    }

    // --- Géométrie ----------------------------------------------------------------------------

    private float lineHeight() {
        return Pixels.dp(getContext(), LINE_HEIGHT_DP);
    }

    /** Centre de l'hexagone : au centre de l'écran (la case du centre du pavage fixe), si les
     *  lignes au-dessus et le bouton en dessous ont la place ; sinon le bloc est centré. */
    public float hexX() {
        return getWidth() / 2f;
    }

    public float hexY() {
        float text = LINES * lineHeight();
        float gap = Pixels.dp(getContext(), TEXT_GAP_DP);
        float below = r + Pixels.dp(getContext(), BELOW_DP);
        float lo = Pixels.dp(getContext(), MIN_TOP_DP) + text + gap + r;
        float hi = getHeight() - below - r;
        if (getWindowToken() != null && lo <= hi) {
            getLocationInWindow(here);
            float want = getRootView().getHeight() / 2f - here[1];
            return Math.max(lo, Math.min(hi, want));
        }
        float block = text + gap + 2 * r + below;
        float top = Math.max(Pixels.dp(getContext(), MIN_TOP_DP), (getHeight() - block) / 2);
        return top + text + gap + r;
    }

    /** Vrai si (x, y) tombe sur le bouton (avec un peu de marge pour le doigt). */
    public boolean onButton(float x, float y) {
        float bx = hexX();
        float by = hexY() + r;
        float w = r * (float) Math.sqrt(3) / 2;
        float dx = Math.abs(x - bx) / (w + Pixels.dp(getContext(), TOUCH_SLOP_DP));
        float dy = Math.abs(y - (by + r / 2)) / (r / 2 + Pixels.dp(getContext(), TOUCH_SLOP_DP));
        return dx + dy <= 1;
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(spin);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (loading && !Pixels.calm(getContext())) postDelayed(spin, Timing.LOADER_STEP_MS);
    }

    // --- Dessin ---------------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = hexX();
        float cy = hexY();
        float w = r * (float) Math.sqrt(3) / 2;

        // Les lignes à puces, en capitales espacées, sur la marge de la page, centrées en hauteur
        // entre la barre du haut et le sommet de l'hexagone. Les deux premières en blanc.
        float side = Pixels.dp(getContext(), BULLET_SIDE_DP);
        float dot = Pixels.dp(getContext(), BULLET_DP);
        float textX = side + dot + Pixels.dp(getContext(), BULLET_GAP_DP);
        float y = (cy - r - LINES * lineHeight()) / 2 + small.getTextSize();
        small.setLetterSpacing(BULLET_SPACING);
        float smallSize = small.getTextSize();
        small.setTextSize(Pixels.dp(getContext(), BULLET_TEXT_DP));
        for (int i = 0; i < LINES; i++) {
            if (lines[i] != null && !lines[i].isEmpty()) {
                small.setColor(i < WHITE_LINES ? Palette.CRAIE : Palette.BRUME);
                String text = lines[i].toUpperCase(java.util.Locale.ROOT);
                // Un peu plus petite si elle déborde, puis raccourcie
                float room = getWidth() - textX - side;
                small.setTextSize(Pixels.dp(getContext(), BULLET_TEXT_DP));
                float wide = small.measureText(text);
                if (wide > room) small.setTextSize(small.getTextSize() * Math.max(BULLET_SHRINK, room / wide));
                while (text.length() > 1 && small.measureText(text) > room) text = text.substring(0, text.length() - 2) + "…";
                float mid = y + small.ascent() * CAP_MIDDLE;
                fill.setColor(i < WHITE_LINES ? Palette.CRAIE : Palette.BRUME);
                canvas.drawRect(side, mid - dot / 2, side + dot, mid + dot / 2, fill);
                fill.setColor(Palette.CRAIE);
                canvas.drawText(text, textX, y, small);
            }
            y += lineHeight();
        }
        small.setLetterSpacing(0);
        small.setTextSize(smallSize);

        // L'hexagone : parts remplies dans le sens des aiguilles d'une montre
        int filled = (int) Math.floor(progress * SLICES + ROUNDING);
        if (loading) canvas.drawPath(Hex.slice(cx, cy, r, step), fill);
        for (int k = 0; k < filled; k++) canvas.drawPath(Hex.slice(cx, cy, r, k), fill);
        if (granted) {
            fill.setColor(Palette.CYAN);
            canvas.drawPath(Hex.outline(cx, cy, r), fill);
            fill.setColor(Palette.CRAIE);
            outline.setColor(Palette.CYAN);
        }
        canvas.drawPath(Hex.outline(cx, cy, r), outline);
        outline.setColor(Palette.TRAIT);
        boolean full = filled >= SLICES || granted;
        if (granted) {
            // La coche, à la place de la croix
            Hex.check(canvas, cx, cy, r, checkLine);
        } else {
            outline.setColor(full ? Palette.NOIR : Palette.TRAIT);
            Hex.cross(canvas, cx, cy, r * Hex.CROSS_RATIO, outline);
            outline.setColor(Palette.TRAIT);
        }

        // Le bouton : les deux triangles du fond sous le sommet du bas, d'un seul tenant
        float by = cy + r;
        diamond.reset();
        diamond.moveTo(cx, by);
        diamond.lineTo(cx + w, by + r / 2);
        diamond.lineTo(cx, by + r);
        diamond.lineTo(cx - w, by + r / 2);
        diamond.close();
        boolean ready = online && !loading;
        if (pressed || full) {
            // Fond noir pour cacher les traits du pavage, puis le contour seul
            fill.setColor(Palette.NOIR);
            canvas.drawPath(diamond, fill);
            fill.setColor(Palette.CRAIE);
            canvas.drawPath(diamond, diamondLine);
            word.setColor(Palette.CRAIE);
        } else {
            fill.setColor(ready ? Palette.CRAIE : Palette.ACIER);
            canvas.drawPath(diamond, fill);
            fill.setColor(Palette.CRAIE);
            word.setColor(ready ? Palette.NOIR : Palette.BRUME);
        }
        // Hors service : OFFLINE ou UNREACHABLE remplace HACK, réduit s'il dépasse du losange
        String label = online ? "HACK" : lockedLabel;
        float size = word.getTextSize();
        float room = w * WORD_ROOM;
        if (word.measureText(label) > room) word.setTextSize(size * room / word.measureText(label));
        float textY = by + r / 2 - (word.descent() + word.ascent()) / 2;
        canvas.drawText(label, cx, textY, word);
        word.setTextSize(size);

        // La ligne d'état, centrée sous le bouton
        small.setColor(granted ? Palette.CYAN : statusAlert ? Palette.ALERTE_TEXTE : Palette.BRUME);
        float sw = small.measureText(status);
        canvas.drawText(status, cx - sw / 2, by + r + Pixels.dp(getContext(), STATUS_BELOW_DP), small);
    }
}
