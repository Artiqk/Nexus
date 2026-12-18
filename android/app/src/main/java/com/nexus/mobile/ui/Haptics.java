package com.nexus.mobile.ui;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.View;

import com.nexus.mobile.data.Prefs;

/**
 * Vibrations qui accompagnent les sons (Sfx) : un tick au glissement entre commandes, une
 * montée pendant le maintien (HACK, commandes tenues), un double coup sec à l'échec et un
 * coup franc pour ACCESS GRANTED. Suivent le réglage Sons : coupés ensemble.
 */
public final class Haptics {

    /** Montée : 10 paliers de 50 ms, du léger au plein, comme le son du maintien (0,5 s). */
    private static final int RISE_STEPS = 10;
    private static final int RISE_STEP_MS = 50;
    private static final int RISE_FROM = 20;
    private static final int FULL = 255;
    /** Échec : deux coups de 30 ms séparés de 70 ms. */
    private static final long[] FAILURE_MS = {0, 30, 70, 30};
    private static final int[] FAILURE_AMP = {0, FULL, 0, FULL};
    /** Sans réglage d'intensité (vieux vibreurs) : un seul coup court. */
    private static final int PLAIN_MS = 40;

    private Haptics() {
    }

    /** Glissement vers la commande voisine : un tick léger, par la vue (pas de permission). */
    public static void tick(View view) {
        if (Prefs.sounds(view.getContext())) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    /** Pendant le maintien : la vibration monte ; stop() la coupe si on relâche avant la fin. */
    public static Sfx.Playing rise(Context context) {
        final Vibrator vibrator = vibrator(context);
        if (vibrator == null) return () -> {
        };
        if (vibrator.hasAmplitudeControl()) {
            long[] timings = new long[RISE_STEPS];
            int[] amps = new int[RISE_STEPS];
            for (int i = 0; i < RISE_STEPS; i++) {
                timings[i] = RISE_STEP_MS;
                amps[i] = RISE_FROM + (FULL - RISE_FROM) * i / (RISE_STEPS - 1);
            }
            vibrator.vibrate(VibrationEffect.createWaveform(timings, amps, -1));
        } else {
            vibrator.vibrate(VibrationEffect.createOneShot(PLAIN_MS, VibrationEffect.DEFAULT_AMPLITUDE));
        }
        // Ne coupe que la montée elle-même : une fois finie, cancel() couperait le coup
        // d'ACCESS GRANTED qui la suit.
        final long end = android.os.SystemClock.uptimeMillis() + (long) RISE_STEPS * RISE_STEP_MS;
        return () -> {
            if (android.os.SystemClock.uptimeMillis() < end) vibrator.cancel();
        };
    }

    public static void failure(Context context) {
        Vibrator vibrator = vibrator(context);
        if (vibrator == null) return;
        if (vibrator.hasAmplitudeControl()) vibrator.vibrate(VibrationEffect.createWaveform(FAILURE_MS, FAILURE_AMP, -1));
        else vibrator.vibrate(VibrationEffect.createWaveform(FAILURE_MS, -1));
    }

    public static void granted(Context context) {
        Vibrator vibrator = vibrator(context);
        if (vibrator == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK));
        else vibrator.vibrate(VibrationEffect.createOneShot(PLAIN_MS, VibrationEffect.DEFAULT_AMPLITUDE));
    }

    /** Le vibreur, ou null s'il n'y en a pas ou si le réglage Sons est coupé. */
    private static Vibrator vibrator(Context context) {
        if (!Prefs.sounds(context)) return null;
        Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        return vibrator != null && vibrator.hasVibrator() ? vibrator : null;
    }
}
