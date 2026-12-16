package com.nexus.mobile.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import com.nexus.mobile.R;
import com.nexus.mobile.data.Prefs;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Sons d'interface « verre + cyber » : des bips doux à l'écho court, avec un grain
 * numérique (rafales de données, bégaiements, notes dégradées). Volume bas, durées
 * courtes. Les sons sont fabriqués à l'avance (res/raw, PCM 16 bits mono 44,1 kHz) par
 * le script decrit dans le README. Désactivables dans les réglages.
 */
public final class Sfx {

    // Les sons, dans l'ordre de RAW
    private static final int SELECT = 0;
    private static final int SEND = 1;
    private static final int SUCCESS = 2;
    private static final int FAILURE = 3;
    private static final int HOLD = 4;
    private static final int GRANTED = 5;
    private static final int READ_BUFFER = 8192;

    private static final int RATE = 44_100;

    /** Un son en cours, qu'on peut couper (le maintien du HACK). */
    public interface Playing {
        void stop();
    }

    private static final Playing NOTHING = () -> {
    };

    private static final int[] RAW = {R.raw.sfx_select, R.raw.sfx_send, R.raw.sfx_success, R.raw.sfx_failure, R.raw.sfx_hack_hold, R.raw.sfx_granted};
    private static final short[][] CACHE = new short[RAW.length][];

    private Sfx() {
    }

    /** Une case du menu choisie. */
    public static void select(Context context) {
        play(context, SELECT);
    }

    public static void send(Context context) {
        play(context, SEND);
    }

    public static void success(Context context) {
        play(context, SUCCESS);
    }

    public static void failure(Context context) {
        play(context, FAILURE);
    }

    /** Le bouton HACK maintenu : une montée de 0,5 s, coupée si on relâche avant. */
    public static Playing hold(Context context) {
        return play(context, HOLD);
    }

    public static void granted(Context context) {
        play(context, GRANTED);
    }

    private static short[] pcm(Context context, int which) {
        if (CACHE[which] != null) return CACHE[which];
        try (InputStream in = context.getResources().openRawResource(RAW[which])) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[READ_BUFFER];
            for (int n; (n = in.read(buffer)) > 0; ) bytes.write(buffer, 0, n);
            short[] samples = new short[bytes.size() / 2];
            ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
            CACHE[which] = samples;
        } catch (IOException | RuntimeException e) {
            CACHE[which] = new short[0];
        }
        return CACHE[which];
    }

    private static Playing play(Context context, int which) {
        if (!Prefs.sounds(context)) return NOTHING;
        short[] pcm = pcm(context, which);
        if (pcm.length == 0) return NOTHING;
        try {
            final AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.length * 2)
                    .build();
            track.write(pcm, 0, pcm.length);
            track.setNotificationMarkerPosition(pcm.length);
            final boolean[] released = {false};
            track.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
                @Override
                public void onMarkerReached(AudioTrack t) {
                    if (!released[0]) {
                        released[0] = true;
                        t.release();
                    }
                }

                @Override
                public void onPeriodicNotification(AudioTrack t) {
                }
            });
            track.play();
            return () -> {
                if (released[0]) return;
                released[0] = true;
                try {
                    track.stop();
                } catch (IllegalStateException ignored) {
                    // déjà terminé
                }
                track.release();
            };
        } catch (RuntimeException e) {
            // Pas de sortie audio disponible : l'interface reste muette, rien de grave
            return NOTHING;
        }
    }
}
