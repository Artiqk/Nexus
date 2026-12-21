package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.text.TextPaint;

import com.nexus.mobile.widget.Hex;
import com.nexus.mobile.widget.Palette;

import java.util.Locale;
import java.util.Random;

/**
 * TRACE en plein écran : la commande, la table du traceroute (saut, adresse, RTT, réseau) et
 * chaque saut qui pulse sur la grille, le 6e qui ne répond pas (* * *). À la fin : la mire
 * rouge sur la case du centre, TARGET FOUND et le texte choisi sur la page.
 */
final class CtosTraceView extends CtosFull {

    private static final int HOPS = 7;
    private static final int TIMEOUT_HOP = 5;
    private static final long HOP_MS = 2800;
    private static final long PULSE_MS = 900;
    private static final String[] PLACES = {"HOME", "PARIS", "FRANKFURT", "AMSTERDAM", "REYKJAVIK", "?", "TARGET"};
    private static final String[] NETWORKS = {"HOME ROUTER", "ISP · BB", "OPENTRANSIT", "ARELION", "TOR EXIT · STRIPPED", "", "TARGET"};

    private final String command;
    private final String reveal;
    private final String[] addresses = new String[HOPS];
    private final int[] rtts = new int[HOPS];
    /** Où chaque saut tombe sur l'écran, en part de la largeur et de la hauteur. */
    private final float[][] spots = new float[HOPS][];
    private final TextPaint mono;
    private final TextPaint small;
    private final TextPaint pixel;
    private final TextPaint red;
    private final TextPaint white;
    private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean found;

    CtosTraceView(Context context, Ctos.Device device, boolean location, String reveal, Exit exit) {
        super(context, exit);
        withGrid();
        this.command = "root@ctos:~# traceroute " + (location ? device.ip : device.user);
        this.reveal = reveal.toUpperCase(Locale.ROOT);
        Random r = new Random();
        int rtt = 1;
        for (int i = 0; i < HOPS; i++) {
            addresses[i] = i == 0 ? "192.168.1.1" : (10 + r.nextInt(200)) + "." + r.nextInt(256) + "." + r.nextInt(256) + "." + (1 + r.nextInt(254));
            rtt += i == 0 ? 0 : 4 + r.nextInt(25);
            rtts[i] = rtt;
            spots[i] = new float[]{0.1f + r.nextFloat() * 0.5f, 0.19f + r.nextFloat() * 0.26f};
        }
        spots[0] = new float[]{0.18f, 0.2f};
        mono = paint(Ui.mono(context), dp(11), Palette.CRAIE, 0);
        small = paint(Ui.mono(context), dp(9), Palette.CRAIE, 0.2f);
        pixel = paint(Ui.pixel(context), dp(18), Palette.NOIR, 0);
        red = paint(Ui.pixel(context), dp(34), Palette.ALERTE, 0.08f);
        white = paint(Ui.pixel(context), dp(20), Palette.CRAIE, 0.12f);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(dp(2));
        dash.setPathEffect(new DashPathEffect(new float[]{dp(3), dp(4)}, 0));
        setContentDescription("Tracing " + device.name);
    }

    private long duration() {
        return HOPS * HOP_MS;
    }

    @Override
    long nextBeat(long t) {
        return t >= duration() ? -1 : (t / HOP_MS + 1) * HOP_MS;
    }

    @Override
    void tapped() {
        if (found) finish(true);
    }

