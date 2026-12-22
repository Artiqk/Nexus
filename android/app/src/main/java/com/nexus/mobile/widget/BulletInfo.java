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
 */
public class BulletInfo extends View {

    // Tailles, en dp
    private static final float LINE_HEIGHT_DP = 18;
    private static final float DOT_DP = 4;
    private static final float DOT_GAP_DP = 10;
    private static final float TEXT_DP = 11;
    private static final float SPACING = 0.2f;
    /** Une ligne trop longue rétrécit jusque-là, puis se coupe. */
    private static final float SHRINK = 0.75f;
    /** Milieu des capitales, en part de la hauteur au-dessus de la ligne de base. */
    private static final float CAP_MIDDLE = 0.36f;
    /** Les deux premières lignes en blanc, la troisième en gris. */
    private static final int WHITE_LINES = 2;

    private final Paint block = new Paint();
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final List<String> lines = new ArrayList<>();

    public BulletInfo(Context context, Typeface mono) {
        super(context);
        text.setTypeface(mono);
        text.setLetterSpacing(SPACING);
    }

    /** Une ligne vide est sautée. */
    public void set(String... values) {
        lines.clear();
        for (String value : values) if (value != null && !value.isEmpty()) lines.add(value.toUpperCase(Locale.ROOT));
        setContentDescription(String.join(". ", lines));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Context c = getContext();
        float dot = Pixels.dp(c, DOT_DP);
        float x = getPaddingLeft() + dot + Pixels.dp(c, DOT_GAP_DP);
        float room = getWidth() - getPaddingRight() - x;
        float height = Pixels.dp(c, LINE_HEIGHT_DP);
        float y = (getHeight() - lines.size() * height) / 2 + Pixels.dp(c, TEXT_DP);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            text.setTextSize(Pixels.dp(c, TEXT_DP));
            float wide = text.measureText(line);
            if (wide > room) text.setTextSize(text.getTextSize() * Math.max(SHRINK, room / wide));
            String shown = line;
            while (shown.length() > 1 && text.measureText(shown) > room) shown = shown.substring(0, shown.length() - 2) + "…";
            int color = i < WHITE_LINES ? Palette.CRAIE : Palette.BRUME;
            float middle = y + text.ascent() * CAP_MIDDLE;
            block.setColor(color);
            canvas.drawRect(getPaddingLeft(), middle - dot / 2, getPaddingLeft() + dot, middle + dot / 2, block);
            text.setColor(color);
            canvas.drawText(shown, x, y, text);
            y += height;
        }
    }
}
