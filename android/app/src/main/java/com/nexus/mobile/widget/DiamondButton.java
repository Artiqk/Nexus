package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * Le bouton en losange de l'écran HACK, repris pour GET, OPEN et KILL : aussi large qu'une case
 * du fond (R·√3) et haut de R. Posé sous la pointe d'une case (HexBackdrop.alignAbove), ses
 * bords suivent les diagonales du pavage. Plein au repos ; pendant l'action (téléchargement,
 * appui maintenu), seulement tracé.
 */
public class DiamondButton extends View {

    private static final float TEXT_DP = 40;
    private static final float LINE_DP = 2;
    private static final float SQRT3 = (float) Math.sqrt(3);

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private String label = "";
    private int color = Palette.CRAIE;
    private boolean busy;

    public DiamondButton(Context context, Typeface pixel) {
        super(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Pixels.dp(context, LINE_DP));
        text.setTypeface(pixel);
        text.setTextSize(Pixels.dp(context, TEXT_DP));
        text.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
    }

    /** GET ou OPEN en blanc, KILL en rouge, ACIER quand le bouton attend encore quelque chose. */
    public void set(String value, int tone) {
        label = value;
        color = tone;
        setContentDescription(value);
        invalidate();
    }

    /** Pendant l'action : le losange n'est plus que tracé. */
    public void setBusy(boolean value) {
        if (busy == value) return;
        busy = value;
        invalidate();
    }

    public boolean busy() {
        return busy;
    }

    private float radius() {
        return Hex.tile(getContext());
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float r = radius();
        setMeasuredDimension(Math.round(r * SQRT3), Math.round(r));
    }

    /** Seul le losange réagit, pas les coins vides de la vue. */
    public boolean inside(float x, float y) {
        float halfW = getWidth() / 2f;
        float halfH = getHeight() / 2f;
        return Math.abs(x - halfW) / halfW + Math.abs(y - halfH) / halfH <= 1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !inside(event.getX(), event.getY())) return false;
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float inset = line.getStrokeWidth() / 2f;
        shape.reset();
        shape.moveTo(w / 2f, inset);
        shape.lineTo(w - inset, h / 2f);
        shape.lineTo(w / 2f, h - inset);
        shape.lineTo(inset, h / 2f);
        shape.close();
        fill.setColor(busy ? Palette.NOIR : color);
        canvas.drawPath(shape, fill);
        if (busy) {
            line.setColor(color);
            canvas.drawPath(shape, line);
        }
        boolean light = color == Palette.CRAIE;
        // Tracé en rouge (ABORT, KILL en cours) : le mot aussi
        text.setColor(busy ? (color == Palette.ALERTE ? Palette.ALERTE_TEXTE : Palette.CRAIE) : light ? Palette.NOIR : color == Palette.ACIER ? Palette.BRUME : Palette.CRAIE);
        canvas.drawText(label, w / 2f, h / 2f - (text.descent() + text.ascent()) / 2f, text);
    }
}
