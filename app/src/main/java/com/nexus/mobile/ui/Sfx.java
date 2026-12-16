package com.nexus.mobile.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import com.nexus.mobile.data.Prefs;

/**
 * Sons d'interface, minimalistes : des bips carrés très courts, fabriqués au démarrage
 * (aucun fichier audio). Envoi : deux bips montants. Succès : trois notes qui montent.
 * Échec : deux notes graves qui descendent. Désactivables dans les réglages.
 */
public final class Sfx {

    private static final int RATE = 22_050;
    private static final float VOLUME = 0.22f;

    private static short[] send;
    private static short[] success;
    private static short[] failure;

    private Sfx() {
    }

    public static void send(Context context) {
        if (send == null) send = notes(new float[]{988, 1480}, 34, 14, false);
        play(context, send);
    }

    public static void success(Context context) {
        if (success == null) success = notes(new float[]{784, 1175, 1568}, 42, 10, false);
        play(context, success);
    }

    public static void failure(Context context) {
        if (failure == null) failure = notes(new float[]{311, 208}, 90, 22, true);
        play(context, failure);
    }

    /** Une suite de notes carrées, avec une attaque et une chute brèves pour éviter les clics. */
    private static short[] notes(float[] frequencies, int noteMs, int gapMs, boolean rough) {
        int note = RATE * noteMs / 1000;
        int gap = RATE * gapMs / 1000;
        short[] pcm = new short[frequencies.length * (note + gap)];
        int at = 0;
        for (float frequency : frequencies) {
            for (int i = 0; i < note; i++) {
                double phase = (i * frequency / RATE) % 1.0;
                double wave = phase < 0.5 ? 1 : -1;
                // Échec : un léger grésillement d'une octave en dessous, plus « système en panne »
                if (rough) wave = 0.7 * wave + 0.3 * (((i * frequency / 2 / RATE) % 1.0) < 0.5 ? 1 : -1);
                double envelope = Math.min(1, Math.min(i / (RATE * 0.003), (note - i) / (RATE * 0.012)));
                pcm[at + i] = (short) (wave * envelope * VOLUME * Short.MAX_VALUE);
            }
            at += note + gap;
        }
        return pcm;
    }

    private static void play(Context context, short[] pcm) {
        if (!Prefs.sounds(context)) return;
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
            track.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
                @Override
                public void onMarkerReached(AudioTrack t) {
                    t.release();
                }

                @Override
                public void onPeriodicNotification(AudioTrack t) {
                }
            });
            track.play();
        } catch (RuntimeException e) {
            // Pas de sortie audio disponible : l'interface reste muette, rien de grave
        }
    }
}
