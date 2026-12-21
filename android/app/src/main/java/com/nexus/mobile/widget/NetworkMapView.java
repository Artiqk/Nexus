package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.ui.Format;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * La carte des agents, posée sur le pavage du fond (conventions, 0.16) : le serveur sur la case
 * du centre de l'écran, chaque PC sur une case voisine, des hexagones de la taille de ceux du
 * menu. Les trajets suivent les lignes du pavage ; des paquets y passent (gris au repos, cyan
 * quand une commande tourne). Serveur injoignable : le serveur seul, en rouge.
 *
 * 0.19 : la carte dessine des cases (Node) ; les PC en sont une sorte, la case CTOS (fox,
 * « phone only », sans trajet) une autre, et la carte des appareils de CTOS la réutilise
 * (routeur au centre, appareils autour).
 */
public class NetworkMapView extends View {

    // Tailles, en dp
    private static final float TAG_DP = 13;
    private static final float TAG_PAD_X_DP = 4;
    private static final float TAG_PAD_Y_DP = 2;
    private static final float TAG_BELOW_DP = 8;
    private static final float LINE_DP = 12;
    private static final float LINE_BELOW_DP = 4;
    private static final float EMPTY_DP = 14;
    private static final float ROUTE_DP = 2;
    private static final float DASH_ON_DP = 2;
    private static final float DASH_OFF_DP = 6;
    private static final float PACKET_DP = 6;
    private static final float GHOST_DASH_DP = 5;
    /** Sous le dernier rang de PC : la place de l'étiquette et de la ligne d'état. */
    private static final float LABEL_ROOM_DP = 56;
    private static final int GHOST_ALPHA = 90;
    private static final int OPAQUE = 255;
    /** Un paquet met ce temps à aller du serveur au PC ; deux fois plus vite quand une commande tourne. */
    private static final long PACKET_MS = 2400;
    private static final int TICKS_PER_ROW = 3;

    public interface Listener {
        /** La case du centre (le serveur, le routeur). */
        void onCentre();

        /** La case i, dans l'ordre de setNodes (ou des PC, puis CTOS). */
        void onNode(int index);
    }

    /** Une case de la carte : icône, étiquette, ligne d'état et trajet vers le centre. */
    public static final class Node {
        public final String icon;
        public final String name;
        public final String line;
        public final int lineColor;
        public int edge = Palette.TRAIT;
        public boolean ghost;
        public int alpha = OPAQUE;
        /** Couleur du trajet vers le centre ; 0 : pas de trajet (CTOS, rien ne le relie). */
        public int route = Palette.TRAIT;
        /** Paquets sur le trajet : 0 aucun, 1 au repos, 2 deux fois plus vite (cyan). */
        public int packets = 1;

        public Node(String icon, String name, String line, int lineColor) {
            this.icon = icon;
            this.name = name;
            this.line = line;
            this.lineColor = lineColor;
        }
    }

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint route = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint packet = new Paint();
    private final Paint pixels = new Paint();
    private final Paint block = new Paint();
    private final TextPaint tag = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint line = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect box = new Rect();
    private final int[] here = new int[2];
    private final List<Node> nodes = new ArrayList<>();
    private Node centre = new Node("server", "SERVER", "", Palette.BRUME);
    /** Sous la carte quand il n'y a encore aucun PC, ou null. */
    private String emptyNote;
    private Listener listener;
    /** La case touchée : -1 aucune, 0 le centre, i + 1 la case i. Seule elle se remplit de blanc. */
    private int pressed = -1;

    public NetworkMapView(Context context, Typeface pixel, Typeface mono) {
        super(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Hex.line(context));
        fill.setColor(Palette.NOIR);
        route.setStyle(Paint.Style.STROKE);
        route.setStrokeWidth(Pixels.dp(context, ROUTE_DP));
        route.setPathEffect(new DashPathEffect(new float[]{Pixels.dp(context, DASH_ON_DP), Pixels.dp(context, DASH_OFF_DP)}, 0));
        pixels.setFilterBitmap(false);
        tag.setTypeface(pixel);
        tag.setTextSize(Pixels.dp(context, TAG_DP));
        tag.setColor(Palette.NOIR);
        line.setTypeface(mono);
        line.setTextSize(Pixels.dp(context, LINE_DP));
        line.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
    }

