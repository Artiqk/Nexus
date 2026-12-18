package com.nexus.mobile.ui;

import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import com.nexus.mobile.widget.Pixels;

/**
 * Les gestes de la page d'une commande. Le doigt posé dans l'hexagone de l'icône inverse tout
 * l'écran ; s'il en sort, l'écran revient à la normale et rien ne part. Relâché dedans, la
 * commande part. Un toucher qui commence hors de l'hexagone n'inverse ni n'envoie rien.
 * Glisser de côté change de commande sans rien envoyer ; glisser vers le haut ouvre les détails,
 * même en partant de la poignée DETAILS, qu'un simple toucher ouvre aussi.
 */
final class StageTouch implements View.OnTouchListener {

    interface Actions {
        /** Vrai si un appui sur l'icône peut envoyer (PC en ligne, rien en cours). */
        boolean canPress();

        /** Vrai si (x, y) tombe dans l'hexagone de l'icône. */
        boolean onIcon(float x, float y);

        /** L'écran s'inverse (doigt posé) ou revient à la normale. */
        void pressed(boolean down);

        void send();

        /** Un toucher hors de l'icône : ferme le clavier. */
        void elsewhere();

        /** +1 pour la commande suivante, -1 pour la précédente. */
        void swipe(int step);

        void swipeUp();

        /** Vrai si (x, y) tombe sur la poignée DETAILS : un toucher l'ouvre. */
        boolean onHandle(float x, float y);
    }

    /** Un geste est franc quand il est nettement plus dans un sens que dans l'autre. */
    private static final float DOMINANT_RATIO = 1.2f;
    /** Un glissement lent compte au-delà de cette distance. */
    private static final float SWIPE_DP = 48;

    private final Actions actions;
    private final GestureDetector gestures;
    private final int slop;
    private final float swipe;
    private boolean pressed;
    private boolean moved;
    private boolean handled;
    private float downX;
    private float downY;

    StageTouch(Context context, final Actions actions) {
        this.actions = actions;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        swipe = Pixels.dp(context, SWIPE_DP);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                handled = true;
                if (actions.onIcon(e.getX(), e.getY())) actions.send();
                else if (actions.onHandle(e.getX(), e.getY())) actions.swipeUp();
                else actions.elsewhere();
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null) return false;
                handled = gesture(b.getX() - a.getX(), b.getY() - a.getY(), vx, vy);
                return handled;
            }
        });
        gestures.setIsLongpressEnabled(false);
    }

    @Override
    public boolean onTouch(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                moved = false;
                handled = false;
                pressed = actions.onIcon(downX, downY) && actions.canPress();
                if (pressed) actions.pressed(true);
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(event.getX() - downX, event.getY() - downY) > slop) moved = true;
                if (pressed && !actions.onIcon(event.getX(), event.getY())) {
                    // Sorti de l'hexagone : l'inversion s'annule, et rien ne partira
                    pressed = false;
                    actions.pressed(false);
                }
                break;
            default:
                break;
        }
        boolean consumed = gestures.onTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (pressed) actions.pressed(false);
            if (action == MotionEvent.ACTION_UP && moved && !handled) released(event);
            pressed = false;
        }
        return consumed;
    }

    /** Un doigt qui a bougé sans geste rapide : glissement lent, ou envoi s'il revient sur l'icône. */
    private void released(MotionEvent event) {
        float dx = event.getX() - downX;
        float dy = event.getY() - downY;
        if (gesture(dx, dy, 0, 0)) return;
        if (pressed && actions.onIcon(event.getX(), event.getY())) actions.send();
    }

    /** Glissement de côté ou vers le haut. Retourne vrai s'il a été reconnu. */
    private boolean gesture(float dx, float dy, float vx, float vy) {
        boolean sideways = Math.abs(dx) > Math.abs(dy) * DOMINANT_RATIO;
        boolean upwards = dy < 0 && Math.abs(dy) > Math.abs(dx) * DOMINANT_RATIO;
        boolean fling = vx != 0 || vy != 0;
        if (sideways && (fling || Math.abs(dx) >= swipe)) {
            actions.swipe(dx < 0 ? 1 : -1);
            return true;
        }
        if (upwards && (fling || -dy >= swipe)) {
            actions.swipeUp();
            return true;
        }
        return false;
    }
}
