package com.example.lsmovil.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;

/**
 * Short sounds that go with what is already seen and felt. Nothing in the app depends on hearing
 * them, and they stay quiet when the phone is silent.
 */
public final class Sounds {
    public enum Effect {
        RIGHT(R.raw.sonido_bien), WRONG(R.raw.sonido_mal), DONE(R.raw.sonido_final), PRIZE(R.raw.sonido_premio);

        final int file;

        Effect(int file) {
            this.file = file;
        }
    }

    private static SoundPool pool;
    private static final int[] IDS = new int[Effect.values().length];

    private Sounds() {
    }

    /** Loads the files, so that the first sound is on time. */
    public static void prepare(Context c) {
        if (pool != null) {
            return;
        }
        pool = new SoundPool.Builder().setMaxStreams(3).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        for (Effect e : Effect.values()) {
            IDS[e.ordinal()] = pool.load(c.getApplicationContext(), e.file, 1);
        }
    }

    public static void play(Context c, Effect e) {
        AudioManager audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (!LsmApp.from(c).settings().sounds() || audio.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) {
            return;
        }
        prepare(c);
        pool.play(IDS[e.ordinal()], 0.6f, 0.6f, 1, 0, 1f);
    }
}
