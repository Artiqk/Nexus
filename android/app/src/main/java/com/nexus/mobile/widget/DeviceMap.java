package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * La carte de DISCOVER : le routeur au milieu, les appareils autour. Liste ouverte, la carte est
 * petite et n'a que des icônes ; liste repliée, elle s'étale et montre noms et adresses. Un
 * balayage ne voit pas les câbles : chaque appareil est relié au routeur.
 */
public class DeviceMap extends View {

    public static final class Node {
        final String ip;
        final String name;
        final String icon;
        final boolean self;

        public Node(String ip, String name, String icon, boolean self) {
            this.ip = ip;
            this.name = name;
            this.icon = icon;
            this.self = self;
        }
    }

    public interface Listener {
        void onDevice(String ip);

        /** « +4 » : les appareils sans place sur la carte. */
        void onMore();
    }

    private static final float RADIUS_DP = 23;
    private static final float RADIUS_WIDE_DP = 32;
    private static final float HUB_DP = 33;
    private static final float HUB_WIDE_DP = 44;
    /** Du routeur au haut de la carte quand la liste est ouverte. */
    public static final float REACH_DP = Hex.TILE_DP + RADIUS_DP + 2;

    /** Les places, en côtés de case autour du routeur : six sommets du pavage, puis quatre de plus. */
    private static final float W = Hex.HALF_WIDTH;
    private static final float[][] NEAR = {{0, -1}, {W, -.5f}, {W, .5f}, {0, 1}, {-W, .5f}, {-W, -.5f},
            {W / 3, -.5f}, {-W / 3, .5f}, {W / 3, .5f}, {-W / 3, -.5f}};
    private static final float[][] WIDE = {{0, -1}, {W, -.5f}, {W, .5f}, {0, 1}, {-W, .5f}, {-W, -.5f},
            {W, -1.5f}, {-W, 1.5f}, {W, 1.5f}, {-W, -1.5f}};

    private static final float SIDE_DP = 20;
    private static final float TEXT_DP = 11;
    private static final float TEXT_LINE_DP = 14;
    private static final float TAG_DP = 16;
    private static final float TAG_PAD_X_DP = 4;
    private static final float TAG_PAD_Y_DP = 1;
    private static final float TAG_BELOW_DP = 5;
    private static final float TAG_GAP_DP = 3;
    private static final float MORE_DP = 22;
    private static final float ROUTE_DP = 2;
    private static final float DASH_ON_DP = 2;
    private static final float DASH_OFF_DP = 5;
    private static final float PACKET_DP = 6;
    private static final float ICON_OF_RADIUS = 1.05f;
    /** Les noms n'apparaissent qu'une fois la carte presque étalée. */
    private static final float NAMES_FROM = 0.6f;
    private static final int OPAQUE = 255;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint route = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint block = new Paint();
    private final Paint pixels = new Paint();
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect box = new Rect();
    private final List<Node> nodes = new ArrayList<>();
    private Node hub;
    private String network = "";
    private boolean partly;
    private int more;
    private String chosen;
    private float fold;
    private Listener listener;

    public DeviceMap(Context context, Typeface pixel, Typeface mono) {
        super(context);
        stroke.setStyle(Paint.Style.STROKE);
        route.setStyle(Paint.Style.STROKE);
        route.setStrokeWidth(Pixels.dp(context, ROUTE_DP));
        route.setPathEffect(new DashPathEffect(new float[]{Pixels.dp(context, DASH_ON_DP), Pixels.dp(context, DASH_OFF_DP)}, 0));
        pixels.setFilterBitmap(false);
        title.setTypeface(pixel);
        small.setTypeface(mono);
        small.setTextSize(Pixels.dp(context, TEXT_DP));
        setClickable(true);
    }

    public void setListener(Listener value) {
        listener = value;
    }

    /** hub : le routeur, ou null s'il n'a pas répondu. partly : une partie du réseau n'a pas été balayée. */
    public void show(Node hub, List<Node> devices, String network, boolean partly) {
        this.hub = hub;
        this.network = network;
        this.partly = partly;
        nodes.clear();
        nodes.addAll(devices);
        // Au-delà de dix, la dernière place compte les autres
        more = devices.size() > WIDE.length ? devices.size() - WIDE.length + 1 : 0;
        if (more > 0) nodes.subList(WIDE.length - 1, nodes.size()).clear();
        setContentDescription("Map of the network, " + (devices.size() + (hub == null ? 0 : 1)) + " devices. The list below has them all.");
        invalidate();
    }

