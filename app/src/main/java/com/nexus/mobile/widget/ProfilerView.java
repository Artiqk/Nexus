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
 * Fiche profil d'un PC, façon « profiler » : une barre de balayage descend sur l'icône du
 * PC pendant que des lignes de terminal défilent, puis la fiche s'affiche ligne par ligne,
 * avec un niveau de menace pour rire.
 */
public class ProfilerView extends View {

    /** Une ligne de la fiche : libellé et valeur. danger = valeur en rouge. */
    public static final class Fact {
        final String label;
        final String value;
        final boolean danger;

        public Fact(String label, String value, boolean danger) {
            this.label = label;
            this.value = value;
            this.danger = danger;
        }
    }

    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int ACIER = 0xFF343A3F;
    private static final int ALERTE = 0xFFFF0000;
    private static final int ALERTE_TEXTE = 0xFFFF7A70;
    private static final String[] SCAN_LINES = {
            "> handshake", "> fingerprint os", "> read processor", "> map memory", "> trace network", "> open session file",
    };
    private static final long LINE_MS = 220;
    private static final long REVEAL_MS = 90;
    private static final long MIN_SCAN = 1300;

    private final Paint pixels = new Paint();
    private final Paint block = new Paint();
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint value = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect box = new Rect();
    private final boolean calm;
    private final long started = SystemClock.uptimeMillis();
    private final List<Fact> facts = new ArrayList<>();
    private String name;
    private long revealAt = -1;
    private String footer = "tap to continue";

    public ProfilerView(Context context, String pcName, Typeface pixel, Typeface mono) {
        super(context);
        calm = Pixels.calm(context);
        name = pcName;
        pixels.setFilterBitmap(false);
        title.setTypeface(pixel);
        title.setColor(CRAIE);
        title.setTextSize(Pixels.dp(context, 44));
        label.setTypeface(mono);
        label.setColor(BRUME);
        label.setTextSize(Pixels.dp(context, 13));
        value.setTypeface(mono);
        value.setColor(CRAIE);
        value.setTextSize(Pixels.dp(context, 15));
        setBackgroundColor(0xFF000000);
        setClickable(true);
    }

    /** Les résultats sont là : la fiche s'affiche dès que le balayage minimal est fini. */
    public void reveal(String pcName, List<Fact> list, String note) {
        name = pcName;
        facts.clear();
        facts.addAll(list);
        if (note != null) footer = note;
        long earliest = started + (calm ? 0 : MIN_SCAN);
        revealAt = Math.max(SystemClock.uptimeMillis(), earliest);
        invalidate();
    }

    public boolean revealed() {
        return revealAt >= 0 && SystemClock.uptimeMillis() >= revealAt;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        int w = getWidth();
        int pad = Pixels.dp(getContext(), 24);
        int scale = Pixels.scale(getContext(), 88);
        int size = Pixels.GRID * scale;
        int iconTop = Pixels.dp(getContext(), 40);
        int left = (w - size) / 2;
        box.set(left, iconTop, left + size, iconTop + size);
        canvas.drawBitmap(Pixels.bitmap(getContext(), "computer"), null, box, pixels);

        boolean scanning = revealAt < 0 || now < revealAt;
        float y = iconTop + size + Pixels.dp(getContext(), 28);
        CharSequence fitted = TextUtils.ellipsize(name, title, w - 2 * pad, TextUtils.TruncateAt.END);
        canvas.drawText(fitted, 0, fitted.length(), pad, y, title);
        y += Pixels.dp(getContext(), 14);
        block.setColor(ACIER);
        canvas.drawRect(pad, y, w - pad, y + Pixels.dp(getContext(), 1), block);
        y += Pixels.dp(getContext(), 22);

        if (scanning) {
            // Barre de balayage qui descend sur l'icône, en marches de pixels
            int period = calm ? 1 : 900;
            float t = calm ? 0.5f : ((now - started) % period) / (float) period;
            int row = (int) (t * Pixels.GRID);
            block.setColor(ALERTE);
            canvas.drawRect(left - scale * 2, iconTop + row * scale, left + size + scale * 2, iconTop + (row + 1) * scale, block);
            int shown = calm ? SCAN_LINES.length : (int) Math.min(SCAN_LINES.length, (now - started) / LINE_MS + 1);
            for (int i = 0; i < shown; i++) {
                label.setColor(i == shown - 1 ? CRAIE : BRUME);
                canvas.drawText(SCAN_LINES[i] + (i == shown - 1 && (now / 250) % 2 == 0 ? " _" : ""), pad, y, label);
                y += label.getTextSize() * 1.7f;
            }
            label.setColor(BRUME);
            postInvalidateOnAnimation();
            return;
        }

        int shown = calm ? facts.size() : (int) Math.min(facts.size(), (now - revealAt) / REVEAL_MS + 1);
        float column = pad + label.measureText("THREAT LEVEL  ");
        for (int i = 0; i < shown; i++) {
            Fact fact = facts.get(i);
            canvas.drawText(fact.label, pad, y, label);
            value.setColor(fact.danger ? ALERTE_TEXTE : CRAIE);
            CharSequence v = TextUtils.ellipsize(fact.value, value, w - pad - column, TextUtils.TruncateAt.END);
            canvas.drawText(v, 0, v.length(), column, y, value);
            y += value.getTextSize() * 1.9f;
        }
        if (shown < facts.size()) {
            postInvalidateOnAnimation();
        } else {
            label.setColor(BRUME);
            y += Pixels.dp(getContext(), 10);
            canvas.drawText(footer, pad, y, label);
        }
    }
}
