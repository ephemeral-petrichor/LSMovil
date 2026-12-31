package com.example.lsmovil.three;

import com.example.lsmovil.catalog.PoseClip;

/** Where the ten fingertips are during a whole sign. */
final class Tips {
    static final int COUNT = 10;
    private static final int[] POINT = {4, 8, 12, 16, 20};
    /** How much of the past a trail shows. */
    static final float SECONDS = 0.55f;
    /** From this part of its whole length a finger counts as stretched, if it is almost as stretched as the most open one. */
    private static final float STRETCHED = 0.64f, ALMOST = 0.82f;
    /** The thumb is measured against the palm. An index that is a claw always works with the thumb. */
    private static final float THUMB_OUT = 0.80f, CLAW = 0.87f;
    private static final int MIDDLE = 2;

    private final float[][] at;
    private final float fps, end;
    private final boolean bothHands;
    private final boolean[] main = new boolean[COUNT];

    Tips(PoseClip clip, Skeleton bones) {
        fps = clip.fps;
        end = clip.durationSeconds();
        bothHands = clip.secondHand;
        at = new float[clip.frames.length][];
        float[] reach = new float[COUNT];
        for (int i = 0; i < at.length; i++) {
            Pose pose = Pose.of(clip, i / fps, bones);
            at[i] = of(pose);
            for (int t = 0; t < COUNT; t++) {
                reach[t] += reach(pose.p, t < 5 ? Pose.RIGHT : Pose.LEFT, t % 5) / at.length;
            }
        }
        choose(reach);
    }

    /** How stretched a finger is, from 0 to 1. For the thumb, how far it is from the middle of the hand. */
    private static float reach(float[] p, int hand, int finger) {
        if (finger == 0) {
            return apart(p, hand, 4, 9) / apart(p, hand, 0, 9);
        }
        int k = 1 + finger * 4;
        return apart(p, hand, k, k + 3) / (apart(p, hand, k, k + 1) + apart(p, hand, k + 1, k + 2) + apart(p, hand, k + 2, k + 3));
    }

    private static float apart(float[] p, int hand, int a, int b) {
        float x = p[hand + a * 3] - p[hand + b * 3], y = p[hand + a * 3 + 1] - p[hand + b * 3 + 1],
                z = p[hand + a * 3 + 2] - p[hand + b * 3 + 2];
        return (float) Math.sqrt(x * x + y * y + z * z) + 1e-6f;
    }

    /**
     * The fingers that make the shape of the sign are the ones that stick out of the hand. When all
     * of them are open, or all closed, the hand moves as one and its middle finger speaks for it.
     */
    private void choose(float[] reach) {
        for (int hand = 0; hand < COUNT; hand += 5) {
            float most = 0;
            for (int f = 1; f < 5; f++) {
                most = Math.max(most, reach[hand + f]);
            }
            float from = Math.max(STRETCHED, most * ALMOST);
            int open = 0;
            for (int f = 1; f < 5; f++) {
                main[hand + f] = reach[hand + f] >= from;
                open += main[hand + f] ? 1 : 0;
            }
            main[hand] = reach[hand] > THUMB_OUT || main[hand + 1] && reach[hand + 1] < CLAW;
            if (open > 3 || open == 0 && !main[hand]) {
                for (int f = 0; f < 5; f++) {
                    main[hand + f] = f == MIDDLE;
                }
            }
        }
    }

    /** Whether the finger is one of those that make the shape of the sign. */
    boolean isMain(int tip) {
        return main[tip];
    }

    static float[] of(Pose pose) {
        float[] out = new float[COUNT * 3];
        for (int i = 0; i < COUNT; i++) {
            System.arraycopy(pose.p, (i < 5 ? Pose.RIGHT : Pose.LEFT) + POINT[i % 5] * 3, out, i * 3, 3);
        }
        return out;
    }

    /**
     * The way of one fingertip, from now to the past. Before the sign there is nothing, so the
     * trail grows at the beginning and catches up with the hand at the end.
     *
     * @param seconds time inside the sign, which can go on after its end
     * @param out     points one after the other
     * @return length of the way
     */
    float past(int tip, float seconds, float[] out) {
        int n = out.length / 3;
        float length = 0;
        for (int i = 0; i < n; i++) {
            float t = Math.max(0, Math.min(end, seconds - SECONDS * i / (n - 1)));
            place(tip, t, out, i * 3);
            if (i > 0) {
                float x = out[i * 3] - out[i * 3 - 3], y = out[i * 3 + 1] - out[i * 3 - 2], z = out[i * 3 + 2] - out[i * 3 - 1];
                length += (float) Math.sqrt(x * x + y * y + z * z);
            }
        }
        return tip >= 5 && !bothHands ? 0 : length;
    }

    /** A curve through the frames, because straight pieces would show corners. */
    private void place(int tip, float seconds, float[] out, int to) {
        float f = Math.min(seconds * fps, at.length - 1);
        int b = Math.min((int) f, at.length - 1), c = Math.min(b + 1, at.length - 1);
        int a = Math.max(0, b - 1), d = Math.min(c + 1, at.length - 1);
        float t = f - b;
        for (int k = 0; k < 3; k++) {
            float p0 = at[a][tip * 3 + k], p1 = at[b][tip * 3 + k], p2 = at[c][tip * 3 + k], p3 = at[d][tip * 3 + k];
            out[to + k] = 0.5f * (2 * p1 + (p2 - p0) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t
                    + (3 * p1 - p0 - 3 * p2 + p3) * t * t * t);
        }
    }
}
