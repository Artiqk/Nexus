package com.nexus.mobile.ui;

import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.DiamondButton;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.TimerBar;
import com.nexus.mobile.widget.Waveform;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * EAVESDROP : écoute en direct le micro du PC. L'écran interroge la commande en continu ; chaque
 * extrait est joué tout de suite et alimente l'oscillogramme. Le bord cyan dit « ça tourne »,
 * le point rouge + LIVE est le témoin. Le losange REC écrit un clip dans Téléchargements\NEXUS
 * (il devient STOP pendant l'enregistrement). Le PC, lui, affiche son propre avis : rien n'est discret.
 */
public class EavesdropActivity extends NexusActivity {

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;

    private static final float LIVE_TOP_DP = 40;
    private static final float DOT_DP = 10;
    private static final float DOT_GAP_DP = 8;
    private static final float WAVE_SIZE_DP = 150;
    private static final long POLL_MS = 450;
    private static final int SAMPLE_RATE = 16_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::poll;

    private Agent agent;
    private HexBackdrop backdrop;
    private Waveform wave;
    private View dot;
    private DiamondButton rec;
    private TimerBar timerBar;

    private AudioTrack track;
    private int trackRate;
    private boolean visible;
    private boolean polling;
    private boolean recording;
    private long listenStart;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String id = getIntent().getStringExtra(EXTRA_ID);
        agent = id == null || !Session.open(this) ? null : Session.agent(id);
        if (agent == null) {
            startActivity(new Intent(this, BootActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }

        LinearLayout page = Ui.column(this);
        page.addView(Chrome.header(this, "Eavesdrop", agent.name.toUpperCase(Locale.ROOT) + " · LIVE"), Ui.fill());

        // La case centrale : le témoin LIVE en haut, l'oscillogramme au milieu. Un appui arrête l'écoute.
        FrameLayout center = new FrameLayout(this);
        center.setClickable(true);
        center.setOnClickListener(v -> stop());
        center.setContentDescription("Tap to stop listening");

        LinearLayout live = Ui.row(this);
        live.setGravity(Gravity.CENTER);
        dot = new View(this);
        dot.setBackgroundColor(Palette.ALERTE);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(Ui.dp(this, DOT_DP), Ui.dp(this, DOT_DP));
        dotParams.rightMargin = Ui.dp(this, DOT_GAP_DP);
        dotParams.gravity = Gravity.CENTER_VERTICAL;
        live.addView(dot, dotParams);
        live.addView(Ui.title(this, "LIVE", TextSize.LEAD, Palette.ALERTE_TEXTE), Ui.wrap());
        FrameLayout.LayoutParams liveParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        liveParams.topMargin = Ui.dp(this, LIVE_TOP_DP);
        center.addView(live, liveParams);

        wave = new Waveform(this);
        int waveSize = Ui.dp(this, WAVE_SIZE_DP);
        center.addView(wave, new FrameLayout.LayoutParams(waveSize, waveSize / 2, Gravity.CENTER));
        page.addView(center, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        backdrop = new HexBackdrop(this);
        backdrop.follow(page, center);
        backdrop.setDrain(1f); // bord cyan plein : l'écoute tourne
        setPage(page);

        // Le losange REC et la barre-minuteur sont posés par-dessus la page, calés sur l'hexagone
        // (comme ABORT de la minuterie) : sous la pointe de la case, puis la barre centrée dessous.
        rec = new DiamondButton(this, Ui.pixel(this));
        rec.set("REC", Palette.CRAIE);
        rec.setOnClickListener(v -> toggleRecord());
        root.addView(rec, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        timerBar = new TimerBar(this, Ui.text(this), Ui.mono(this), Ui.bold(this));
        int side = Ui.dp(this, LIVE_TOP_DP / 2);
        timerBar.setPadding(side, 0, side, 0);
        root.addView(timerBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        root.getViewTreeObserver().addOnPreDrawListener(() -> {
            place();
            return true;
        });
    }

    /** Cale le losange sous la pointe de l'hexagone, puis la barre-minuteur centrée sous lui. */
    private void place() {
        float x = backdrop.mainX();
        float y = backdrop.mainY();
        if (Float.isNaN(x) || rec.getWidth() == 0) return;
        rec.setTranslationX(x - rec.getWidth() / 2f);
        rec.setTranslationY(y + backdrop.radius());
        float above = y + backdrop.radius() + rec.getHeight();
        float below = root.getHeight();
        timerBar.setTranslationY((above + below) / 2f - timerBar.getHeight() / 2f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (agent == null || isFinishing()) return;
        visible = true;
        if (listenStart == 0) listenStart = SystemClock.elapsedRealtime();
        Sfx.send(this);
        if (!polling) poll();
    }

    @Override
    protected void onPause() {
        visible = false;
        handler.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        releaseTrack();
        super.onDestroy();
    }

    private void stop() {
        Sfx.select(this);
        finish();
    }

    private void toggleRecord() {
        recording = !recording;
        Sfx.select(this);
        rec.set(recording ? "STOP" : "REC", Palette.CRAIE);
        rec.setBusy(recording);
    }

    /** Un extrait, puis le suivant peu après : le PC garde le micro ouvert tant qu'on interroge. */
    private void poll() {
        if (!visible || polling) return;
        polling = true;
        JSONObject params = new JSONObject();
        if (recording) put(params, "save", "1");
        Runner.run(this, agent.id, CommandIds.EAVESDROP, params, (Command command, ApiException error) -> {
            polling = false;
            if (error != null && handleRevoked(error)) return;
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                play((JSONObject) command.result);
            } else {
                timerBar.live("EAVESDROP", "> " + Runner.why(command, error), elapsed());
            }
            if (visible) handler.postDelayed(tick, POLL_MS);
        });
    }

    private void play(JSONObject result) {
        int rate = result.optInt("sample_rate", SAMPLE_RATE);
        String data = result.optString("pcm", "");
        if (!data.isEmpty()) {
            byte[] pcm = Base64.decode(data, Base64.DEFAULT);
            AudioTrack out = trackFor(rate);
            if (out != null && pcm.length > 0) out.write(pcm, 0, pcm.length);
        }
        wave.push(result.optInt("level", 0));
        // Le point rouge bat à chaque extrait
        dot.setAlpha(1f);
        dot.animate().alpha(0.25f).setDuration(POLL_MS).start();

        String saved = result.isNull("saved") ? null : result.optString("saved", null);
        if (saved != null && !saved.isEmpty()) {
            Sfx.success(this);
            toast("Clip saved · " + saved);
        }
        if (recording) timerBar.live("RECORDING", "DEFAULT MIC · STOP SAVES THE CLIP", elapsed());
        else timerBar.live("LISTENING", "DEFAULT MIC · LOCAL", elapsed());
    }

    private long elapsed() {
        return listenStart == 0 ? 0 : SystemClock.elapsedRealtime() - listenStart;
    }

    /** La piste de lecture au bon débit ; recréée si le PC change de fréquence. */
    private AudioTrack trackFor(int rate) {
        if (track != null && trackRate == rate) return track;
        releaseTrack();
        int buffer = Math.max(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), rate * 2);
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(buffer)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
        trackRate = rate;
        track.play();
        return track;
    }

    private void releaseTrack() {
        if (track == null) return;
        try {
            track.pause();
            track.flush();
            track.stop();
        } catch (IllegalStateException ignored) {
            // Déjà arrêtée : rien à faire.
        }
        track.release();
        track = null;
    }

    private static void put(JSONObject json, String key, Object value) {
        try {
            json.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