    public void setListener(Listener value) {
        listener = value;
    }

    /**
     * La carte des agents. serverLine : sous le serveur (« 12 ms », « no answer »). Serveur
     * injoignable : les PC disparaissent ; CTOS (sur le téléphone seul) reste, en dernier.
     */
    public void show(boolean serverReachable, String serverText, List<Agent> list) {
        centre = new Node(serverReachable ? "server" : "server_red", "SERVER", serverText, serverReachable ? Palette.BRUME : Palette.ALERTE_TEXTE);
        centre.edge = serverReachable ? Palette.TRAIT : Palette.ALERTE;
        List<Node> all = new ArrayList<>();
        StringBuilder said = new StringBuilder(serverReachable ? "Server, " : "Server unreachable, ");
        if (serverReachable) {
            for (Agent a : list) {
                all.add(agentNode(a));
                said.append(a.name).append(a.isOnline() ? " online, " : " offline, ");
            }
        }
        Node ctos = new Node("fox_c", "CTOS", "phone only", Palette.BRUME);
        ctos.route = 0;
        all.add(ctos);
        emptyNote = serverReachable && list.isEmpty() ? "no PC yet · pair an agent from the dashboard" : null;
        setNodes(centre, all);
        setContentDescription(said.append("tap a PC to hack it, CTOS for the phone-only programs").toString());
    }

    /** Une carte quelconque : centre au milieu, les cases autour (carte des appareils de CTOS). */
    public void setNodes(Node middle, List<Node> list) {
        centre = middle;
        nodes.clear();
        nodes.addAll(list);
        pressed = -1;
        requestLayout();
        invalidate();
    }

    private static Node agentNode(Agent a) {
        boolean online = a.isOnline();
        boolean busy = online && a.activeCommands > 0;
        String text;
        int color;
        if (busy) {
            text = a.activeCommands + " running";
            color = Palette.CYAN;
        } else if (online) {
            text = a.latencyMs < 0 ? "online" : a.latencyMs < 1 ? "< 1 ms" : a.latencyMs + " ms";
            color = Palette.BRUME;
        } else {
            text = "seen " + Format.agoRounded(a.lastSeen);
            color = Palette.ALERTE_TEXTE;
        }
        Node n = new Node(online ? "computer" : "computer_off", tagName(a.name), text, color);
        n.edge = busy ? Palette.CYAN : online ? Palette.TRAIT : Palette.OBLIQUES;
        n.ghost = !online;
        n.alpha = online ? OPAQUE : GHOST_ALPHA;
        n.route = busy ? Palette.CYAN : online ? Palette.TRAIT : Palette.ACIER;
        n.packets = busy ? 2 : online ? 1 : 0;
        return n;
    }

    /** Relâche la case touchée (l'écran HACK s'est ouvert). */
    public void release() {
        pressed = -1;
        invalidate();
    }

    // --- Géométrie : tout se compte depuis le centre de l'écran, comme le pavage ---------

    private float tile() {
        return Hex.tile(getContext());
    }

    private float radius() {
        return HexMenuView.cellRadius(getContext(), getWidth());
    }

    /**
     * Le centre de l'écran, dans la vue, défilement à zéro : la vue est dans une page qui
     * défile, son parent ne bouge pas.
     */
    private float[] center() {
        View parent = (View) getParent();
        View root = getRootView();
        parent.getLocationInWindow(here);
        return new float[]{root.getWidth() / 2f - here[0] - getLeft(), root.getHeight() / 2f - here[1] - getTop()};
    }

    /**
     * La case du PC i : les quatre voisines du centre (haut gauche, haut droite, bas gauche,
     * bas droite), puis des rangs plus bas, toujours sur les centres des cases du pavage.
     */
    private float[] slot(float[] c, int i) {
        float half = tile() * Hex.HALF_WIDTH;
        float dy = 1.5f * tile();
        int side = i % 2 == 0 ? -1 : 1;
        int row = i < 2 ? -1 : 2 * (i / 2) - 1; // -1, 1, 3, 5… : un rang de cases sur deux
        return new float[]{c[0] + side * half, c[1] + row * dy};
    }

