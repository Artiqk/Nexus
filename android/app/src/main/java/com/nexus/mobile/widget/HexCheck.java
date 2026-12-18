package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * Une case à cocher en hexagone, avec son libellé (AUTO DETAILS). Cochée : remplie de
 * blanc avec la croix du chargeur. Un toucher remplit les parts une à une, comme le chargeur.
 */
public class HexCheck extends View {

    public interface Listener {
        void onChange(boolean checked);
    }


    private static final float TEXT_DP = 17;
    private static final float RADIUS_DP = 10;
    private static final float SMALL_TEXT_DP = 13;
    private static final float SMALL_RADIUS_DP = 7;
    private static final float LINE_DP = 1.5f;
    /** Le trait de la croix, une fois cochée. */
    private static final float CROSS_DP = 2;
    /** Entre le bord et l'hexagone, entre l'hexagone et le libellé, après le libellé. */
    private static final float PAD_DP = 12;
    private static final float GAP_DP = 8;
    private static final float END_DP = 12;
    /** Une cible de toucher confortable, quelle que soit la taille du dessin. */
    private static final float TOUCH_DP = 44;
    /** La croix fait la moitié du rayon. */
    private static final float CROSS_RATIO = 0.5f;
    private static final int PARTS = Hex.SIDES;

    private String label;
    private final float radiusDp;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private boolean checked;
    /** Parts visibles, de 0 à 6, pendant l'animation. */
    private int parts;
    private boolean inverted;
    private Listener listener;
    private final Runnable animate = new Runnable() {
        @Override
        public void run() {
            int target = checked ? PARTS : 0;
            if (parts == target) return;
            parts += checked ? 1 : -1;
            invalidate();
            postDelayed(this, Timing.CHECK_STEP_MS);
        }
    };

    public HexCheck(Context context, String label, Typeface pixel) {
        this(context, label, pixel, TEXT_DP, RADIUS_DP);
    }

    /** Une case plus petite (AUTO DETAILS, en bas de la page d'une commande). */
    public static HexCheck small(Context context, String label, Typeface pixel) {
        return new HexCheck(context, label, pixel, SMALL_TEXT_DP, SMALL_RADIUS_DP);
    }

    private HexCheck(Context context, String label, Typeface pixel, float textDp, float radiusDp) {
        super(context);
        this.label = label;
        this.radiusDp = radiusDp;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Pixels.dp(context, LINE_DP));
        text.setTypeface(pixel);
        text.setTextSize(Pixels.dp(context, textDp));
        setClickable(true);
        setOnClickListener(v -> {
            setChecked(!checked, true);
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (listener != null) listener.onChange(checked);
        });
        updateDescription();
    }

    /** Change le libellé (AUTO DETAILS, ou AUTO à côté de PAGE | DETAILS). */
    public void setLabel(String value) {
        if (value.equals(label)) return;
        label = value;
        updateDescription();
        requestLayout();
        invalidate();
    }

    public void setListener(Listener value) {
        listener = value;
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean value, boolean animated) {
        checked = value;
        removeCallbacks(animate);
        if (animated && !Pixels.calm(getContext())) post(animate);
        else parts = value ? PARTS : 0;
        updateDescription();
        invalidate();
    }

    public void setInverted(boolean value) {
        inverted = value;
        invalidate();
    }

    private void updateDescription() {
        setContentDescription(label + (checked ? ", on" : ", off"));
    }

    private float radius() {
        return Pixels.dp(getContext(), radiusDp);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float w = Pixels.dp(getContext(), PAD_DP) + 2 * radius() + Pixels.dp(getContext(), GAP_DP) + text.measureText(label) + Pixels.dp(getContext(), END_DP);
        setMeasuredDimension((int) Math.ceil(w), Pixels.dp(getContext(), TOUCH_DP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float r = radius();
        float pad = Pixels.dp(getContext(), PAD_DP);
        float cx = pad + r;
        float cy = getHeight() / 2f;
        int main = inverted ? Palette.NOIR : Palette.CRAIE;
        int soft = inverted ? Palette.ENCRE_DOUCE : Palette.BRUME;
        fill.setColor(main);
        for (int k = 0; k < parts; k++) canvas.drawPath(Hex.slice(cx, cy, r, k), fill);
        line.setColor(checked ? main : soft);
        canvas.drawPath(Hex.outline(cx, cy, r), line);
        if (parts == PARTS) {
            // La croix du chargeur, en creux
            line.setColor(inverted ? Palette.CRAIE : Palette.NOIR);
            line.setStrokeWidth(Pixels.dp(getContext(), CROSS_DP));
            Hex.cross(canvas, cx, cy, r * CROSS_RATIO, line);
            line.setStrokeWidth(Pixels.dp(getContext(), LINE_DP));
        }
        text.setColor(checked ? main : soft);
        canvas.drawText(label, cx + r + Pixels.dp(getContext(), GAP_DP), cy - (text.descent() + text.ascent()) / 2, text);
    }
}
