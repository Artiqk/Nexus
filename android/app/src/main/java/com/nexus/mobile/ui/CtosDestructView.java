package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;

import com.nexus.mobile.widget.Palette;

import java.util.Locale;
import java.util.Random;

/**
 * DESTRUCT en plein écran : tout rouge, bandes de danger, un nombre énorme et une forte
 * vibration à chaque seconde. À zéro : du verre fêlé (CRACKED) ou JUST KIDDING ; un toucher
 * ramène au menu de l'appareil. L'écran du téléphone n'a rien, bien sûr.
 */
final class CtosDestructView extends CtosFull {

    private static final long SECOND_MS = 1000;
    private static final int BACK_RED = 0xFF1A0000;
    private static final int STRIPE_DARK = 0xFF1A0000;
    private static final int RAYS = 11;
    private static final int TEMP_FROM = 38;
    private static final int TEMP_TO = 92;

    private final String device;
    private final int seconds;
    private final boolean cracked;
    private final TextPaint title;
    private final TextPaint note;
    private final TextPaint number;
    private final TextPaint warn;
    private final TextPaint faint;
    private final Path crack = new Path();
    private final Path rings = new Path();
    private int buzzed = -1;
    private boolean zero;

    CtosDestructView(Context context, String device, int seconds, boolean cracked, Exit exit) {
        super(context, exit);
        this.device = device;
        this.seconds = seconds;
        this.cracked = cracked;
        title = paint(Ui.pixel(context), dp(26), Palette.ALERTE, 0.15f);
        note = paint(Ui.mono(context), dp(10), Palette.ALERTE_TEXTE, 0.25f);
        number = paint(Ui.pixel(context), dp(190), Palette.ALERTE, 0);
        number.setShadowLayer(dp(18), 0, 0, Palette.ALERTE);
        warn = paint(Ui.mono(context), dp(12), Palette.CRAIE, 0.35f);
        faint = paint(Ui.mono(context), dp(12), Palette.ENCRE_DOUCE, 0.1f);
        setLayerType(LAYER_TYPE_SOFTWARE, null); // l'ombre lumineuse du nombre
        setContentDescription("Self-destruct countdown, " + seconds + " seconds");
    }

    @Override
    long nextBeat(long t) {
        long total = seconds * SECOND_MS;
        return t >= total ? -1 : (t / SECOND_MS + 1) * SECOND_MS;
    }

    @Override
    void tapped() {
        if (zero) finish(true);
    }

    @Override
    void paint(Canvas canvas, long t) {
        int left = (int) Math.max(0, seconds - t / SECOND_MS);
        if (left == 0) {
            if (!zero) {
                zero = true;
                Sfx.failure(getContext());
                announceForAccessibility(cracked ? "Screen cracked. Just kidding." : "Just kidding");
            }
            canvas.drawColor(Palette.NOIR);
            if (cracked) drawCrack(canvas);
            else {
                title.setColor(Palette.CRAIE);
                center(canvas, "JUST KIDDING", cy(), title);
            }
            center(canvas, "just kidding :)", getHeight() - dp(60), faint);
            if (cracked) canvas.drawText("0:00", side, side + faint.getTextSize(), faint);
            return;
        }
        if (left != buzzed) {
            buzzed = left;
            Haptics.granted(getContext());
        }
        canvas.drawColor(BACK_RED);
        stripes(canvas, side);
        stripes(canvas, getHeight() - side - dp(26));
        float h = getHeight();
        title.setColor(Palette.ALERTE);
        center(canvas, "SELF-DESTRUCT", h * 0.17f, title);
        center(canvas, device + " WILL BE WIPED", h * 0.17f + dp(28), note);
        Paint.FontMetrics m = number.getFontMetrics();
        center(canvas, String.format(Locale.ROOT, "%02d", left), cy() - (m.ascent + m.descent) / 2, number);
        float done = 1 - (left - 1) / (float) seconds;
        int temp = Math.round(TEMP_FROM + (TEMP_TO - TEMP_FROM) * done);
        note.setTextSize(dp(13));
        center(canvas, "\\\\BATTERY TEMP · " + temp + " °C", h * 0.72f, note);
        note.setTextSize(dp(10));
        center(canvas, "DO NOT DROP THE PHONE", h * 0.79f, warn);
    }

    /** Une bande de danger : biais rouges sur fond sombre. */
    private void stripes(Canvas canvas, float top) {
        float height = dp(26);
        float step = dp(36);
        canvas.save();
        canvas.clipRect(0, top, getWidth(), top + height);
        canvas.drawColor(STRIPE_DARK);
        fill.setColor(Palette.ALERTE);
        for (float x = -height; x < getWidth() + height; x += step) {
            Path p = new Path();
            p.moveTo(x, top + height);
            p.lineTo(x + step / 2, top + height);
            p.lineTo(x + step / 2 + height * 0.6f, top);
            p.lineTo(x + height * 0.6f, top);
            p.close();
            canvas.drawPath(p, fill);
        }
        canvas.restore();
    }

    /** Le verre fêlé : des rayons brisés depuis un point d'impact, et des arcs autour. */
    private void drawCrack(Canvas canvas) {
        float x0 = getWidth() * 0.62f;
        float y0 = getHeight() * 0.4f;
        if (crack.isEmpty()) {
            Random r = new Random(device.hashCode());
            float reach = (float) Math.hypot(getWidth(), getHeight());
            for (int i = 0; i < RAYS; i++) {
                double a = (i + r.nextFloat() * 0.6) * Math.PI * 2 / RAYS;
                crack.moveTo(x0, y0);
                float d = 0;
                float x = x0;
                float y = y0;
                while (d < reach) {
                    d += dp(40) + r.nextFloat() * dp(120);
                    a += (r.nextFloat() - 0.5f) * 0.35f;
                    x = x0 + (float) Math.cos(a) * d;
                    y = y0 + (float) Math.sin(a) * d;
                    crack.lineTo(x, y);
                }
            }
            for (int k = 1; k <= 3; k++) {
                float rad = dp(14) * k + r.nextFloat() * dp(10);
                for (int s = 0; s < 6; s++) {
                    float start = r.nextFloat() * 360;
                    rings.addArc(new RectF(x0 - rad, y0 - rad, x0 + rad, y0 + rad), start, 20 + r.nextFloat() * 30);
                }
            }
        }
        // L'impact : un halo blanc pâle
        fill.setColor(0x33FFFFFF);
        canvas.drawCircle(x0, y0, dp(26), fill);
        stroke.setColor(Palette.CRAIE);
        stroke.setStrokeWidth(dp(1.5f));
        canvas.drawPath(crack, stroke);
        stroke.setStrokeWidth(dp(1));
        stroke.setColor(Palette.BRUME);
        canvas.drawPath(rings, stroke);
    }
}
