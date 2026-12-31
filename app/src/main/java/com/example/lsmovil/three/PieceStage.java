package com.example.lsmovil.three;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.Nullable;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.domain.Look;
import com.example.lsmovil.domain.Piece;
import com.google.android.filament.Scene;

/** One piece of the collection, turning slowly. The finger can turn it too. */
public class PieceStage extends Stage {
    private static final float RIM = 0.25f, PACE = 0.35f, ARRIVAL = 0.7f;
    private Statue statue;
    private PoseClip clip;
    private Piece piece = Piece.MISSING;
    private float age;
    private float[] rim = {0.3f, 0.4f, 0.6f};

    public PieceStage(Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        setTurnable(true);
        setMirror(LsmApp.from(c).settings().leftHanded());
        setPlace(LsmApp.from(c).settings().look().get(Look.Slot.PLACE));
    }

    public void show(PoseClip clip, Piece piece) {
        this.clip = clip;
        this.piece = piece;
        age = 0;
        if (statue != null) {
            statue.show(clip, piece);
            statue.setRim(rim, RIM);
        }
        turnTo(0, 0);
        refresh();
    }

    @Override
    protected void onCreate(Studio studio, Scene scene) {
        statue = new Statue(studio, scene);
        look(Statue.FRAME[0], Statue.FRAME[1], Statue.FRAME[2], Statue.FRAME[3], Statue.FRAME[4], true);
        if (clip != null) {
            statue.show(clip, piece);
        }
    }

    @Override
    protected void onPlace(Studio.Place place) {
        rim = place.fill;
        if (statue != null) {
            statue.setRim(rim, RIM);
        }
    }

    @Override
    protected void onFrame(float dt, double time, float[] camera) {
        if (time < 0) {
            statue.turn(0.35f, 0);
            return;
        }
        age += dt;
        // It arrives with a spin and then goes on slowly.
        float t = 1 - Vec.smooth(0, ARRIVAL, age);
        statue.turn(0.35f + (float) Math.sin(age * PACE) * 0.7f - t * 2.4f,
                (float) Math.sin(time * 1.3) * 0.012f + t * 0.10f);
    }

    @Override
    protected void onDestroy() {
        statue.destroy();
        statue = null;
    }
}
