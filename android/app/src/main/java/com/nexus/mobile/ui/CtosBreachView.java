package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextPaint;

import com.nexus.mobile.widget.Hex;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Timing;

import java.util.Locale;
import java.util.Random;

/**
 * NET, l'intrusion en plein écran : vidage hexadécimal qui défile, la ligne de commande, la
 * case principale avec le chargeur de toujours (un triangle blanc qui tourne), un hash qui se fige
 * lettre après lettre et la barre-minuteur. Puis ACCESS GRANTED (case cyan cochée, son et
 * vibration) ; un toucher ouvre la carte des appareils.
 */
final class CtosBreachView extends CtosFull {

    private static final int DUMP_ROWS = 18;
    private static final int DUMP_WORDS = 8;
    private static final long DUMP_STEP_MS = 110;
    private static final int HASH_CHARS = 16;
    private static final String HEX = "0123456789ABCDEF";
    private static final int DUMP_ALPHA = 70;

    private final String domain;
    private final long duration;
    private final int hosts;
    private final TextPaint mono;
    private final TextPaint dump;
    private final TextPaint cyan;
    private final TextPaint big;
    private final TextPaint small;
    private final Random noise = new Random();
    private final String hash;
    private boolean granted;

    CtosBreachView(Context context, String domain, long duration, int hosts, Exit exit) {
        super(context, exit);
        this.domain = domain;
        this.duration = duration;
        this.hosts = hosts;
        mono = paint(Ui.mono(context), dp(11), Palette.CRAIE, 0);
        dump = paint(Ui.mono(context), dp(10), Palette.BRUME, 0.05f);
        dump.setAlpha(DUMP_ALPHA);
        cyan = paint(Ui.mono(context), dp(13), Palette.CYAN, 0.15f);
        big = paint(Ui.pixel(context), dp(44), Palette.CRAIE, 0.1f);
        small = paint(Ui.mono(context), dp(10), Palette.BRUME, 0.25f);
        StringBuilder h = new StringBuilder();
        Random r = new Random(domain.hashCode());
        for (int i = 0; i < HASH_CHARS; i++) h.append(HEX.charAt(r.nextInt(HEX.length())));
        hash = h.toString();
        setContentDescription("Breaching " + domain);
    }

    private long step() {
        return duration / Hex.SIDES;
    }

    @Override
    long nextBeat(long t) {
        if (t >= duration) return -1;
        return (t / step() + 1) * step();
    }

    @Override
    void tapped() {
        if (granted) finish(true);
    }

    @Override
    void paint(Canvas canvas, long t) {
        float top = side;
        // Le vidage, très discret en haut ; il s'arrête une fois l'accès accordé
        long scroll = (granted ? duration : t) / DUMP_STEP_MS;
        float line = dump.getTextSize() * 1.35f;
        // Autant de lignes que la place au-dessus de la ligne de commande en laisse
        int rows = Math.min(DUMP_ROWS, (int) ((cy() - radius() - dp(40) - top) / line));
        for (int row = 0; row < rows; row++) {
            Random r = new Random((scroll + row) * 7919L);
            StringBuilder text = new StringBuilder(String.format(Locale.ROOT, "%04X", (int) ((0x4F20 + (scroll + row) * 16) & 0xFFFF)));
            for (int w = 0; w < DUMP_WORDS; w++) text.append(' ').append(String.format(Locale.ROOT, "%04X", r.nextInt(0x10000)));
            canvas.drawText(text.toString(), side, top + row * line - dump.ascent(), dump);
        }
        float cx = cx();
        float cy = cy();
        float r = radius();
        if (t >= duration && !granted) {
            granted = true;
            Sfx.granted(getContext());
            announceForAccessibility("Access granted");
        }
        if (granted) {
            drawGranted(canvas, cx, cy, r);
            return;
        }
        float progress = Math.min(1, t / (float) duration);
        int parts = (int) Math.floor(progress * Hex.SIDES);
        // Le chargeur de toujours : un triangle blanc qui fait le tour, la croix par-dessus
        int turning = calm ? 0 : (int) ((t / Timing.LOADER_STEP_MS) % Hex.SIDES);
        canvas.drawText("root@ctos:~# ./breach --target " + domain, side, cy - r - dp(18), mono);
        // La case : noire, le triangle blanc du chargeur, la croix grise par-dessus
        fill.setColor(Palette.NOIR);
        canvas.drawPath(Hex.outline(cx, cy, r), fill);
        fill.setColor(Palette.CRAIE);
        canvas.drawPath(Hex.slice(cx, cy, r, turning), fill);
        stroke.setStrokeWidth(Hex.line(getContext()));
        stroke.setColor(Palette.TRAIT);
        for (int k = 0; k < 3; k++) canvas.drawLine(Hex.x(cx, r, k), Hex.y(cy, r, k), Hex.x(cx, r, k + 3), Hex.y(cy, r, k + 3), stroke);
        stroke.setStrokeWidth(Hex.mainLine(getContext()));
        canvas.drawPath(Hex.outline(cx, cy, r), stroke);
        Hex.cross(canvas, cx, cy, r * Hex.CROSS_RATIO, stroke);

        float y = cy + r + dp(30);
        center(canvas, "\\\\BYPASSING FIREWALL · " + Math.min(Hex.SIDES, parts + 1) + "/" + Hex.SIDES, y, cyan);
        // Le hash se fige de gauche à droite, le reste tourne
        int locked = Math.round(progress * HASH_CHARS);
        StringBuilder h = new StringBuilder("SHA-512   ");
        for (int i = 0; i < HASH_CHARS; i++) {
            if (i > 0 && i % 4 == 0) h.append(' ');
            h.append(i < locked ? hash.charAt(i) : calm ? '·' : HEX.charAt(noise.nextInt(HEX.length())));
        }
        mono.setColor(Palette.CRAIE);
        center(canvas, h.toString(), y + dp(24), mono);
        int node = Math.min(Hex.SIDES, parts + 1);
        drawBar(canvas, y + dp(46), "BREACH", "INJECTING PAYLOAD · NODE " + node + " OF " + Hex.SIDES, t, progress);
    }

    private void drawGranted(Canvas canvas, float cx, float cy, float r) {
        fill.setColor(Palette.CYAN);
        canvas.drawPath(Hex.outline(cx, cy, r), fill);
        stroke.setColor(Palette.NOIR);
        stroke.setStrokeWidth(Hex.markLine(getContext()));
        stroke.setStrokeCap(Paint.Cap.SQUARE);
        Hex.check(canvas, cx, cy, r, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        float y = cy + r + dp(70);
        big.setColor(Palette.CRAIE);
        center(canvas, "ACCESS", y, big);
        big.setColor(Palette.CYAN);
        center(canvas, "GRANTED", y + big.getTextSize(), big);
        small.setColor(Palette.BRUME);
        center(canvas, domain + " · " + hosts + " HOSTS OPEN", y + big.getTextSize() + dp(34), small);
        small.setColor(Palette.ENCRE_DOUCE);
        center(canvas, "tap anywhere", getHeight() - dp(40), small);
    }
}