    /**
     * Du serveur au PC, sur les lignes du pavage, sans passer sur les étiquettes (sous chaque
     * hexagone) : vers le haut, le sommet haut de la case du centre puis la diagonale qui arrive
     * au PC par le bas de côté ; vers le bas, la diagonale jusqu'au sommet de son côté, puis
     * tout droit. shortcut: au-delà de quatre PC, la descente traverse les PC du dessus ; à
     * revoir si quelqu'un a plus de quatre PC.
     */
    private Path routeTo(float[] c, float[] p) {
        float t = tile();
        Path path = new Path();
        path.moveTo(c[0], c[1]);
        if (p[1] < c[1]) {
            path.lineTo(c[0], c[1] - t);
        } else {
            path.lineTo(p[0], c[1] + t / 2);
        }
        path.lineTo(p[0], p[1]);
        return path;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        // Au-delà de quatre PC, la carte descend et défile
        if (nodes.size() > 4 && getParent() != null) {
            int rows = (nodes.size() + 1) / 2;
            float bottom = ((View) getParent()).getHeight() / 2f + (2 * rows - 3) * 1.5f * Hex.tile(getContext())
                    + HexMenuView.cellRadius(getContext(), width) + Pixels.dp(getContext(), LABEL_ROOM_DP);
            height = Math.max(height, (int) Math.ceil(bottom));
        }
        setMeasuredDimension(width, height);
    }

    // --- Dessin ---------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() == 0 || getParent() == null) return;
        float[] c = center();
        float r = radius();
        boolean calm = Pixels.calm(getContext());
        long now = SystemClock.uptimeMillis();
        boolean moving = false;