    public void choose(String ip) {
        chosen = ip;
        invalidate();
    }

    /** 0 : petite carte au-dessus de la liste ; 1 : étalée sur la page. */
    public void setFold(float value) {
        fold = value;
        invalidate();
    }

    // --- Géométrie --------------------------------------------------------------------------

    private float dp(float value) {
        return Pixels.dp(getContext(), value);
    }

    private float mix(float open, float wide) {
        return open + (wide - open) * fold;
    }

    private float radius() {
        return mix(dp(RADIUS_DP), dp(RADIUS_WIDE_DP)) * Grid.fit(this);
    }

    private float hubRadius() {
        return mix(dp(HUB_DP), dp(HUB_WIDE_DP)) * Grid.fit(this);
    }

    private float hubY() {
        return mix(Grid.above(this, dp(REACH_DP) * Grid.fit(this)), Grid.centerY(this));
    }

    private float[] place(int i) {
        float tile = Hex.tile(getContext()) * Grid.fit(this);
        return new float[]{getWidth() / 2f + tile * mix(NEAR[i][0], WIDE[i][0]), hubY() + tile * mix(NEAR[i][1], WIDE[i][1])};
    }

    // --- Dessin -----------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        float[] c = {getWidth() / 2f, hubY()};
        small.setTextAlign(Paint.Align.LEFT);
        small.setColor(Palette.BRUME);
        if (!network.isEmpty()) {
            // Avec l'avertissement, deux lignes seulement : une troisième toucherait la carte étalée
            if (!partly) canvas.drawText("on", dp(SIDE_DP), dp(TEXT_LINE_DP), small);
            canvas.drawText(network, dp(SIDE_DP), dp(partly ? TEXT_LINE_DP : 2 * TEXT_LINE_DP), small);
        }
        if (partly) {
            small.setColor(Palette.ALERTE_TEXTE);
            canvas.drawText("partly scanned", dp(SIDE_DP), dp(2 * TEXT_LINE_DP), small);
        }
        // Les liens d'abord : les hexagones et les étiquettes les couvrent
        int count = nodes.size() + (more > 0 ? 1 : 0);
        for (int i = 0; i < count; i++) {
            float[] p = place(i);
            boolean self = i < nodes.size() && nodes.get(i).self;
            route.setColor(self ? Palette.CYAN : Palette.TRAIT);
            canvas.drawLine(c[0], c[1], p[0], p[1], route);
            if (self && !Pixels.calm(getContext())) {
                float t = (SystemClock.uptimeMillis() % Timing.MAP_PACKET_MS) / (float) Timing.MAP_PACKET_MS;
                float x = c[0] + (p[0] - c[0]) * t;
                float y = c[1] + (p[1] - c[1]) * t;
                float half = dp(PACKET_DP) / 2;
                block.setColor(Palette.CYAN);
                canvas.drawRect(x - half, y - half, x + half, y + half, block);
                postInvalidateOnAnimation();
            }
        }
        float r = radius();
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            float[] p = place(i);
            node(canvas, p, r, n.icon, n.self ? Palette.CYAN : Palette.TRAIT, n.ip.equals(chosen));
            label(canvas, p, r, n.name, n.self ? "this PC" : n.ip, n.self ? Palette.CYAN : Palette.BRUME);
        }
        if (more > 0) {
            float[] p = place(nodes.size());
            Path outline = Hex.outline(p[0], p[1], r);
            fill.setColor(Palette.ACIER);
            canvas.drawPath(outline, fill);
            edge(canvas, outline, Palette.BRUME);
            title.setColor(Palette.CRAIE);
            title.setTextAlign(Paint.Align.CENTER);
            title.setTextSize(dp(MORE_DP) * r / dp(RADIUS_DP));
            canvas.drawText("+" + more, p[0], p[1] - (title.ascent() + title.descent()) / 2, title);
            label(canvas, p, r, null, "in the list", Palette.BRUME);
        }
        node(canvas, c, hubRadius(), "router", Palette.CRAIE, hub != null && hub.ip.equals(chosen));
        if (hub != null) label(canvas, c, hubRadius(), hub.name, hub.ip, Palette.BRUME);
    }

    private void edge(Canvas canvas, Path outline, int color) {
        stroke.setColor(color);
        stroke.setStrokeWidth(Hex.line(getContext()) * (color == Palette.TRAIT || color == Palette.BRUME ? 1 : 1.5f));
        canvas.drawPath(outline, stroke);
    }

    private void node(Canvas canvas, float[] p, float r, String icon, int color, boolean on) {
        Path outline = Hex.outline(p[0], p[1], r);
        fill.setColor(on ? Palette.CRAIE : Palette.NOIR);
        canvas.drawPath(outline, fill);
        edge(canvas, outline, color);
        int size = Pixels.GRID * Pixels.scale(getContext(), r * ICON_OF_RADIUS / getResources().getDisplayMetrics().density);
        int left = Math.round(p[0] - size / 2f);
        int top = Math.round(p[1] - size / 2f);
        box.set(left, top, left + size, top + size);
        pixels.setColorFilter(on ? Pixels.ON_LIGHT : null);
        canvas.drawBitmap(Pixels.bitmap(getContext(), icon), null, box, pixels);
    }

    /** L'étiquette « \\NAME » (ou rien) et la ligne grise, sous un hexagone de la carte étalée. */
    private void label(Canvas canvas, float[] p, float r, String name, String line, int color) {
        if (fold < NAMES_FROM) return;
        int alpha = Math.round(OPAQUE * (fold - NAMES_FROM) / (1 - NAMES_FROM));
        float top = p[1] + r + dp(TAG_BELOW_DP);
        if (name != null) {
            title.setTextSize(dp(TAG_DP));
            title.setTextAlign(Paint.Align.CENTER);
            // Pas plus large que l'écart entre deux colonnes, ni que la marge
            float max = 2 * Math.min(getWidth() / 2f - dp(Hex.TILE_DP) * W, dp(Hex.TILE_DP) * W / 2) - dp(TAG_PAD_X_DP);
            CharSequence text = TextUtils.ellipsize("\\\\" + NetworkMapView.tagName(name), title, max - 2 * dp(TAG_PAD_X_DP), TextUtils.TruncateAt.END);
            float half = title.measureText(text, 0, text.length()) / 2 + dp(TAG_PAD_X_DP);
            float bottom = top + title.getTextSize() + 2 * dp(TAG_PAD_Y_DP);
            block.setColor(Palette.CRAIE);
            block.setAlpha(alpha);
            canvas.drawRect(p[0] - half, top, p[0] + half, bottom, block);
            title.setColor(Palette.NOIR);
            title.setAlpha(alpha);
            Paint.FontMetrics m = title.getFontMetrics();
            canvas.drawText(text, 0, text.length(), p[0], (top + bottom) / 2 - (m.ascent + m.descent) / 2, title);
            top = bottom;
        }
        small.setTextAlign(Paint.Align.CENTER);
        float half = small.measureText(line) / 2 + dp(TAG_GAP_DP);
        float base = top + dp(TAG_GAP_DP) - small.ascent();
        block.setColor(Palette.NOIR);
        block.setAlpha(alpha);
        canvas.drawRect(p[0] - half, top, p[0] + half, base + small.descent(), block);
        small.setColor(color);
        small.setAlpha(alpha);
        canvas.drawText(line, p[0], base, small);
    }

    // --- Toucher ----------------------------------------------------------------------------

    private static boolean inside(MotionEvent e, float[] p, float r) {
        float dx = Math.abs(e.getX() - p[0]);
        return dx <= r * Hex.HALF_WIDTH && Math.abs(e.getY() - p[1]) <= r - dx * Hex.SLOPE;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP || listener == null) return true;
        for (int i = 0; i < nodes.size() + (more > 0 ? 1 : 0); i++) {
            if (!inside(event, place(i), radius())) continue;
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (i < nodes.size()) listener.onDevice(nodes.get(i).ip);
            else listener.onMore();
            return true;
        }
        if (hub != null && inside(event, new float[]{getWidth() / 2f, hubY()}, hubRadius())) {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            listener.onDevice(hub.ip);
        }
        return true;
    }
}
