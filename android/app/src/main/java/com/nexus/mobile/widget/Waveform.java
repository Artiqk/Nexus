package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * L'oscillogramme de l'écoute : une rangée de barres cyan, symétriques autour de l'axe,
 * qui défilent de droite à gauche au rythme des niveaux reçus du micro (0 à 100).
 */
public class Waveform extends View {

    private static final int BARS = 28;
    private static final float BAR_DP = 4;
    private static final float GAP_DP = 3;
    private static final float MIN_DP = 3;

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] levels = new float[BARS];

    public Waveform(Context context) {
        super(context);
        bar.setColor(Palette.CYAN);
        setContentDescription("Live microphone level");
    }

    /** Un nouveau niveau (0 à 100) : tout décale d'un cran vers la gauche. */
    public void push(int level) {
        System.arraycopy(levels, 1, levels, 0, BARS - 1);
        levels[BARS - 1] = Math.max(0, Math.min(100, level)) / 100f;
        invalidate();
    }

    /** Remet l'oscillogramme à plat (écoute arrêtée). */
    public void clear() {
        for (int i = 0; i < BARS; i++) levels[i] = 0;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float mid = h / 2f;
        float barW = Pixels.dp(getContext(), BAR_DP);
        float gap = Pixels.dp(getContext(), GAP_DP);
        float min = Pixels.dp(getContext(), MIN_DP);
        float total = BARS * barW + (BARS - 1) * gap;
        float x = (w - total) / 2f;
        for (int i = 0; i < BARS; i++) {
            float height = Math.max(min, levels[i] * h);
            canvas.drawRect(x, mid - height / 2f, x + barW, mid + height / 2f, bar);
            x += barW + gap;
        }
    }
}
