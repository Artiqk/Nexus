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

    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int NOIR = 0xFF000000;
    private static final long STEP_MS = 30;

    private final String label;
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
            int target = checked ? 6 : 0;
            if (parts == target) return;
            parts += checked ? 1 : -1;
            invalidate();
            postDelayed(this, STEP_MS);
        }
    };

    public HexCheck(Context context, String label, Typeface pixel) {
        super(context);
        this.label = label;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Pixels.dp(context, 1.5f));
        text.setTypeface(pixel);
        text.setTextSize(Pixels.dp(context, 17));
        setClickable(true);
        setOnClickListener(v -> {
            setChecked(!checked, true);
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (listener != null) listener.onChange(checked);
        });
        updateDescription();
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
        else parts = value ? 6 : 0;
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
        return Pixels.dp(getContext(), 10);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float w = 2 * radius() + Pixels.dp(getContext(), 8) + text.measureText(label) + Pixels.dp(getContext(), 24);
        setMeasuredDimension((int) Math.ceil(w), Pixels.dp(getContext(), 44));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float r = radius();
        float pad = Pixels.dp(getContext(), 12);
        float cx = pad + r;
        float cy = getHeight() / 2f;
        int main = inverted ? NOIR : CRAIE;
        int soft = inverted ? 0xFF4D565C : BRUME;
        fill.setColor(main);
        for (int k = 0; k < parts; k++) canvas.drawPath(Hex.slice(cx, cy, r, k), fill);
        line.setColor(checked ? main : soft);
        canvas.drawPath(Hex.outline(cx, cy, r), line);
        if (parts == 6) {
            // La croix du chargeur, en creux
            line.setColor(inverted ? CRAIE : NOIR);
            line.setStrokeWidth(Pixels.dp(getContext(), 2));
            float c = r * 0.5f;
            for (int angle : new int[]{-30, 30}) {
                float dx = c * (float) Math.cos(Math.toRadians(angle));
                float dy = c * (float) Math.sin(Math.toRadians(angle));
                canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, line);
            }
            line.setStrokeWidth(Pixels.dp(getContext(), 1.5f));
        }
        text.setColor(checked ? main : soft);
        canvas.drawText(label, cx + r + Pixels.dp(getContext(), 8), cy - (text.descent() + text.ascent()) / 2, text);
    }
}
