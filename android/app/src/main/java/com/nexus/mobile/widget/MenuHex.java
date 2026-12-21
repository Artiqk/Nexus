package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.View;

/** Un menu hex seul, avec son icône : le choix d'une étape de routine (le menu dessine les siens, HexMenuView). */
public class MenuHex extends View {

    private static final float HEIGHT_DP = 90;
    private static final float ICON_DP = 32;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pixels = new Paint();
    private final Rect box = new Rect();
    private final String icon;

    public MenuHex(Context context, String icon) {
        super(context);
        this.icon = icon;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Hex.line(context));
        stroke.setColor(Palette.TRAIT);
        fill.setColor(Palette.NOIR);
        pixels.setFilterBitmap(false);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), HEIGHT_DP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        Path outline = Hex.outline(cx, cy, Math.min(getWidth() / (2 * Hex.HALF_WIDTH), cy) - stroke.getStrokeWidth());
        canvas.drawPath(outline, fill);
        canvas.drawPath(outline, stroke);
        int size = Pixels.GRID * Pixels.scale(getContext(), ICON_DP);
        int left = Math.round(cx - size / 2f);
        int top = Math.round(cy - size / 2f);
        box.set(left, top, left + size, top + size);
        canvas.drawBitmap(Pixels.bitmap(getContext(), icon), null, box, pixels);
    }
}
