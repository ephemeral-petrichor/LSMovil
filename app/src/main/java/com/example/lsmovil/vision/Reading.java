package com.example.lsmovil.vision;

/** What the models see right now. Classes are letters such as "A" or "Ñ", never "_". */
public final class Reading {
    public static final Reading NOTHING = new Reading(null, 0, null, 0, 0);

    public final String still;
    public final float stillConfidence;
    public final String motion;
    public final float motionConfidence;
    public final float speed;

    public Reading(String still, float stillConfidence, String motion, float motionConfidence,
                   float speed) {
        this.still = still;
        this.stillConfidence = stillConfidence;
        this.motion = motion;
        this.motionConfidence = motionConfidence;
        this.speed = speed;
    }
}
