package com.example.lsmovil.vision;

/** One concrete thing to correct. The screen turns it into words. */
public final class Hint {
    public enum Kind {
        NO_HAND, TOO_FAR, TOO_CLOSE, OUT_OF_FRAME,
        EXTEND, BEND, THUMB_OUT, THUMB_IN, SPREAD, JOIN,
        POINT_UP, POINT_DOWN, POINT_SIDE, MOVE, ALMOST,
        // Only for signs that are made with the body.
        SHOW_FACE, STEP_BACK, OTHER_HAND, HIGHER, LOWER, CLOSER, APART, PALM_OUT, PALM_IN
    }

    public final Kind kind;
    /** Only for EXTEND and BEND. */
    public final Finger finger;

    public Hint(Kind kind, Finger finger) {
        this.kind = kind;
        this.finger = finger;
    }

    static Hint of(Kind kind) {
        return new Hint(kind, null);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Hint && ((Hint) o).kind == kind && ((Hint) o).finger == finger;
    }

    @Override
    public int hashCode() {
        return kind.hashCode() * 31 + (finger == null ? 0 : finger.hashCode());
    }
}
