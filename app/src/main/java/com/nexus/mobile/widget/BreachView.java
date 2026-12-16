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

    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int TRAIT = Hex.TRAIT;
    private static final int NOIR = 0xFF000000;
    private static final int ALERTE_TEXTE = 0xFFFF7A70;
    /** Accès accordé : l'hexagone se remplit de cyan, avec une coche noire. */
    public static final int CYAN = 0xFF00E5FF;
    private static final long STEP_MS = 80;

    private final float r;
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint diamondLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint word = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path diamond = new Path();
    private final Path check = new Path();
    private final Paint checkLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean granted;
    private final String[] lines = new String[3];
    private String status = "";
    private boolean statusAlert;
    private float progress;
    private boolean loading = true;
    private boolean pressed;
    private boolean online = true;
    private int step;
    private final Runnable spin = new Runnable() {
        @Override
        public void run() {
            step = (step + 1) % 6;
            invalidate();
            if (loading) postDelayed(this, STEP_MS);
        }
    };

    public BreachView(Context context, Typeface pixel, Typeface mono) {
        super(context);
        r = Hex.tile(context);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(Hex.mainLine(context));
        outline.setStrokeJoin(Paint.Join.MITER);
        outline.setColor(TRAIT);
        fill.setColor(CRAIE);
        diamondLine.setStyle(Paint.Style.STROKE);
        diamondLine.setStrokeWidth(Pixels.dp(context, 2));
        diamondLine.setColor(CRAIE);
        checkLine.setStyle(Paint.Style.STROKE);
        checkLine.setStrokeWidth(Pixels.dp(context, 14));
        checkLine.setStrokeCap(Paint.Cap.SQUARE);
        checkLine.setStrokeJoin(Paint.Join.MITER);
        checkLine.setColor(NOIR);
        small.setTypeface(mono);
        small.setTextSize(Pixels.dp(context, 12));
        word.setTypeface(pixel);
        word.setTextAlign(Paint.Align.CENTER);
        word.setTextSize(Pixels.dp(context, 40));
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
        if (value && !Pixels.calm(getContext())) postDelayed(spin, STEP_MS);
        invalidate();
    }

    public void setOnline(boolean value) {
        online = value;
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
        return Pixels.dp(getContext(), 18);
    }

    /** Centre de l'hexagone : le bloc entier (lignes, hexagone, bouton, statut) est centré. */
    public float hexX() {
        return getWidth() / 2f;
    }

    public float hexY() {
        float text = 3 * lineHeight();
        float gap = Pixels.dp(getContext(), 22);
        float below = r + Pixels.dp(getContext(), 40);
        float block = text + gap + 2 * r + below;
        float top = Math.max(Pixels.dp(getContext(), 8), (getHeight() - block) / 2);
        return top + text + gap + r;
    }

    /** Vrai si (x, y) tombe sur le bouton (avec un peu de marge pour le doigt). */
    public boolean onButton(float x, float y) {
        float bx = hexX();
        float by = hexY() + r;
        float w = r * (float) Math.sqrt(3) / 2;
        float dx = Math.abs(x - bx) / (w + Pixels.dp(getContext(), 10));
        float dy = Math.abs(y - (by + r / 2)) / (r / 2 + Pixels.dp(getContext(), 10));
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
        if (loading && !Pixels.calm(getContext())) postDelayed(spin, STEP_MS);
    }

    // --- Dessin ---------------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = hexX();
        float cy = hexY();
        float w = r * (float) Math.sqrt(3) / 2;

        // Les lignes discrètes : à mi-chemin entre le bord et l'hexagone, et centrées en hauteur
        // entre la barre du haut et le sommet de l'hexagone. Hôte et IP en blanc.
        float textX = (cx - w) / 2;
        float y = (cy - r - 3 * lineHeight()) / 2 + small.getTextSize();
        for (int i = 0; i < 3; i++) {
            if (lines[i] != null && !lines[i].isEmpty()) {
                small.setColor(i < 2 ? CRAIE : BRUME);
                canvas.drawText(lines[i], textX, y, small);
            }
            y += lineHeight();
        }

        // L'hexagone : parts remplies dans le sens des aiguilles d'une montre
        int filled = (int) Math.floor(progress * 6 + 0.0001f);
        if (loading) canvas.drawPath(Hex.slice(cx, cy, r, step), fill);
        for (int k = 0; k < filled; k++) canvas.drawPath(Hex.slice(cx, cy, r, k), fill);
        if (granted) {
            fill.setColor(CYAN);
            canvas.drawPath(Hex.outline(cx, cy, r), fill);
            fill.setColor(CRAIE);
            outline.setColor(CYAN);
        }
        canvas.drawPath(Hex.outline(cx, cy, r), outline);
        outline.setColor(TRAIT);
        boolean full = filled >= 6 || granted;
        if (granted) {
            // La coche, à la place de la croix
            float u = r * 0.36f;
            check.reset();
            check.moveTo(cx - u, cy + u * 0.05f);
            check.lineTo(cx - u * 0.3f, cy + u * 0.72f);
            check.lineTo(cx + u, cy - u * 0.6f);
            canvas.drawPath(check, checkLine);
        } else {
            outline.setColor(full ? NOIR : TRAIT);
            float c = r * 0.42f;
            for (int angle : new int[]{-30, 30}) {
                float dx = c * (float) Math.cos(Math.toRadians(angle));
                float dy = c * (float) Math.sin(Math.toRadians(angle));
                canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, outline);
            }
            outline.setColor(TRAIT);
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
            fill.setColor(NOIR);
            canvas.drawPath(diamond, fill);
            fill.setColor(CRAIE);
            canvas.drawPath(diamond, diamondLine);
            word.setColor(CRAIE);
        } else {
            fill.setColor(ready ? CRAIE : 0xFF343A3F);
            canvas.drawPath(diamond, fill);
            fill.setColor(CRAIE);
            word.setColor(ready ? NOIR : BRUME);
        }
        float textY = by + r / 2 - (word.descent() + word.ascent()) / 2;
        canvas.drawText("HACK", cx, textY, word);

        // La ligne d'état, centrée sous le bouton
        small.setColor(granted ? CYAN : statusAlert ? ALERTE_TEXTE : BRUME);
        float sw = small.measureText(status);
        canvas.drawText(status, cx - sw / 2, by + r + Pixels.dp(getContext(), 26), small);
    }
}