        // Les trajets d'abord : les hexagones (pleins de noir) les couvrent
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            if (n.route == 0) continue;
            Path path = routeTo(c, slot(c, i));
            route.setColor(n.route);
            canvas.drawPath(path, route);
            if (n.packets > 0 && !calm) {
                boolean busy = n.packets > 1;
                long period = busy ? PACKET_MS / 2 : PACKET_MS;
                PathMeasure measure = new PathMeasure(path, false);
                float length = measure.getLength();
                float[] at = new float[2];
                int count = n.packets;
                for (int k = 0; k < count; k++) {
                    float t = ((now + k * period / count + i * period / TICKS_PER_ROW) % period) / (float) period;
                    // Le paquet ne se montre qu'entre les deux hexagones
                    float d = r + t * Math.max(0, length - 2 * r);
                    measure.getPosTan(d, at, null);
                    float s = Pixels.dp(getContext(), PACKET_DP) / 2f;
                    packet.setColor(busy ? Palette.CYAN : Palette.BRUME);
                    canvas.drawRect(at[0] - s, at[1] - s, at[0] + s, at[1] + s, packet);
                }
                moving = true;
            }
        }
        for (int i = 0; i < nodes.size(); i++) drawNode(canvas, nodes.get(i), slot(c, i), r, i + 1 == pressed);
        drawNode(canvas, centre, c, r, pressed == 0);

        if (emptyNote != null) {
            line.setColor(Palette.BRUME);
            float y = c[1] + r + Pixels.dp(getContext(), LABEL_ROOM_DP + EMPTY_DP);
            canvas.drawText(emptyNote, c[0], y, line);
        }
        if (moving) postInvalidateOnAnimation();
    }

    private void drawNode(Canvas canvas, Node n, float[] p, float r, boolean on) {
        node(canvas, p, r, on, n.edge, n.ghost, n.icon, n.alpha);
        label(canvas, p, r, n.name, n.line, n.lineColor);
    }

    /** L'hexagone : plein de noir (blanc s'il est touché), bord, icône au centre. */
    private void node(Canvas canvas, float[] p, float r, boolean on, int edge, boolean ghost, String icon, int alpha) {
        Path outline = Hex.outline(p[0], p[1], r);
        fill.setColor(on ? Palette.CRAIE : Palette.NOIR);
        canvas.drawPath(outline, fill);
        stroke.setColor(on ? Palette.CRAIE : edge);
        stroke.setPathEffect(ghost ? new DashPathEffect(new float[]{Pixels.dp(getContext(), GHOST_DASH_DP), Pixels.dp(getContext(), GHOST_DASH_DP)}, 0) : null);
        canvas.drawPath(outline, stroke);
        stroke.setPathEffect(null);
        int size = Pixels.GRID * Math.max(1, Pixels.scale(getContext(), Math.min(HexMenuView.ICON_MAX_DP, r * HexMenuView.ICON_OF_RADIUS / getResources().getDisplayMetrics().density)));
        int left = Math.round(p[0] - size / 2f);
        int top = Math.round(p[1] - size / 2f);
        box.set(left, top, left + size, top + size);
        pixels.setColorFilter(on ? Pixels.ON_LIGHT : null);
        pixels.setAlpha(alpha);
        canvas.drawBitmap(Pixels.bitmap(getContext(), icon), null, box, pixels);
    }

    /** L'étiquette « \\NAME » aussi large que l'hexagone, puis la ligne d'état. */
    private void label(Canvas canvas, float[] p, float r, String name, String state, int color) {
        float half = r * Hex.HALF_WIDTH;
        float padX = Pixels.dp(getContext(), TAG_PAD_X_DP);
        float top = p[1] + r + Pixels.dp(getContext(), TAG_BELOW_DP);
        float bottom = top + tag.getTextSize() + 2 * Pixels.dp(getContext(), TAG_PAD_Y_DP);
        String text = "\\\\" + name;
        float right = Math.max(p[0] + half, p[0] - half + Math.min(tag.measureText(text) + 2 * padX, 2 * half + 2 * padX));
        block.setColor(Palette.CRAIE);
        canvas.drawRect(p[0] - half, top, right, bottom, block);
        CharSequence fitted = TextUtils.ellipsize(text, tag, right - (p[0] - half) - 2 * padX, TextUtils.TruncateAt.END);
        Paint.FontMetrics m = tag.getFontMetrics();
        canvas.drawText(fitted, 0, fitted.length(), p[0] - half + padX, (top + bottom) / 2 - (m.ascent + m.descent) / 2, tag);
        line.setColor(color);
        canvas.drawText(state, p[0], bottom + Pixels.dp(getContext(), LINE_BELOW_DP) - line.ascent(), line);
    }

    /** « Desktop PC » devient « DESKTOP_PC », comme les étiquettes des commandes. */
    public static String tagName(String name) {
        return name.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "_");
    }

    // --- Toucher ------------------------------------------------------------------------

    /** La case sous le doigt : 0 le serveur, i + 1 le PC i, -1 rien. */
    private int hit(float x, float y) {
        float[] c = center();
        float r = radius();
        if (inside(x, y, c, r)) return 0;
        for (int i = 0; i < nodes.size(); i++) if (inside(x, y, slot(c, i), r)) return i + 1;
        return -1;
    }

    private static boolean inside(float x, float y, float[] p, float r) {
        float dx = Math.abs(x - p[0]);
        float dy = Math.abs(y - p[1]);
        return dx <= r * Hex.HALF_WIDTH && dy <= r - dx * Hex.SLOPE;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = hit(event.getX(), event.getY());
                invalidate();
                return pressed >= 0;
            case MotionEvent.ACTION_MOVE:
                if (pressed >= 0 && hit(event.getX(), event.getY()) != pressed) {
                    pressed = -1;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (pressed >= 0) {
                    int picked = pressed;
                    // Laisse voir la case remplie un instant, comme dans le menu
                    postDelayed(() -> open(picked), Pixels.calm(getContext()) ? 0 : Timing.MENU_PICKED_MS);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void open(int picked) {
        if (listener == null) return;
        if (picked == 0) {
            pressed = -1;
            invalidate();
            listener.onCentre();
        } else if (picked - 1 < nodes.size()) {
            listener.onNode(picked - 1);
        }
    }
}
