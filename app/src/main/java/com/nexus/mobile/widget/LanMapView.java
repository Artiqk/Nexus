package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Carte du réseau local : la box au centre, chaque appareil sur un anneau autour, relié par
 * des pointillés. Pendant la découverte, un radar balaie l'écran.
 */
public class LanMapView extends View {

    /** Un appareil à placer sur la carte. */
    public static final class Node {
        final String icon;
        final String label;
        final boolean highlight;

        public Node(String icon, String label, boolean highlight) {
            this.icon = icon;
            this.label = label;
            this.highlight = highlight;
        }
    }

    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int ACIER = 0xFF343A3F;
    private static final int LIEN = 0xFF5B646B;
    private static final int ALERTE = 0xFFFF0000;

    private final Paint pixels = new Paint();
    private final Paint block = new Paint();
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect box = new Rect();
    private final boolean calm;
    private final List<Node> nodes = new ArrayList<>();
    private Node center;
    private boolean scanning;
    private long scanStart;

    public LanMapView(Context context, Typeface mono) {
        super(context);
        calm = Pixels.calm(context);
        pixels.setFilterBitmap(false);
        text.setTypeface(mono);
        text.setColor(BRUME);
        text.setTextSize(Pixels.dp(context, 10));
        text.setTextAlign(Paint.Align.CENTER);
    }

    public void scanning(boolean on) {
        scanning = on;
        scanStart = SystemClock.uptimeMillis();
        invalidate();
    }

    public void set(Node router, List<Node> devices) {
        center = router;
        nodes.clear();
        nodes.addAll(devices);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(w, w);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        float cx = w / 2f;
        float cy = getHeight() / 2f;
        int dot = Math.max(2, Pixels.dp(getContext(), 2));
        int scale = Pixels.scale(getContext(), 32);
        int size = Pixels.GRID * scale;
        float radius = w / 2f - size - Pixels.dp(getContext(), 8);

        // Anneaux en pointillés
        block.setColor(ACIER);
        for (float r : new float[]{radius, radius * 0.5f}) {
            int steps = (int) (2 * Math.PI * r / (dot * 4));
            for (int i = 0; i < steps; i++) {
                double a = 2 * Math.PI * i / steps;
                int x = Math.round((cx + (float) Math.cos(a) * r) / dot) * dot;
                int y = Math.round((cy + (float) Math.sin(a) * r) / dot) * dot;
                canvas.drawRect(x, y, x + dot, y + dot, block);
            }
        }

        if (scanning) {
            // Radar : un rayon rouge qui tourne, en marches
            float t = calm ? 0 : ((SystemClock.uptimeMillis() - scanStart) % 2400) / 2400f;
            double a = -Math.PI / 2 + 2 * Math.PI * Math.floor(t * 48) / 48;
            block.setColor(ALERTE);
            for (float r = dot * 4; r < radius + size / 2f; r += dot * 2) {
                int x = Math.round((cx + (float) Math.cos(a) * r) / dot) * dot;
                int y = Math.round((cy + (float) Math.sin(a) * r) / dot) * dot;
                canvas.drawRect(x, y, x + dot, y + dot, block);
            }
            if (!calm) postInvalidateOnAnimation();
        }

        for (int i = 0; i < nodes.size(); i++) {
            double a = -Math.PI / 2 + 2 * Math.PI * i / nodes.size();
            float x = cx + (float) Math.cos(a) * radius;
            float y = cy + (float) Math.sin(a) * radius;
            dotted(canvas, cx, cy, x, y, dot, nodes.get(i).highlight ? CRAIE : LIEN);
        }
        if (center != null) node(canvas, center, cx, cy, size);
        for (int i = 0; i < nodes.size(); i++) {
            double a = -Math.PI / 2 + 2 * Math.PI * i / nodes.size();
            node(canvas, nodes.get(i), cx + (float) Math.cos(a) * radius, cy + (float) Math.sin(a) * radius, size);
        }
    }

    private void node(Canvas canvas, Node node, float x, float y, int size) {
        int left = Math.round(x - size / 2f);
        int top = Math.round(y - size / 2f);
        block.setColor(0xFF000000);
        canvas.drawRect(left - 4, top - 4, left + size + 4, top + size + 4, block);
        box.set(left, top, left + size, top + size);
        canvas.drawBitmap(Pixels.bitmap(getContext(), node.icon), null, box, pixels);
        text.setColor(node.highlight ? CRAIE : BRUME);
        CharSequence label = TextUtils.ellipsize(node.label, text, size * 2.2f, TextUtils.TruncateAt.END);
        canvas.drawText(label, 0, label.length(), x, top + size + text.getTextSize() * 1.3f, text);
    }

    private void dotted(Canvas canvas, float x0, float y0, float x1, float y1, int dot, int color) {
        block.setColor(color);
        float length = (float) Math.hypot(x1 - x0, y1 - y0);
        int steps = (int) (length / (dot * 3));
        for (int i = 1; i < steps; i++) {
            float t = i / (float) steps;
            int px = Math.round((x0 + (x1 - x0) * t) / dot) * dot;
            int py = Math.round((y0 + (y1 - y0) * t) / dot) * dot;
            canvas.drawRect(px, py, px + dot, py + dot, block);
        }
    }
}
