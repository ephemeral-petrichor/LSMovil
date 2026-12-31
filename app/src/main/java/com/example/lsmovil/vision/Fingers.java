package com.example.lsmovil.vision;

/**
 * How each finger is held, measured from joint angles. Works the same for any
 * hand size, distance and rotation.
 */
public final class Fingers {
    /** Total bend in degrees at which a finger stops counting as straight. */
    private static final float STRAIGHT_BEND = 75f;

    /** 0 = straight, 1 = fully closed. For the thumb, 0 = away from the palm. */
    public final float[] curl = new float[5];

    public static Fingers of(HandFrame f) {
        Fingers out = new Fingers();
        for (Finger finger : Finger.values()) {
            if (finger != Finger.THUMB) {
                int b = finger.base;
                float bend = angle(f, b, b + 1, b + 1, b + 2) + angle(f, b + 1, b + 2, b + 2, b + 3);
                out.curl[finger.ordinal()] = clamp(bend / (2 * STRAIGHT_BEND));
            }
        }
        // The thumb barely bends when it folds, so what counts is how far the tip gets from the
        // base of the ring finger compared with the width of the palm.
        float palm = Math.max(f.dist(5, 17), 0.45f * f.dist(0, 9));
        float away = Math.min(f.dist(4, 13), f.dist(4, 9) * 1.15f) / Math.max(palm, 1e-3f);
        out.curl[0] = clamp((1.75f - away) / 1.0f);
        return out;
    }

    public boolean extended(Finger finger) {
        return curl[finger.ordinal()] < 0.5f;
    }

    /** Bit pattern, thumb first: 1 when the finger is extended. */
    public int pattern() {
        int p = 0;
        for (Finger finger : Finger.values()) {
            if (extended(finger)) {
                p |= 1 << finger.ordinal();
            }
        }
        return p;
    }

    /** Angle in degrees between the segments a-b and c-d. */
    static float angle(HandFrame f, int a, int b, int c, int d) {
        float ux = f.x(b) - f.x(a), uy = f.y(b) - f.y(a), uz = f.z(b) - f.z(a);
        float vx = f.x(d) - f.x(c), vy = f.y(d) - f.y(c), vz = f.z(d) - f.z(c);
        double dot = ux * vx + uy * vy + uz * vz;
        double len = Math.sqrt((ux * ux + uy * uy + uz * uz) * (double) (vx * vx + vy * vy + vz * vz));
        return len < 1e-9 ? 0 : (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot / len))));
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }
}
