package com.example.lsmovil.vision;

import java.util.List;

/** Numbers 1 to 8 have unique finger patterns in LSM, so they need rules and not a model. */
public final class NumberRules {
    // Bit patterns of Fingers.pattern(): thumb = 1, index = 2, middle = 4, ring = 8, pinky = 16.
    private static final int[] PATTERN = {-1, 2, 6, 14, 30, 31, 1, 3, 7};

    private NumberRules() {
    }

    /** Number shown by a still hand, or 0. */
    public static int still(HandFrame f) {
        int p = Fingers.of(f).pattern();
        for (int n = 1; n < PATTERN.length; n++) {
            if (PATTERN[n] == p) {
                // In 6 the thumb points up. On its side it is the letter A.
                return n == 6 && !thumbUp(f) ? 0 : n;
            }
        }
        return 0;
    }

    private static boolean thumbUp(HandFrame f) {
        float dx = Math.abs(f.x(4) - f.x(2));
        return f.y(2) - f.y(4) > dx * 0.9f;
    }

    /** 9 goes from four straight fingers to a closed hand. */
    public static boolean nine(List<HandFrame> window) {
        boolean open = false;
        for (HandFrame f : window) {
            int up = straightFingers(f);
            if (up == 4 && f.y(12) < f.y(0)) {
                open = true;
            } else if (up == 0 && open) {
                return true;
            }
        }
        return false;
    }

    /**
     * 10 is an open hand that turns over. Seen by the camera, the palm triangle changes a lot
     * while the fingers stay straight. Closing the hand starts over, because that is a 9.
     */
    public static boolean ten(List<HandFrame> window) {
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (HandFrame f : window) {
            int up = straightFingers(f);
            if (up == 0) {
                min = Float.MAX_VALUE;
                max = -Float.MAX_VALUE;
            } else if (up == 4) {
                float side = palmSide(f);
                min = Math.min(min, side);
                max = Math.max(max, side);
                if (max - min > 0.45f) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int straightFingers(HandFrame f) {
        Fingers h = Fingers.of(f);
        int up = 0;
        for (int i = 1; i < 5; i++) {
            up += h.extended(Finger.values()[i]) ? 1 : 0;
        }
        return up;
    }

    /** Signed area of the palm triangle over the squared hand size. The sign tells its side. */
    static float palmSide(HandFrame f) {
        float ax = f.x(5) - f.x(0), ay = f.y(5) - f.y(0);
        float bx = f.x(17) - f.x(0), by = f.y(17) - f.y(0);
        float s = Math.max(f.dist(0, 9), 1e-3f);
        return (ax * by - ay * bx) / (s * s);
    }
}