    @Override
    void paint(Canvas canvas, long t) {
        int reached = (int) Math.min(HOPS, t / HOP_MS + 1); // le saut en cours compte
        boolean end = t >= duration();
        if (end && !found) {
            found = true;
            Sfx.granted(getContext());
            announceForAccessibility("Target found, " + reveal);
        }
        float w = getWidth();
        float h = getHeight();
        float y = side + dp(8);
        mono.setColor(Palette.CRAIE);
        canvas.drawText(command, side, y - mono.ascent(), mono);
        y = tag(canvas, pixel, "\\\\TRACE", y + mono.getTextSize() + dp(10));

        // Les sauts sur la grille : traits pointillés cyan entre ceux qui ont répondu
        int last = end ? HOPS - 2 : reached - 1; // la cible n'a pas sa place ici : la mire est au centre
        float prevX = -1;
        float prevY = -1;
        for (int i = 0; i <= Math.min(last, HOPS - 2); i++) {
            if (i == TIMEOUT_HOP) continue;
            float x = spots[i][0] * w;
            float sy = spots[i][1] * h;
            if (prevX >= 0) {
                dash.setColor(Palette.CYAN);
                canvas.drawLine(prevX, prevY, x, sy, dash);
            }
            prevX = x;
            prevY = sy;
            fill.setColor(Palette.CYAN);
            float s = dp(5);
            canvas.drawRect(x - s, sy - s, x + s, sy + s, fill);
            small.setColor(Palette.CRAIE);
            canvas.drawText(String.format(Locale.ROOT, "%02d %s", i + 1, PLACES[i]), x + dp(10), sy - dp(8), small);
            if (i == reached - 1 && !end && !calm) {
                // Le saut en cours pulse : un anneau qui grandit et s'efface
                float k = (t % PULSE_MS) / (float) PULSE_MS;
                stroke.setColor(Palette.CYAN);
                stroke.setStrokeWidth(dp(1.5f));
                stroke.setAlpha(Math.round(255 * (1 - k)));
                canvas.drawCircle(x, sy, dp(8) + k * dp(22), stroke);
                stroke.setAlpha(255);
            }
        }
        float cx = cx();
        float cy = cy();
        if (end) {
            // La mire rouge sur la case du centre, reliée au dernier saut
            dash.setColor(Palette.TRAIT);
            if (prevX >= 0) canvas.drawLine(prevX, prevY, cx, cy, dash);
            float r = radius() * 0.35f;
            stroke.setColor(Palette.ALERTE);
            stroke.setStrokeWidth(dp(3));
            canvas.drawPath(Hex.outline(cx, cy, r), stroke);
            canvas.drawLine(cx - r * 1.4f, cy, cx + r * 1.4f, cy, stroke);
            canvas.drawLine(cx, cy - r * 1.4f, cx, cy + r * 1.4f, stroke);
            fill.setColor(Palette.ALERTE);
            canvas.drawRect(cx - dp(5), cy - dp(5), cx + dp(5), cy + dp(5), fill);
        }

        // La table
        float top = Math.max(cy + radius() * 0.55f, y + dp(10));
        float[] cols = {side, side + dp(26), w * 0.5f, w * 0.62f};
        small.setColor(Palette.ENCRE_DOUCE);
        String[] heads = {"HOP", "ADDRESS", "RTT", "NETWORK"};
        for (int c = 0; c < heads.length; c++) canvas.drawText(heads[c], cols[c], top, small);
        float row = dp(17);
        for (int i = 0; i < Math.min(reached, HOPS); i++) {
            boolean target = i == HOPS - 1;
            if (target && !end) break;
            float base = top + (i + 1) * row;
            boolean current = i == reached - 1 && !end;
            mono.setColor(target ? Palette.ALERTE_TEXTE : current ? Palette.CYAN : Palette.CRAIE);
            canvas.drawText(String.format(Locale.ROOT, "%02d", i + 1), cols[0], base, mono);
            if (i == TIMEOUT_HOP) {
                canvas.drawText("* * *", cols[1], base, mono);
                continue;
            }
            canvas.drawText(addresses[i], cols[1], base, mono);
            canvas.drawText(target ? "—" : rtts[i] + " ms", cols[2], base, mono);
            canvas.drawText(NETWORKS[i], cols[3], base, mono);
        }

        float under = top + (HOPS + 1) * row + dp(14);
        if (end) {
            center(canvas, "TARGET FOUND", under + red.getTextSize(), red);
            center(canvas, reveal, under + red.getTextSize() + dp(34), white);
            small.setColor(Palette.BRUME);
            center(canvas, "± 3 M · SIGNAL STRONG", under + red.getTextSize() + dp(58), small);
            return;
        }
        float progress = Math.min(1, t / (float) duration());
        String step = "HOP " + reached + " OF " + HOPS + (reached - 1 == TIMEOUT_HOP ? " · NO REPLY" : reached >= TIMEOUT_HOP ? " · TOR LAYER STRIPPED" : "");
        drawBar(canvas, under, "TRACE", step, t, progress);
    }
}
