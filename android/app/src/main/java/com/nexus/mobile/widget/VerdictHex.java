package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Typeface;
import android.view.View;

/**
 * Le résultat en un chiffre, dans l'hexagone principal (SMAP) : « 14 / PORTS OPEN ». La part
 * rouge du bord est celle des ports souvent attaqués.
 */
public class VerdictHex extends View {

    /** Le rayon et la moitié du trait. */
    public static final float REACH_DP = Hex.TILE_DP + Hex.MAIN_DP / 2;
    private static final float COUNT_DP = 120;
    private static final float WORD_DP = 24;
    private static final float NOTE_DP = 11;
    private static final float COUNT_BASELINE_DP = 22;
    private static final float WORD_BASELINE_DP = 48;
    private static final float NOTE_BASELINE_DP = 66;

    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String count = "";
    private String word = "";
    private String note = "";
    private float share;

    public VerdictHex(Context context, Typeface pixel, Typeface mono) {
        super(context);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Hex.mainLine(context));
        fill.setColor(Palette.NOIR);
        title.setTypeface(pixel);
        title.setTextAlign(Paint.Align.CENTER);
        title.setColor(Palette.CRAIE);
        small.setTypeface(mono);
        small.setTextSize(Pixels.dp(context, NOTE_DP));
        small.setTextAlign(Paint.Align.CENTER);
        small.setColor(Palette.ALERTE_TEXTE);
    }

    /** share : la part du bord en rouge, de 0 à 1. */
    public void show(int number, String word, String note, float share) {
        count = String.valueOf(number);
        this.word = word;
        this.note = note;
        this.share = share;
        setContentDescription(number + " " + word + (note.isEmpty() ? "" : ", " + note));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = Grid.fit(this);
        float r = Hex.tile(getContext()) * s;
        float x = getWidth() / 2f;
        float y = Grid.above(this, Pixels.dp(getContext(), REACH_DP) * s);
        Path outline = Hex.outline(x, y, r);
        canvas.drawPath(outline, fill);
        // La croix du fond, en sourdine : le chiffre passe devant
        edge.setColor(Palette.ACIER);
        Hex.cross(canvas, x, y, r * Hex.CROSS_RATIO, edge);
        edge.setColor(Palette.TRAIT);
        canvas.drawPath(outline, edge);
        if (share > 0) {
            PathMeasure measure = new PathMeasure(outline, true);
            Path part = new Path();
            measure.getSegment(0, measure.getLength() * share, part, true);
            edge.setColor(Palette.ALERTE);
            canvas.drawPath(part, edge);
        }
        title.setTextSize(Pixels.dp(getContext(), COUNT_DP) * s);
        canvas.drawText(count, x, y + Pixels.dp(getContext(), COUNT_BASELINE_DP) * s, title);
        title.setTextSize(Pixels.dp(getContext(), WORD_DP) * s);
        canvas.drawText(word, x, y + Pixels.dp(getContext(), WORD_BASELINE_DP) * s, title);
        canvas.drawText(note, x, y + Pixels.dp(getContext(), NOTE_BASELINE_DP) * s, small);
    }
}
