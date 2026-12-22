package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Les lignes à puces de l'écran HACK (trois au plus), en capitales espacées, centrées en hauteur.
 * Posées d'un coup (set), ou écrites lettre après lettre avec un curseur en bloc (type).
 */
public class TypedLines extends View {

    // Tailles, en dp
    private static final float LINE_HEIGHT_DP = 18;
    private static final float DOT_DP = 4;
    private static final float DOT_GAP_DP = 10;
    private static final float TEXT_DP = 11;
    private static final float CURSOR_WIDTH_DP = 7;
    private static final float SPACING = 0.2f;
    /** Une ligne trop longue rétrécit jusque-là, puis se coupe. */
    private static final float SHRINK = 0.75f;
    /** Milieu des capitales, en part de la hauteur au-dessus de la ligne de base. */
    private static final float CAP_MIDDLE = 0.36f;
    /** Les deux premières lignes en blanc, la troisième en gris. */
    private static final int WHITE_LINES = 2;
    private static final int LETTERS_PER_STEP = 2;

    private final Paint block = new Paint();
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final List<String> lines = new ArrayList<>();
    /** Lettres déjà écrites, toutes lignes confondues ; -1 : tout est là, sans curseur. */
    private int typed = -1;
    private Runnable after;
    private final Runnable step = new Runnable() {
        @Override
        public void run() {
            typed += LETTERS_PER_STEP;
            if (typed >= length()) {
                typed = -1;
                after.run();
            } else {
                postDelayed(this, Timing.TYPE_MS);
            }
            invalidate();
        }
    };

    public TypedLines(Context context, Typeface mono) {
        super(context);
        text.setTypeface(mono);
        text.setLetterSpacing(SPACING);
    }

    /** Les lignes d'un coup ; une ligne vide est sautée. */
    public void set(String... values) {
        removeCallbacks(step);
        typed = -1;
        lines.clear();
        for (String value : values) if (value != null && !value.isEmpty()) lines.add(value.toUpperCase(Locale.ROOT));
        setContentDescription(String.join(". ", lines));
        invalidate();
    }

    /** Écrit les lignes l'une après l'autre, puis appelle after. D'un coup si les animations sont coupées. */
    public void type(Runnable after, String... values) {
        set(values);
        if (Pixels.calm(getContext())) {
            post(after);
            return;
        }
        this.after = after;
        typed = 0;
        postDelayed(step, Timing.TYPE_MS);
    }

    private int length() {
        int total = 0;
        for (String line : lines) total += line.length();
        return total;
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(step);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Context c = getContext();
        float dot = Pixels.dp(c, DOT_DP);
        float x = getPaddingLeft() + dot + Pixels.dp(c, DOT_GAP_DP);
        float room = getWidth() - getPaddingRight() - x;
        float height = Pixels.dp(c, LINE_HEIGHT_DP);
        float y = (getHeight() - lines.size() * height) / 2 + Pixels.dp(c, TEXT_DP);
        int left = typed;
        for (int i = 0; i < lines.size(); i++) {
            if (typed >= 0 && left <= 0 && i > 0) return;
            String line = lines.get(i);
            // La taille vient de la ligne entière : elle ne change pas pendant qu'elle s'écrit
            text.setTextSize(Pixels.dp(c, TEXT_DP));
            float wide = text.measureText(line);
            if (wide > room) text.setTextSize(text.getTextSize() * Math.max(SHRINK, room / wide));
            String shown = line;
            while (shown.length() > 1 && text.measureText(shown) > room) shown = shown.substring(0, shown.length() - 2) + "…";
            boolean writing = typed >= 0 && left < line.length();
            if (writing) shown = shown.substring(0, Math.min(shown.length(), left));
            int color = i < WHITE_LINES ? Palette.CRAIE : Palette.BRUME;
            float middle = y + text.ascent() * CAP_MIDDLE;
            block.setColor(color);
            canvas.drawRect(getPaddingLeft(), middle - dot / 2, getPaddingLeft() + dot, middle + dot / 2, block);
            text.setColor(color);
            canvas.drawText(shown, x, y, text);
            if (writing) {
                float at = x + text.measureText(shown);
                canvas.drawRect(at, y + text.ascent(), at + Pixels.dp(c, CURSOR_WIDTH_DP), y + text.descent(), block);
                return;
            }
            left -= line.length();
            y += height;
        }
    }
}
