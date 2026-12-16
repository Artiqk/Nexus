package com.nexus.mobile.widget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Le moteur des cartes réseau : des trajets case par case et des paquets qui les
 * parcourent, dessinés en basse définition puis agrandis sans lissage, pour partager la
 * grille de pixels des icônes (même principe que public/js/views/map.js).
 *
 * Chaque paquet correspond à une vraie requête, dans le sens réel de son trajet.
 */
public final class PacketLayer {

    /** Opacité pleine d'un pixel. */
    private static final int OPAQUE = 255;
    /** Une liaison hors ligne : un pixel sur cinq, en pointillés. */
    private static final int OFFLINE_DOT_EVERY = 5;
    /** La tête du paquet : deux cases plus grosses (3×3 pixels) avant la traîne. */
    private static final int HEAD_CELLS = 2;
    private static final int HEAD_SIZE = 3;
    /** L'onde d'arrivée grandit de 9 à 15 pixels de demi-côté. */
    private static final int PULSE_START = 9;
    private static final int PULSE_GROWTH = 6;
    /** Part de l'écart parcourue tout droit avant la diagonale. */
    private static final float STRAIGHT_LEAD = 0.45f;

    public static final int IDLE = 0;
    public static final int ACTIVE = 1;
    public static final int OFFLINE = 2;

    /** Cases parcourues par milliseconde. */
    private static final float SPEED = 0.11f;
    private static final int TAIL = 10;


    private static final class Route {
        final int[][] cells;
        final int style;

        Route(int[][] cells, int style) {
            this.cells = cells;
            this.style = style;
        }
    }

    private static final class Packet {
        final String route;
        final boolean reverse;
        final long start;
        final boolean red;
        final int[] target;
        boolean arrived;

        Packet(String route, boolean reverse, long start, boolean red, int[] target) {
            this.route = route;
            this.reverse = reverse;
            this.start = start;
            this.red = red;
            this.target = target;
        }
    }

    private static final class Pulse {
        final int x;
        final int y;
        final long start;
        final boolean red;

        Pulse(int x, int y, long start, boolean red) {
            this.x = x;
            this.y = y;
            this.start = start;
            this.red = red;
        }
    }

    private final Map<String, Route> routes = new LinkedHashMap<>();
    private final List<Packet> packets = new ArrayList<>();
    private final List<Pulse> pulses = new ArrayList<>();
    private final Paint pen = new Paint();
    private final Paint blit = new Paint();
    private final Rect target = new Rect();
    private Bitmap bitmap;
    private Canvas pad;
    private int px = 1;

    public PacketLayer() {
        pen.setAntiAlias(false);
        blit.setFilterBitmap(false);
        blit.setAntiAlias(false);
    }

    /** @param width largeur en pixels écran @param scale taille d'une case en pixels écran */
    public void resize(int width, int height, int scale) {
        px = Math.max(1, scale);
        int columns = Math.max(1, (width + px - 1) / px);
        int lines = Math.max(1, (height + px - 1) / px);
        if (bitmap == null || bitmap.getWidth() != columns || bitmap.getHeight() != lines) {
            bitmap = Bitmap.createBitmap(columns, lines, Bitmap.Config.ARGB_8888);
            pad = new Canvas(bitmap);
        }
    }

    public int scale() {
        return px;
    }

    public void clearRoutes() {
        routes.clear();
    }

    public void route(String id, int[] from, int[] to, int style) {
        routes.put(id, new Route(trace(from, to), style));
    }

    /** Un trajet qui passe par plusieurs points, segment par segment. */
    public void path(String id, int[][] points, int style) {
        List<int[]> cells = new ArrayList<>();
        for (int i = 1; i < points.length; i++) {
            for (int[] cell : trace(points[i - 1], points[i])) cells.add(cell);
        }
        routes.put(id, new Route(cells.toArray(new int[0][]), style));
    }

    public boolean hasRoute(String id) {
        return routes.containsKey(id);
    }

    /** Durée du trajet complet, en millisecondes. */
    public long travel(String id) {
        Route route = routes.get(id);
        return route == null ? 0 : (long) (route.cells.length / SPEED);
    }

    /**
     * Lance un paquet. reverse = du bout du trajet vers son départ. target reçoit l'onde
     * d'arrivée (en cases), ou null.
     */
    public void fly(String route, boolean reverse, long delay, boolean red, int[] target) {
        if (!routes.containsKey(route)) return;
        packets.add(new Packet(route, reverse, SystemClock.uptimeMillis() + delay, red, target));
    }

    public void pulse(int[] at, boolean red) {
        if (at != null) pulses.add(new Pulse(at[0], at[1], SystemClock.uptimeMillis(), red));
    }

