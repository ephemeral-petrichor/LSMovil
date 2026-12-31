package com.example.lsmovil.three;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** The bones of the two hands: where they rest, and how they follow the 21 points of a pose. */
final class Skeleton {
    static final int BONES = 25;
    /** One more than the bones: the beginning of the forearm. */
    static final int MATRICES = BONES + 1;
    /** For every bone, the point of the tracker at its start, or -1 for the ones it does not see. */
    private static final int[] POINT = {0, 1, 2, 3, 4, -1, 5, 6, 7, 8, -1, 9, 10, 11, 12, -1, 13, 14, 15, 16, -1, 17, 18, 19, 20};
    private static final int[] FIRST = {1, 5, 10, 15, 20, 25};
    /** Bones may be a little longer or shorter than the ones of the model, but not absurd. */
    private static final float MIN_STRETCH = 0.55f, MAX_STRETCH = 1.55f;

    /** Bones at rest with the wrist at zero and the middle knuckle at distance 1. */
    private final float[][] rest = new float[2][BONES * 3];
    private final float[][] restPalm = new float[2][9];
    /** The line around which the joints of the thumb bend, at rest. */
    private final float[][] hinge = new float[2][3];

    Skeleton(byte[] data) {
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        for (float[] side : rest) {
            for (int i = 0; i < side.length; i++) {
                side[i] = b.getFloat();
            }
        }
        for (int s = 0; s < 2; s++) {
            palm(restPalm[s], rest[s], 0, 11, 6, 21);
            hinge(hinge[s], rest[s], restPalm[s]);
        }
    }

    /** The nail of the thumb looks away from the fingers, and the thumb bends to the other side. */
    private static void hinge(float[] out, float[] r, float[] palm) {
        float[] back = {palm[6], palm[7], palm[8]}, d = new float[3], up = new float[3], away = new float[3], curl = new float[3];
        Vec.sub(curl, r, 14, 11);
        if (Vec.dot(curl, back) > 0) {
            Vec.scale(back, -1);
        }
        Vec.sub(d, r, 3, 2);
        Vec.normalize(d);
        across(up, back, d);
        Vec.cross(away, d, up);
        float side = away[0] * palm[0] + away[1] * palm[1] + away[2] * palm[2] < 0 ? 0.96f : -0.96f;
        for (int i = 0; i < 3; i++) {
            up[i] = -(away[i] * side + up[i] * 0.28f);
        }
        Vec.cross(out, d, up);
        Vec.normalize(out);
    }

    /** The part of v that is square to d, with length 1. Returns the length it had. */
    private static float across(float[] out, float[] v, float[] d) {
        float along = Vec.dot(v, d);
        for (int i = 0; i < 3; i++) {
            out[i] = v[i] - d[i] * along;
        }
        return Vec.normalize(out);
    }

    /**
     * The base of a thumb also turns around itself, or its joints would bend sideways when it
     * crosses the palm. How much is seen in the plane where the thumb is bent.
     *
     * @param d where the first bone goes
     */
    private static void twist(float[] turn, float[] hinge, float[] p, float[] d) {
        float[] a = new float[3], b = new float[3], n = new float[3], m = new float[3], h = new float[3];
        Vec.sub(a, p, 3, 2);
        Vec.sub(b, p, 4, 3);
        Vec.normalize(a);
        Vec.normalize(b);
        Vec.cross(n, d, a);
        Vec.cross(m, a, b);
        for (int i = 0; i < 3; i++) {
            n[i] += m[i];
        }
        float bent = across(n, n, d);
        Vec.apply3(h, turn, hinge);
        across(h, h, d);
        float same = Vec.dot(n, h);
        Vec.cross(m, h, n);
        // A thumb that is almost straight says nothing about it.
        float angle = (float) Math.atan2(Vec.dot(m, d), same) * Vec.smooth(0.25f, 0.7f, bent) * Vec.smooth(0, 0.5f, same);
        angle = Math.max(-0.7f, Math.min(0.7f, angle));
        float[] r = new float[9];
        Vec.around(r, d, angle);
        Vec.mul3(turn, r, turn);
    }

    /** A frame that turns with the palm: toward the knuckles, across them, and out of the hand. */
    static void palm(float[] out, float[] p, int wrist, int middle, int index, int pinky) {
        float[] ahead = new float[3], across = new float[3], normal = new float[3];
        Vec.sub(ahead, p, middle, wrist);
        Vec.normalize(ahead);
        Vec.sub(across, p, pinky, index);
        Vec.cross(normal, ahead, across);
        Vec.normalize(normal);
        Vec.cross(across, normal, ahead);
        System.arraycopy(ahead, 0, out, 0, 3);
        System.arraycopy(across, 0, out, 3, 3);
        System.arraycopy(normal, 0, out, 6, 3);
    }

    /** Relaxed hand beside the body, as 21 points. */
    void hanging(float[] out, int at, boolean right, float x, float y, float z) {
        float[] r = rest[right ? 0 : 1];
        for (int b = 0; b < BONES; b++) {
            int k = POINT[b];
            if (k >= 0) {
                // The model rests with the thumb backwards, so it turns half way around.
                out[at + k * 3] = x - r[b * 3] * Pose.KNUCKLE;
                out[at + k * 3 + 1] = y + r[b * 3 + 1] * Pose.KNUCKLE;
                out[at + k * 3 + 2] = z - r[b * 3 + 2] * Pose.KNUCKLE;
            }
        }
    }

