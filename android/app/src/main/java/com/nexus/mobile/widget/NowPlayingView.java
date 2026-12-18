package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Le bandeau « now playing » de l'onglet MEDIA et des pages des commandes média : état,
 * application, titre, artiste et progression ; un cadre en pointillés quand rien ne joue.
 * La position avance toute seule entre deux lectures du PC (toutes les 3 s).
 */
public class NowPlayingView extends View {

    private static final float HEIGHT_DP = 84;
    private static final float EMPTY_HEIGHT_DP = 36;
    private static final float PAD_DP = 10;
    private static final float SMALL_DP = 10;
    private static final float TITLE_DP = 15;
    private static final float LINE_DP = 1;
    private static final float BAR_DP = 3;
    private static final float DASH_DP = 4;
    private static final float GAP_DP = 6;
    private static final long FRAME_MS = 500;
    private static final long SECOND_MS = 1000;

    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint();
    private String state;
    private String app = "";
    private String name = "";
    private String artist = "";
    private double position = -1;
    private double duration = -1;
    private long readAt;

    public NowPlayingView(Context context, Typeface mono, Typeface bold) {
        super(context);
        small.setTypeface(mono);
        small.setTextSize(Pixels.dp(context, SMALL_DP));
        title.setTypeface(bold);
        title.setTextSize(Pixels.dp(context, TITLE_DP));
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(Pixels.dp(context, LINE_DP));
        setContentDescription("Nothing playing");
    }

    /** La réponse de now_playing, ou null (rien ne joue, ou pas encore lu). */
    public void set(JSONObject result) {
        String next = result == null ? null : result.optString("state", "");
        if (next != null && (next.isEmpty() || "null".equals(next))) next = null;
        boolean resize = (state == null) != (next == null);
        state = next;
        if (state != null) {
            app = result.optString("app", "");
            name = clean(result.optString("title", ""));
            artist = clean(result.optString("artist", ""));
            position = result.isNull("position_s") ? -1 : result.optDouble("position_s", -1);
            duration = result.isNull("duration_s") ? -1 : result.optDouble("duration_s", -1);
            readAt = SystemClock.uptimeMillis();
            setContentDescription((playing() ? "Playing " : "Paused ") + name + (artist.isEmpty() ? "" : " by " + artist) + " in " + app);
        } else {
            setContentDescription("Nothing playing");
        }
        if (resize) requestLayout();
        invalidate();
    }

    private static String clean(String text) {
        return "null".equals(text) ? "" : text;
    }

    private boolean playing() {
        return "playing".equals(state);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), state == null ? EMPTY_HEIGHT_DP : HEIGHT_DP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float pad = Pixels.dp(getContext(), PAD_DP);
        float inset = frame.getStrokeWidth() / 2;
        if (state == null) {
            float dash = Pixels.dp(getContext(), DASH_DP);
            frame.setPathEffect(new DashPathEffect(new float[]{dash, dash}, 0));
            frame.setColor(Palette.TRAIT);
            canvas.drawRect(inset, inset, w - inset, h - inset, frame);
            small.setColor(Palette.BRUME);
            String text = "nothing playing";
            canvas.drawText(text, (w - small.measureText(text)) / 2, h / 2 - (small.descent() + small.ascent()) / 2, small);
            return;
        }
        frame.setPathEffect(null);
        frame.setColor(Palette.TRAIT);
        canvas.drawRect(inset, inset, w - inset, h - inset, frame);

        // ▶ PLAYING · Spotify
        float y = pad - small.ascent();
        String mark = playing() ? "▶ PLAYING" : "❚❚ PAUSED";
        small.setColor(playing() ? Palette.CYAN : Palette.BRUME);
        canvas.drawText(mark, pad, y, small);
        small.setColor(Palette.BRUME);
        float x = pad + small.measureText(mark);
        canvas.drawText(TextUtils.ellipsize(" · " + app, small, w - pad - x, TextUtils.TruncateAt.END).toString(), x, y, small);

        y += small.descent() - title.ascent() + Pixels.dp(getContext(), 2);
        title.setColor(Palette.CRAIE);
        canvas.drawText(TextUtils.ellipsize(name.isEmpty() ? "Unknown title" : name, title, w - 2 * pad, TextUtils.TruncateAt.END).toString(), pad, y, title);
        y += title.descent() - small.ascent();
        small.setColor(Palette.BRUME);
        if (!artist.isEmpty()) canvas.drawText(TextUtils.ellipsize(artist, small, w - 2 * pad, TextUtils.TruncateAt.END).toString(), pad, y, small);

        // La progression, si l'application la donne
        if (duration > 0 && position >= 0) {
            double now = Math.min(duration, position + (playing() ? (SystemClock.uptimeMillis() - readAt) / (double) SECOND_MS : 0));
            String time = clock(now) + " / " + clock(duration);
            float tw = small.measureText(time);
            float barY = h - pad - Pixels.dp(getContext(), BAR_DP);
            float barRight = w - pad - tw - Pixels.dp(getContext(), GAP_DP);
            bar.setColor(Palette.ACIER);
            canvas.drawRect(pad, barY, barRight, barY + Pixels.dp(getContext(), BAR_DP), bar);
            bar.setColor(Palette.CYAN);
            canvas.drawRect(pad, barY, pad + (float) ((barRight - pad) * now / duration), barY + Pixels.dp(getContext(), BAR_DP), bar);
            canvas.drawText(time, w - pad - tw, barY + Pixels.dp(getContext(), BAR_DP) / 2 - (small.descent() + small.ascent()) / 2, small);
            if (playing()) postInvalidateDelayed(FRAME_MS);
        }
    }

    /** 2:14, ou 1:02:14 au-delà d'une heure. */
    static String clock(double seconds) {
        long s = Math.max(0, Math.round(Math.floor(seconds)));
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
