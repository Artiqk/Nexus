package com.nexus.mobile.ui;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.TimerBar;
import com.nexus.mobile.widget.Timing;

/**
 * La barre-minuteur d'un écran qui se charge seul : rien avant 1 s, puis le mot, la légende et
 * le temps, jusqu'à stop().
 */
final class LoadBar {

    private final NexusActivity activity;
    private final TimerBar bar;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** GONE, ou INVISIBLE pour garder la place de la barre (sous un chargeur, qui ne doit pas sauter). */
    private final int hidden;
    private String word = "";
    private String legend = "";
    private long startedAt;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (activity.isDestroyed()) return;
            bar.set(word, legend, SystemClock.elapsedRealtime() - startedAt, -1);
            bar.setVisibility(View.VISIBLE);
            handler.postDelayed(this, Timing.CLOCK_TICK_MS);
        }
    };

    LoadBar(NexusActivity activity, boolean keepsRoom) {
        this.activity = activity;
        hidden = keepsRoom ? View.INVISIBLE : View.GONE;
        bar = new TimerBar(activity, Ui.text(activity), Ui.mono(activity), Ui.bold(activity));
        bar.setVisibility(hidden);
    }

    View view() {
        return bar;
    }

    /** La commande lue et sa cible : « SCANNING... », « SMAP · DESKTOP PC ». */
    void start(String cmdId, String target) {
        stop();
        Catalogue catalogue = Session.catalogue();
        Catalogue.Command def = catalogue == null ? null : catalogue.command(cmdId);
        word = Waiting.word(def, false);
        legend = def == null ? target : def.tag + " · " + target;
        startedAt = SystemClock.elapsedRealtime();
        bar.set(word, legend, 0, -1);
        handler.postDelayed(tick, Timing.COMMAND_LOADER_AFTER_MS);
    }

    void stop() {
        handler.removeCallbacks(tick);
        bar.setVisibility(hidden);
    }
}
