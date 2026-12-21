package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.View;

import java.util.Locale;

/**
 * La barre-minuteur des longues tâches (0.14, inspirée de l'écran TRANSFER de référence) :
 * un grand mot fin (« SCANNING... »), une légende en capitales espacées, un trait blanc qui
 * se remplit de cyan (ou un segment cyan qui glisse si la fin n'est pas connue), puis le
 * temps écoulé « 00:00:01.5 » et, si on le connaît, le pourcentage en cyan à droite.
 * Pour un état en direct (live) : trait blanc seul et temps à la seconde « 00:00:37 ».
 */
public class TimerBar extends View {

    // Tailles, en dp
    private static final float WORD_DP = 30;
    private static final float CAPTION_DP = 10;
    private static final float TIME_DP = 14;
    private static final float CAPTION_GAP_DP = 6;
    private static final float RULE_GAP_DP = 5;
    private static final float RULE_DP = 1.5f;
    private static final float PROGRESS_DP = 4;
    private static final float TIME_GAP_DP = 6;
    private static final float WORD_SPACING = 0.08f;
    private static final float CAPTION_SPACING = 0.2f;
    /** Le segment qui glisse quand la fin n'est pas connue : sa part de la largeur, et un aller-retour en ms. */
    private static final float SLIDER_PART = 0.2f;
    private static final long SLIDE_MS = 1600;
    private static final long TENTHS_MS = 100;
    private static final int PERCENT = 100;

    private final TextPaint word = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint caption = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint time = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rule = new Paint();
    private final Paint cyan = new Paint();
    private final boolean calm;
    private String title = "";
    private String legend = "";
    private long elapsed;
    /** De 0 à 1, ou -1 si la fin n'est pas connue, ou LIVE. */
    private float progress = -1;
    /** Un état en direct (Eavesdrop, BSOD, Blackout, minuterie) : le temps seul, pas de cyan. */
    public static final float LIVE = -2;

    public TimerBar(Context context, Typeface text, Typeface mono, Typeface bold) {
        super(context);
        calm = Pixels.calm(context);
        word.setTypeface(text);
        word.setTextSize(Pixels.dp(context, WORD_DP));
        word.setLetterSpacing(WORD_SPACING);
        word.setColor(Palette.CRAIE);
        caption.setTypeface(mono);
        caption.setTextSize(Pixels.dp(context, CAPTION_DP));
        caption.setLetterSpacing(CAPTION_SPACING);
        caption.setColor(Palette.BRUME);
        time.setTypeface(bold);
        time.setTextSize(Pixels.dp(context, TIME_DP));
        time.setColor(Palette.CRAIE);
        rule.setColor(Palette.CRAIE);
        cyan.setColor(Palette.CYAN);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    /** Le mot (« SCANNING... »), la légende, le temps écoulé en ms, et l'avancement (-1 : inconnu). */
    public void set(String title, String legend, long elapsedMs, float progress) {
        String next = title == null ? "" : title.toUpperCase(Locale.ROOT);
        // Sans mot, la barre perd sa première ligne : la hauteur change
        if (next.isEmpty() != this.title.isEmpty()) requestLayout();
        this.title = next;
        this.legend = legend == null ? "" : legend.toUpperCase(Locale.ROOT);
        this.elapsed = Math.max(0, elapsedMs);
        this.progress = progress;
        setContentDescription(this.title + " " + time());
        invalidate();
    }

    /** La couleur du remplissage et du % : cyan, ou rouge pour un maintien (DELETE, KILL). */
    public void setColor(int color) {
        cyan.setColor(color);
        invalidate();
    }

    /** Un état en direct : le mot, la légende et le temps écoulé, sans remplissage. */
    public void live(String title, String legend, long elapsedMs) {
        set(title, legend, elapsedMs, LIVE);
    }

    private String time() {
        return progress == LIVE ? seconds(elapsed) : clock(elapsed);
    }

    /** « 00:00:37 » : le temps d'un état en direct, à la seconde. */
    public static String seconds(long ms) {
        long s = ms / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    /** « 00:01:12.4 » : heures, minutes, secondes et dixièmes. */
    public static String clock(long ms) {
        long tenths = ms / TENTHS_MS;
        long s = tenths / 10;
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%d", s / 3600, s / 60 % 60, s % 60, tenths % 10);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float top = title.isEmpty() ? 0 : lineHeight(word) + Pixels.dp(getContext(), CAPTION_GAP_DP);
        int h = Math.round(top + lineHeight(caption)
                + Pixels.dp(getContext(), RULE_GAP_DP) + Pixels.dp(getContext(), PROGRESS_DP)
                + Pixels.dp(getContext(), TIME_GAP_DP) + lineHeight(time));
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthSpec), resolveSize(h, heightSpec));
    }

    private static float lineHeight(Paint paint) {
        return paint.descent() - paint.ascent();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float left = getPaddingLeft();
        float right = getWidth() - getPaddingRight();
        float y = -caption.ascent();
        if (!title.isEmpty()) {
            // Le mot, raccourci s'il ne tient pas
            float size = word.getTextSize();
            float wide = word.measureText(title);
            if (wide > right - left) word.setTextSize(size * (right - left) / wide);
            canvas.drawText(title, left, -word.ascent(), word);
            word.setTextSize(size);
            y += word.descent() - word.ascent() + Pixels.dp(getContext(), CAPTION_GAP_DP);
        }
        canvas.drawText(legend, left, y, caption);
        y += caption.descent() + Pixels.dp(getContext(), RULE_GAP_DP);
        // Le trait blanc, et par-dessus le cyan (plus épais), centrés sur la même ligne
        float thick = Pixels.dp(getContext(), PROGRESS_DP);
        float mid = y + thick / 2;
        float thin = Pixels.dp(getContext(), RULE_DP);
        canvas.drawRect(left, mid - thin / 2, right, mid + thin / 2, rule);
        float span = right - left;
        if (progress == LIVE) {
            // Rien par-dessus le trait : le temps seul dit que ça dure
        } else if (progress >= 0) {
            canvas.drawRect(left, y, left + span * Math.min(1, progress), y + thick, cyan);
        } else {
            float part = span * SLIDER_PART;
            // Aller-retour : à droite puis à gauche, en ralentissant à chaque bout
            float t = calm ? 0 : (SystemClock.uptimeMillis() % SLIDE_MS) / (float) SLIDE_MS * 2;
            float phase = (float) (1 - Math.cos(Math.PI * (t < 1 ? t : 2 - t))) / 2;
            float start = left + (span - part) * phase;
            canvas.drawRect(start, y, start + part, y + thick, cyan);
            if (!calm && isShown()) postInvalidateOnAnimation();
        }
        y += thick + Pixels.dp(getContext(), TIME_GAP_DP) - time.ascent();
        time.setColor(Palette.CRAIE);
        time.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(time(), left, y, time);
        if (progress >= 0) {
            time.setColor(cyan.getColor());
            time.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(Math.round(Math.min(1, progress) * PERCENT) + " %", right, y, time);
        }
    }
}
