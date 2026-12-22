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
 * Sons d'interface « piratage » : tons très aigus et saturés, en deux rafales, avec un
 * grésillement numérique. Cinq sons, jamais empilés : le lancement d'une commande (deux
 * rafales qui descendent, puis un grésillement), la confirmation brève (résultat reçu), la
 * montée du maintien, l'échec et ACCESS GRANTED. Les taps dans le menu restent muets ;
 * sur l'Agent map, toucher un PC ou le serveur joue le lancement.
 * Fabriqués à l'avance (res/raw, PCM 16 bits mono 44,1 kHz) par
 * maquettes-sons/v20/gen_family_v20.js (dosage b) dans les fichiers du projet. Désactivables dans les
 * réglages, avec les vibrations (Haptics).
 */
public final class Sfx {

    // Les sons, dans l'ordre de RAW
    private static final int CONFIRM = 0;
    private static final int FAILURE = 1;
    private static final int HOLD = 2;
    private static final int GRANTED = 3;
    private static final int SELECT = 4;
    private static final int READ_BUFFER = 8192;

    private static final int RATE = 44_100;

    /** Un son en cours, qu'on peut couper (le maintien du HACK). */
    public interface Playing {
        void stop();
    }

    private static final Playing NOTHING = () -> {
    };

    private static final int[] RAW = {R.raw.sfx_confirm, R.raw.sfx_failure, R.raw.sfx_hack_hold, R.raw.sfx_granted, R.raw.sfx_select};
    private static final short[][] CACHE = new short[RAW.length][];

    private Sfx() {
    }

    /** Une case du menu choisie : muet, l'écran réagit déjà. */
    public static void select(Context context) {
    }

    /** Un PC ou le serveur touché sur l'Agent map : le son du lancement. */
    public static void target(Context context) {
        play(context, SELECT);
    }

    /** Commande envoyée : les deux rafales du lancement. */
    public static void send(Context context) {
        play(context, SELECT);
    }

    /** Page d'une commande : le lancement part au lever du doigt (ou à la fin du maintien). */
    public static void released(Context context) {
        play(context, SELECT);
    }

    /** Résultat reçu : la confirmation brève, une seule fois par action. */
    public static void success(Context context) {
        play(context, CONFIRM);
    }

    public static void failure(Context context) {
        play(context, FAILURE);
        Haptics.failure(context);
    }

    /** Le bouton HACK maintenu : une montée de 0,5 s, coupée si on relâche avant. */
    public static Playing hold(Context context) {
        final Playing sound = play(context, HOLD);
        final Playing buzz = Haptics.rise(context);
        return () -> {
            sound.stop();
            buzz.stop();
        };
    }

    public static void granted(Context context) {
        play(context, GRANTED);
        Haptics.granted(context);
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
