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

    public static final int CRAIE = 0xFFF1F3F4;
    public static final int BRUME = 0xFFA3ACB2;
    public static final int ALERTE_TEXTE = 0xFFFF7A70;

    /** Millisecondes par caractère tapé. */
    private static final int SPEED = 9;

    private final Typeface mono;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Queue<Runnable> queue = new ArrayDeque<>();
    private final View cursor;
    private boolean typing;

    public Terminal(Context context, Typeface mono) {
        super(context);
        this.mono = mono;
        setOrientation(VERTICAL);
        int pad = Pixels.dp(context, 14);
        setPadding(pad, pad, pad, pad);
        setBackground(new CoinDrawable(0xFF000000, Pixels.dp(context, 3)));

        cursor = new View(context);
        cursor.setBackgroundColor(CRAIE);
        LayoutParams params = new LayoutParams(Pixels.dp(context, 8), Pixels.dp(context, 15));
        params.topMargin = Pixels.dp(context, 3);
        addView(cursor, params);
        if (!Pixels.calm(context)) {
            Animation blink = new AlphaAnimation(1, 0);
            blink.setDuration(600);
            blink.setRepeatMode(Animation.REVERSE);
            blink.setRepeatCount(Animation.INFINITE);
            blink.setInterpolator(input -> input < 0.5f ? 0f : 1f);
            cursor.startAnimation(blink);
        }
    }

    private TextView newLine(int color) {
        TextView line = new TextView(getContext());
        line.setTypeface(mono);
        line.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        line.setTextColor(color);
        line.setLineSpacing(0, 1.15f);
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
                    if (shown[0] < text.length()) handler.postDelayed(this, SPEED * 2);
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
