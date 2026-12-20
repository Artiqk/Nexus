package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

import com.nexus.mobile.ui.Haptics;

import java.util.Locale;

/**
 * Le rail (conventions 0.15, feuille 5) : tout interrupteur à deux choix. Une légende grise
 * au-dessus (« RESULT IN »), deux libellés, un trait gris dessous et un bloc blanc sous le
 * choix. Libellé choisi blanc, l'autre gris.
 *
 * Bascule (environ 160 ms) : le bloc s'étire vers l'autre côté, couvre les deux, les libellés
 * s'échangent à mi-course, puis la queue le rattrape. Un tick léger, pas de son.
 */
public class RailSwitch extends View {

    public interface Listener {
        /** right : le choix de droite (PANEL, ↑ PC, \\LOGS…). */
        void onChange(boolean right);
    }

    private static final float WIDTH_DP = 180;
    private static final float CAPTION_DP = 9;
    private static final float CAPTION_SPACING = 0.2f;
    private static final float LABEL_DP = 13;
    private static final float CAPTION_GAP_DP = 5;
    private static final float LABEL_GAP_DP = 6;
    /** Le trait gris, et le bloc blanc plus épais, centrés sur la même ligne. */
    private static final float RULE_DP = 1.5f;
    private static final float BLOCK_DP = 4;
    /** Le libellé commence un peu après le bord de sa moitié. */
    private static final float LABEL_INSET_DP = 2;
    /** Une cible de toucher confortable, même sans légende. */
    private static final float TOUCH_DP = 44;

    private final TextPaint caption = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paint = new Paint();
    private final String what;
    private final String[] labels;
    private String captionText;
    private float widthDp = WIDTH_DP;
    /** Toute la largeur donnée par le parent (\\LIVE | \\LOGS du Profiler). */
    private boolean wide;
    private boolean right;
    private boolean inverted;
    /** Début de la bascule en cours (uptime), ou -1. */
    private long switchStart = -1;
    private Listener listener;

    /**
     * Un rail : what nomme le choix pour la lecture d'écran, captionText est la légende grise
     * (vide : pas de légende), left et right les deux libellés.
     */
    public RailSwitch(Context context, Typeface pixel, Typeface mono, String what, String captionText, String left, String right) {
        super(context);
        this.what = what;
        this.captionText = captionText == null ? "" : captionText.toUpperCase(Locale.ROOT);
        this.labels = new String[]{left, right};
        caption.setTypeface(mono);
        caption.setTextSize(Pixels.dp(context, CAPTION_DP));
        caption.setLetterSpacing(CAPTION_SPACING);
        label.setTypeface(pixel);
        label.setTextSize(Pixels.dp(context, LABEL_DP));
        setClickable(true);
        describe();
    }

    /** Le rail prend toute la largeur du parent. */
    public RailSwitch wide() {
        wide = true;
        requestLayout();
        return this;
    }

    /** Une autre largeur que celle par défaut. */
    public RailSwitch width(float dp) {
        widthDp = dp;
        requestLayout();
        return this;
    }

    public void setListener(Listener value) {
        listener = value;
    }

    public boolean isRight() {
        return right;
    }

    /** Pose le choix sans animation (affichage d'une carte, état relu). */
    public void setRight(boolean value) {
        switchStart = -1;
        right = value;
        describe();
        invalidate();
    }

    /** Écran inversé pendant l'appui sur l'icône : noir sur blanc. */
    public void setInverted(boolean value) {
        inverted = value;
        invalidate();
    }

    private void describe() {
        setContentDescription(what + ": " + labels[right ? 1 : 0]);
    }

    private int dp(float value) {
        return Pixels.dp(getContext(), value);
    }

    private float captionHeight() {
        return captionText.isEmpty() ? 0 : caption.descent() - caption.ascent() + dp(CAPTION_GAP_DP);
    }

    private float drawingHeight() {
        return captionHeight() + label.descent() - label.ascent() + dp(LABEL_GAP_DP) + dp(BLOCK_DP);
    }

    /** Le milieu de la ligne des libellés, depuis le haut de la vue (pour aligner AUTO dessus). */
    public float labelCenterY() {
        float top = (getHeight() - drawingHeight()) / 2f + captionHeight();
        return top + (label.descent() - label.ascent()) / 2f;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = wide ? MeasureSpec.getSize(widthSpec) : dp(widthDp);
        int height = Math.max(dp(TOUCH_DP), (int) Math.ceil(drawingHeight()));
        setMeasuredDimension(width, height);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
        boolean side = event.getX() > getWidth() / 2f;
        if (side != right) choose(side);
        return true;
    }

    @Override
    public boolean performClick() {
        // Lecture d'écran : un toucher double bascule
        super.performClick();
        choose(!right);
        return true;
    }

    private void choose(boolean side) {
        right = side;
        describe();
        switchStart = Pixels.calm(getContext()) ? -1 : SystemClock.uptimeMillis();
        Haptics.tick(this);
        invalidate();
        if (listener != null) listener.onChange(right);
    }

    /** Avancement de la bascule, de 0 à 1 (1 : au repos). */
    private float phase() {
        if (switchStart < 0) return 1;
        float p = (SystemClock.uptimeMillis() - switchStart) / (float) Timing.RAIL_SWITCH_MS;
        if (p >= 1) {
            switchStart = -1;
            return 1;
        }
        return p;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int main = inverted ? Palette.NOIR : Palette.CRAIE;
        int soft = inverted ? Palette.ENCRE_DOUCE : Palette.BRUME;
        int rule = inverted ? Palette.ACIER_SUR_BLANC : Palette.TRAIT;
        float width = getWidth();
        float half = width / 2f;
        float top = (getHeight() - drawingHeight()) / 2f;
        float p = phase();
        // Les libellés s'échangent à mi-course
        boolean shown = p < 0.5f ? !right : right;

        float y = top;
        if (!captionText.isEmpty()) {
            caption.setColor(soft);
            canvas.drawText(captionText, 0, y - caption.ascent(), caption);
            y += captionHeight();
        }
        float baseline = y - label.ascent();
        for (int i = 0; i < 2; i++) {
            label.setColor((i == 1) == shown ? main : soft);
            canvas.drawText(labels[i], i * half + dp(LABEL_INSET_DP), baseline, label);
        }
        y = baseline + label.descent() + dp(LABEL_GAP_DP);

        float block = dp(BLOCK_DP);
        float mid = y + block / 2f;
        float thin = dp(RULE_DP);
        paint.setColor(rule);
        canvas.drawRect(0, mid - thin / 2f, width, mid + thin / 2f, paint);

        // Le bloc : de l'ancien côté au nouveau, la tête d'abord puis la queue
        float from = right ? 0 : half;
        float to = right ? half : 0;
        float lead = p < 0.5f ? p * 2 : 1;
        float tail = p < 0.5f ? 0 : (p - 0.5f) * 2;
        float start = Math.min(from + (to - from) * tail, from + (to - from) * lead);
        float end = Math.max(from + (to - from) * tail, from + (to - from) * lead) + half;
        paint.setColor(main);
        canvas.drawRect(start, y, end, y + block, paint);

        if (p < 1) postInvalidateOnAnimation();
    }
}
