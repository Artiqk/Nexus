package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Un écran de terminal : fond noir, chasse fixe, lignes tapées une à une et curseur
 * clignotant. Ce qui s'y affiche vient toujours de vraies réponses du serveur.
 */
public class Terminal extends LinearLayout {

    // Tailles, en dp (et sp pour le texte)
    private static final float PAD_DP = 14;
    private static final float STEP_DP = 3;
    private static final float CURSOR_WIDTH_DP = 8;
    private static final float CURSOR_HEIGHT_DP = 15;
    private static final float CURSOR_TOP_DP = 3;
    private static final float TEXT_SP = 13;
    private static final float LINE_SPACING = 1.15f;
    /** Le curseur clignote franchement : allumé la moitié du temps, éteint l'autre. */
    private static final float BLINK_HALF = 0.5f;

    private final Typeface mono;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Queue<Runnable> queue = new ArrayDeque<>();
    private final View cursor;
    private boolean typing;

    public Terminal(Context context, Typeface mono) {
        super(context);
        this.mono = mono;
        setOrientation(VERTICAL);
        int pad = Pixels.dp(context, PAD_DP);
        setPadding(pad, pad, pad, pad);
        setBackground(new CoinDrawable(Palette.NOIR, Pixels.dp(context, STEP_DP)));

        cursor = new View(context);
        cursor.setBackgroundColor(Palette.CRAIE);
        LayoutParams params = new LayoutParams(Pixels.dp(context, CURSOR_WIDTH_DP), Pixels.dp(context, CURSOR_HEIGHT_DP));
        params.topMargin = Pixels.dp(context, CURSOR_TOP_DP);
        addView(cursor, params);
        if (!Pixels.calm(context)) {
            Animation blink = new AlphaAnimation(1, 0);
            blink.setDuration(Timing.CURSOR_BLINK_MS);
            blink.setRepeatMode(Animation.REVERSE);
            blink.setRepeatCount(Animation.INFINITE);
            blink.setInterpolator(input -> input < BLINK_HALF ? 0f : 1f);
            cursor.startAnimation(blink);
        }
    }

    private TextView newLine(int color) {
        TextView line = new TextView(getContext());
        line.setTypeface(mono);
        line.setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP);
        line.setTextColor(color);
        line.setLineSpacing(0, LINE_SPACING);
        addView(line, getChildCount() - 1, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return line;
    }

    /** Ajoute une ligne d'un coup. */
    public TextView print(String text, int color) {
        TextView line = newLine(color);
        line.setText(text);
        return line;
    }

    /** Ajoute une ligne tapée caractère par caractère, après celles déjà en attente. */
    public void type(final String text, final int color) {
        enqueue(() -> {
            if (Pixels.calm(getContext())) {
                print(text, color);
                next();
                return;
            }
            final TextView line = newLine(color);
            final int[] shown = {0};
            handler.post(new Runnable() {
                @Override
                public void run() {
                    shown[0] = Math.min(text.length(), shown[0] + 2);
                    line.setText(text.substring(0, shown[0]));
                    if (shown[0] < text.length()) handler.postDelayed(this, Timing.TYPE_MS);
                    else next();
                }
            });
        });
    }

    /** Exécute une action une fois que tout ce qui précède est affiché. */
    public void then(Runnable action) {
        enqueue(() -> {
            action.run();
            next();
        });
    }

    /** Petite pause dans la séquence. */
    public void pause(final long ms) {
        enqueue(() -> handler.postDelayed(this::next, Pixels.calm(getContext()) ? 0 : ms));
    }

    public void clear() {
        handler.removeCallbacksAndMessages(null);
        queue.clear();
        typing = false;
        while (getChildCount() > 1) removeViewAt(0);
    }

    private void enqueue(Runnable step) {
        queue.add(step);
        if (!typing) next();
    }

    private void next() {
        Runnable step = queue.poll();
        typing = step != null;
        if (step != null) step.run();
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }
}
