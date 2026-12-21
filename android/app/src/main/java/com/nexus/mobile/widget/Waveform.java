package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * L'oscillogramme de l'écoute : une rangée de barres cyan, symétriques autour de l'axe. Chaque
 * barre tient une place fixe et saute avec le son du moment ; tout est redessiné sur place à
 * chaque extrait reçu du micro, sans défiler. Au tap qui arrête, les barres clignotent en blanc.
 */
public class Waveform extends View {

    private static final float MIN_DP = 3;
    private static final float FILL = 0.55f; // part de chaque emplacement prise par la barre

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float[] levels = new float[0];

    public Waveform(Context context) {
        super(context);
        bar.setColor(Palette.CYAN);
        setContentDescription("Live microphone level");
    }

    /** Les niveaux du moment (0 à 100), un par barre : les barres sautent sur place. */
    public void setLevels(int[] values) {
        if (levels.length != values.length) levels = new float[values.length];
        for (int i = 0; i < values.length; i++) levels[i] = Math.max(0, Math.min(100, values[i])) / 100f;
        invalidate();
    }

    /** Clignote les barres en blanc (retour visuel au tap qui arrête), ou revient au cyan. */
    public void setFlash(boolean on) {
        bar.setColor(on ? Palette.BLANC : Palette.CYAN);
        invalidate();
    }

    /** Remet l'oscillogramme à plat (écoute arrêtée). */
    public void clear() {
        for (int i = 0; i < levels.length; i++) levels[i] = 0;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int n = levels.length;
        if (n == 0) return;
        float w = getWidth();
        float h = getHeight();
        float mid = h / 2f;
        float min = Pixels.dp(getContext(), MIN_DP);
        float slot = w / n;
        float barW = slot * FILL;
        for (int i = 0; i < n; i++) {
            float height = Math.max(min, levels[i] * h);
            float x = slot * i + (slot - barW) / 2f;
            canvas.drawRect(x, mid - height / 2f, x + barW, mid + height / 2f, bar);
        }
    }
}