    /** Open hand in the air, turned around the forearm. */
    void raised(float[] out, int at, boolean right, float x, float y, float z, float turn) {
        float[] r = rest[right ? 0 : 1], m = new float[9], back = new float[9], v = new float[3];
        transpose(back, restPalm[right ? 0 : 1]);
        // Fingers up and palm forward, whatever way the model rests.
        float n = (float) Math.sin(turn), c = (float) Math.cos(turn), s = right ? 1 : -1;
        float[] goal = {0, 1, 0, s * c, 0, -s * n, 0, 0, 0};
        float[] ahead = {goal[0], goal[1], goal[2]}, across = {goal[3], goal[4], goal[5]}, normal = new float[3];
        Vec.cross(normal, ahead, across);
        System.arraycopy(normal, 0, goal, 6, 3);
        Vec.mul3(m, goal, back);
        for (int b = 0; b < BONES; b++) {
            if (POINT[b] >= 0) {
                System.arraycopy(r, b * 3, v, 0, 3);
                Vec.apply3(v, m, v);
                out[at + POINT[b] * 3] = x + v[0] * Pose.KNUCKLE;
                out[at + POINT[b] * 3 + 1] = y + v[1] * Pose.KNUCKLE;
                out[at + POINT[b] * 3 + 2] = z + v[2] * Pose.KNUCKLE;
            }
        }
    }

    /**
     * Turns 21 points into the matrices of the bones. Every bone starts from the turn of the one
     * before it and takes the shortest way to its own direction, so only the thumb twists.
     */
    void solve(float[] out, float[] pose, int at, int elbow, boolean right) {
        float[] r = rest[right ? 0 : 1];
        float[] p = new float[63];
        System.arraycopy(pose, at, p, 0, 63);
        float[] now = new float[9], back = new float[9], wrist = new float[9];
        palm(now, p, 0, 9, 5, 17);
        transpose(back, restPalm[right ? 0 : 1]);
        Vec.mul3(wrist, now, back);
        float size = Pose.KNUCKLE;

        // Where each bone starts.
        float[] start = new float[BONES * 3];
        float[] v = new float[3];
        for (int b = 0; b < BONES; b++) {
            int k = POINT[b];
            if (k >= 0) {
                System.arraycopy(p, k * 3, start, b * 3, 3);
            } else {
                System.arraycopy(r, b * 3, v, 0, 3);
                Vec.apply3(v, wrist, v);
                for (int i = 0; i < 3; i++) {
                    start[b * 3 + i] = p[i] + v[i] * size;
                }
            }
        }
        write(out, 0, 0, wrist, size, size, new float[]{0, 1, 0}, r, start);
        float[] turn = new float[9], swing = new float[9], d0 = new float[3], d1 = new float[3], d = new float[3];
        // The forearm starts at the wrist and points to the elbow.
        for (int i = 0; i < 3; i++) {
            d[i] = -now[i];
            d1[i] = pose[elbow + i] - p[i];
        }
        Vec.normalize(d1);
        Vec.between(swing, d, d1);
        Vec.mul3(swing, swing, wrist);
        write(out, 0, BONES, swing, size, size, d0, r, start);
        for (int f = 0; f < 5; f++) {
            System.arraycopy(wrist, 0, turn, 0, 9);
            // The tracker sees the end of the finger, but this bone ends a little before it.
            int last = FIRST[f + 1] - 1;
            Vec.sub(d0, r, last, last - 1);
            Vec.sub(d1, start, last, last - 1);
            float length = Vec.normalize(d0) * size;
            Vec.normalize(d1);
            for (int i = 0; i < 3; i++) {
                start[last * 3 + i] = start[last * 3 - 3 + i] + d1[i] * length;
            }
            for (int b = FIRST[f]; b < FIRST[f + 1]; b++) {
                boolean tip = b == FIRST[f + 1] - 1;
                int from = tip ? b - 1 : b;
                Vec.sub(d0, r, from + 1, from);
                Vec.sub(d1, start, from + 1, from);
                float l0 = Vec.normalize(d0), l1 = Vec.normalize(d1);
                if (!tip) {
                    Vec.apply3(d, turn, d0);
                    Vec.between(swing, d, d1);
                    Vec.mul3(turn, swing, turn);
                    if (b == 1) {
                        twist(turn, hinge[right ? 0 : 1], p, d1);
                    }
                }
                float along = Math.max(MIN_STRETCH, Math.min(MAX_STRETCH, l1 / (l0 * size))) * size;
                write(out, b, b, turn, size, along, d0, r, start);
            }
        }
    }

    /** Matrix that takes the bone from its rest to the pose, longer or shorter along itself. */
    private static void write(float[] out, int bone, int to, float[] turn, float size, float along, float[] axis, float[] rest,
                              float[] start) {
        float[] s = new float[9];
        for (int c = 0; c < 3; c++) {
            for (int k = 0; k < 3; k++) {
                s[c * 3 + k] = (c == k ? size : 0) + (along - size) * axis[c] * axis[k];
            }
        }
        Vec.mul3(s, turn, s);
        float[] t = {rest[bone * 3], rest[bone * 3 + 1], rest[bone * 3 + 2]};
        Vec.apply3(t, s, t);
        Vec.put(out, to * 16, s, start[bone * 3] - t[0], start[bone * 3 + 1] - t[1], start[bone * 3 + 2] - t[2]);
    }

    static void transpose(float[] out, float[] m) {
        for (int c = 0; c < 3; c++) {
            for (int k = 0; k < 3; k++) {
                out[c * 3 + k] = m[k * 3 + c];
            }
        }
    }
}
