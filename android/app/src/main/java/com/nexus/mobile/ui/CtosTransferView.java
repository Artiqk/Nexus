package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextPaint;
import android.text.TextUtils;

import com.nexus.mobile.widget.Hex;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Timing;

import java.util.Locale;
import java.util.Random;

/**
 * TRANSFER en plein écran : la source (ou la destination), le nom de l'archive, la liste des
 * fichiers qui se cochent un à un, l'anneau cyan autour de la case (icône transfer), la
 * vitesse qui saute et la barre-minuteur. À la fin : le flash de réussite, puis retour.
 */
final class CtosTransferView extends CtosFull {

    private static final long DURATION_MS = 20_000;
    private static final long SPEED_STEP_MS = 350;
    private static final float GB = 1024f;

    private final Ctos.Device device;
    private final boolean upload;
    private final String[] names;
    private final String[] sizes;
    /** Où chaque fichier se termine, en part de la durée. */
    private final float[] ends;
    private final float totalMb;
    private final TextPaint caption;
    private final TextPaint mono;
    private final TextPaint pixel;
    private final TextPaint cyan;
    private final Random random = new Random();
    private boolean done;

    CtosTransferView(Context context, Ctos.Device device, boolean upload, Exit exit) {
        super(context, exit);
        withGrid();
        this.device = device;
        this.upload = upload;
        String[] files = upload ? Ctos.UPLOAD : device.files;
        names = new String[files.length];
        sizes = new String[files.length];
        ends = new float[files.length];
        float[] weight = new float[files.length];
        float sum = 0;
        for (int i = 0; i < files.length; i++) {
            String[] parts = files[i].split("\\|");
            names[i] = parts[0];
            sizes[i] = parts.length > 1 ? parts[1] : "?";
            weight[i] = 1 + random.nextFloat();
            sum += weight[i];
        }
        float at = 0;
        for (int i = 0; i < files.length; i++) {
            at += weight[i] / sum;
            ends[i] = at;
        }
        totalMb = (upload ? 2 + random.nextInt(6) : 1 + random.nextInt(3)) * GB + random.nextInt(900);
        caption = paint(Ui.mono(context), dp(9), Palette.BRUME, 0.2f);
        mono = paint(Ui.mono(context), dp(12), Palette.CRAIE, 0);
        pixel = paint(Ui.pixel(context), dp(18), Palette.NOIR, 0);
        cyan = paint(Ui.mono(context), dp(13), Palette.CYAN, 0.15f);
        setContentDescription((upload ? "Uploading to " : "Downloading from ") + device.name);
    }

    @Override
    long nextBeat(long t) {
        float p = t / (float) DURATION_MS;
        for (float end : ends) if (end > p + 0.001f) return (long) (end * DURATION_MS);
        return -1;
    }

    @Override
    void paint(Canvas canvas, long t) {
        float progress = Math.min(1, t / (float) DURATION_MS);
        float y = side + dp(8);
        canvas.drawText(upload ? "DESTINATION" : "SOURCE", side, y - caption.ascent(), caption);
        y += caption.getTextSize() + dp(6);
        mono.setColor(Palette.CRAIE);
        canvas.drawText(device.name + " · " + device.ip, side, y - mono.ascent(), mono);
        y += mono.getTextSize() + dp(10);
        y = tag(canvas, pixel, "\\\\" + (upload ? "VIRUS.EXE" : "DOCUMENTS.ZIP"), y) + dp(10);
        // Les fichiers : carré cyan fait, ▸ en cours, □ à venir
        float right = getWidth() - side;
        for (int i = 0; i < names.length; i++) {
            boolean fileDone = progress >= ends[i];
            boolean current = !fileDone && (i == 0 || progress >= ends[i - 1]);
            float base = y + i * dp(21) - mono.ascent();
            mono.setColor(fileDone || current ? Palette.CRAIE : Palette.TRAIT);
            if (fileDone) {
                fill.setColor(Palette.CYAN);
                float s = dp(6);
                canvas.drawRect(side, base - s - dp(2), side + s, base - dp(2), fill);
            } else {
                canvas.drawText(current ? "▸" : "□", side, base, mono);
            }
            CharSequence name = TextUtils.ellipsize(names[i], mono, right - side - dp(90), TextUtils.TruncateAt.END);
            canvas.drawText(name, 0, name.length(), side + dp(16), base, mono);
            mono.setTextAlign(Paint.Align.RIGHT);
            mono.setColor(Palette.TRAIT);
            canvas.drawText(sizes[i], right, base, mono);
            mono.setTextAlign(Paint.Align.LEFT);
        }

        float cx = cx();
        float cy = cy();
        float r = radius();
        if (progress >= 1) {
            if (!done) {
                done = true;
                Sfx.success(getContext());
                later(() -> finish(true), Timing.DONE_FLASH_MS + Timing.MENU_PICKED_MS);
            }
            fill.setColor(Palette.CYAN);
            canvas.drawPath(Hex.outline(cx, cy, r), fill);
            stroke.setColor(Palette.NOIR);
            stroke.setStrokeWidth(Hex.markLine(getContext()));
            stroke.setStrokeCap(Paint.Cap.SQUARE);
            Hex.check(canvas, cx, cy, r, stroke);
            stroke.setStrokeCap(Paint.Cap.BUTT);
            return;
        }
        mainHex(canvas, cx, cy, r, Palette.TRAIT, "transfer");
        ring(canvas, cx, cy, r, progress, Palette.CYAN);

        // La vitesse saute un peu, tirée de nouveau à chaque pas
        Random step = new Random(t / SPEED_STEP_MS);
        float speed = (upload ? 8 : 30) + step.nextFloat() * (upload ? 9 : 26);
        y = cy + r + dp(30);
        center(canvas, String.format(Locale.ROOT, "\\\\%s · %.1f MB/s", upload ? "UPLOADING" : "DOWNLOADING", speed), y, cyan);
        float doneMb = totalMb * progress;
        long eta = (long) ((DURATION_MS - t) / 1000);
        String legend = String.format(Locale.ROOT, "%s OF %s · ETA %02d:%02d", size(doneMb), size(totalMb), eta / 60, eta % 60);
        drawBar(canvas, y + dp(20), upload ? "UPLOAD" : "DOWNLOAD", legend, t, progress);
    }

    private static String size(float mb) {
        return mb >= GB ? String.format(Locale.ROOT, "%.2f GB", mb / GB) : String.format(Locale.ROOT, "%.0f MB", mb);
    }
}