    public boolean busy() {
        return !packets.isEmpty() || !pulses.isEmpty();
    }

    /** Dessine tout. Retourne vrai s'il faut redessiner à l'image suivante. */
    public boolean draw(Canvas canvas) {
        if (bitmap == null) return false;
        long now = SystemClock.uptimeMillis();
        bitmap.eraseColor(0);

        for (Route route : routes.values()) {
            pen.setColor(route.style == ACTIVE ? Palette.LIEN_ACTIF : Palette.LIEN_REPOS);
            pen.setAlpha(OPAQUE);
            for (int i = 0; i < route.cells.length; i++) {
                if (route.style == OFFLINE && i % OFFLINE_DOT_EVERY != 0) continue;
                dot(route.cells[i][0], route.cells[i][1], 1);
            }
        }

        for (Iterator<Packet> it = packets.iterator(); it.hasNext(); ) {
            if (!drawPacket(it.next(), now)) it.remove();
        }
        for (Iterator<Pulse> it = pulses.iterator(); it.hasNext(); ) {
            if (!drawPulse(it.next(), now)) it.remove();
        }

        target.set(0, 0, bitmap.getWidth() * px, bitmap.getHeight() * px);
        canvas.drawBitmap(bitmap, null, target, blit);
        return busy();
    }

    private boolean drawPacket(Packet packet, long now) {
        Route route = routes.get(packet.route);
        if (route == null) return false;
        float head = (now - packet.start) * SPEED;
        if (head < 0) return true;
        int length = route.cells.length;
        if (head - TAIL > length) return false;
        if (head >= length && !packet.arrived) {
            packet.arrived = true;
            if (packet.target != null) pulses.add(new Pulse(packet.target[0], packet.target[1], now, packet.red));
        }
        pen.setColor(packet.red ? Palette.ALERTE : Palette.BLANC);
        for (int i = 0; i < TAIL; i++) {
            int index = (int) head - i;
            if (index < 0 || index >= length) continue;
            int[] cell = route.cells[packet.reverse ? length - 1 - index : index];
            pen.setAlpha(OPAQUE - OPAQUE * i / TAIL);
            if (i < HEAD_CELLS) dot(cell[0] - 1, cell[1] - 1, HEAD_SIZE);
            else dot(cell[0], cell[1], 1);
        }
        return true;
    }

    private boolean drawPulse(Pulse pulse, long now) {
        float age = (now - pulse.start) / (float) Timing.PACKET_PULSE_MS;
        if (age > 1) return false;
        if (age < 0) return true;
        int size = PULSE_START + (int) (age * PULSE_GROWTH);
        pen.setColor(pulse.red ? Palette.ALERTE : Palette.BLANC);
        pen.setAlpha((int) (OPAQUE * (1 - age)));
        int left = pulse.x - size;
        int top = pulse.y - size;
        int side = size * 2;
        pad.drawRect(left, top, left + side, top + 1, pen);
        pad.drawRect(left, top + side - 1, left + side, top + side, pen);
        pad.drawRect(left, top, left + 1, top + side, pen);
        pad.drawRect(left + side - 1, top, left + side, top + side, pen);
        return true;
    }

    private void dot(int x, int y, int size) {
        pad.drawRect(x, y, x + size, y + size, pen);
    }

    /**
     * Trajet en angles à 45°, case par case, comme le tracé de l'icône « traceroute » :
     * d'abord tout droit dans l'axe principal, puis en diagonale, puis tout droit.
     */
    static int[][] trace(int[] from, int[] to) {
        List<int[]> cells = new ArrayList<>();
        int x = from[0];
        int y = from[1];
        int sx = Integer.signum(to[0] - x);
        int sy = Integer.signum(to[1] - y);
        int dx = Math.abs(to[0] - x);
        int dy = Math.abs(to[1] - y);
        if (dy >= dx) {
            int lead = Math.max(0, Math.round((dy - dx) * STRAIGHT_LEAD));
            for (int i = 0; i < lead; i++) cells.add(new int[]{x, y += sy});
            while (x != to[0]) {
                if (y != to[1]) y += sy;
                cells.add(new int[]{x += sx, y});
            }
            while (y != to[1]) cells.add(new int[]{x, y += sy});
        } else {
            int lead = Math.max(0, Math.round((dx - dy) * STRAIGHT_LEAD));
            for (int i = 0; i < lead; i++) cells.add(new int[]{x += sx, y});
            while (y != to[1]) {
                if (x != to[0]) x += sx;
                cells.add(new int[]{x, y += sy});
            }
            while (x != to[0]) cells.add(new int[]{x += sx, y});
        }
        return cells.toArray(new int[0][]);
    }
}
