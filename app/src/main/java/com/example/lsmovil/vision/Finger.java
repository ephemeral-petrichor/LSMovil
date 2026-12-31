package com.example.lsmovil.vision;

/** Fingers in landmark order. */
public enum Finger {
    THUMB(1), INDEX(5), MIDDLE(9), RING(13), PINKY(17);

    /** Landmark at the base of the finger. The next three follow it up to the tip. */
    public final int base;

    Finger(int base) {
        this.base = base;
    }

    public int tip() {
        return base + 3;
    }
}
