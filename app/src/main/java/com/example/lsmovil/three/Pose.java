package com.example.lsmovil.three;

import com.example.lsmovil.catalog.Face;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.PoseFrame;

import java.util.Arrays;

import static com.example.lsmovil.catalog.PoseFrame.*;

/**
 * The signer at one instant, in the space of the stage: x to the right, y up and z toward the
 * viewer. The shoulders are 1 apart. Two poses can be blended, whatever sign they come from.
 */
final class Pose {
    static final int RIGHT = 0, LEFT = 63, ELBOW_R = 126, ELBOW_L = 129, EYES = 132, TURN = 135, BODY = 138, FACE = 141;
    private static final int SIZE = FACE + Face.Mark.values().length;
    /** Length from the wrist to the middle knuckle. */
    static final float KNUCKLE = 0.31f;
    /** Where the eyes are when nothing says otherwise. */
    static final float EYE_Y = 0.713f, EYE_Z = 0.34f;
    /** Smile of somebody who waits for the learner. */
    private static final float KIND = 0.28f;
    private static final float[] SHOULDER = {0.460f, 0.015f, -0.025f};

    /** Both hands as 21 points, elbows, middle of the eyes, turn of the head, middle of the shoulders and face. */
    final float[] p = new float[SIZE];

    /** Standing with the arms down. */
    static Pose rest(Skeleton bones) {
        return rest(bones, KIND);
    }

    /** @param smile from 0 to 1 */
    static Pose rest(Skeleton bones, float smile) {
        Pose o = new Pose();
        o.hang(bones, true);
        o.hang(bones, false);
        o.p[EYES + 1] = EYE_Y;
        o.p[EYES + 2] = EYE_Z;
        o.p[FACE + Face.Mark.SMILE.ordinal()] = smile;
        return o;
    }

    private void hang(Skeleton bones, boolean right) {
        float s = right ? -1 : 1;
        float x = s * 0.60f, y = -1.36f, z = 0.10f;
        int at = right ? RIGHT : LEFT, elbow = right ? ELBOW_R : ELBOW_L;
        bones.hanging(p, at, right, x, y, z);
        p[elbow] = s * 0.64f;
        p[elbow + 1] = -0.76f;
        p[elbow + 2] = -0.10f;
    }

    static Pose of(PoseClip clip, float seconds, Skeleton bones) {
        PoseFrame f = clip.at(seconds);
        // In LSM the face speaks: a smile that is not in the sign would say something else.
        Pose o = rest(bones, 0);
        o.show(clip.face, 1);
        o.body(f);
        return o;
    }

    /** Puts on an expression, whole or in part. */
    void show(Face face, float amount) {
        for (Face.Mark m : Face.Mark.values()) {
            p[FACE + m.ordinal()] = face.of(m) * amount;
        }
    }

    float face(Face.Mark m) {
        return p[FACE + m.ordinal()];
    }

    /** How Deaf people applaud: open hands in the air, turning at the wrists. */
    static Pose applause(Skeleton bones, float seconds) {
        Pose o = rest(bones, 1);
        for (int side = 0; side < 2; side++) {
            float s = side == 0 ? -1 : 1;
            int at = side == 0 ? RIGHT : LEFT, elbow = side == 0 ? ELBOW_R : ELBOW_L;
            float x = s * 0.72f, y = 0.42f + 0.02f * (float) Math.sin(seconds * 9 + side), z = 0.42f;
            bones.raised(o.p, at, side == 0, x, y, z, s * 0.75f * (float) Math.sin(seconds * 11));
            o.p[elbow] = s * 0.78f;
            o.p[elbow + 1] = -0.42f;
            o.p[elbow + 2] = 0.12f;
        }
        return o;
    }

    /** Arms and hands were solved for this body in ml/body_fit.py, so they are used as they are. */
    private void body(PoseFrame f) {
        float[] b = f.body;
        p[BODY] = (b[SHOULDER_L * 3] + b[SHOULDER_R * 3]) / 2 * 0.8f;
        p[BODY + 1] = -(b[SHOULDER_L * 3 + 1] + b[SHOULDER_R * 3 + 1]) / 2 * 0.8f;
        p[BODY + 2] = (float) Math.atan2(b[SHOULDER_R * 3 + 1] - b[SHOULDER_L * 3 + 1],
                b[SHOULDER_L * 3] - b[SHOULDER_R * 3]) * 0.7f;

        p[EYES] = (b[EYE_L * 3] + b[EYE_R * 3]) / 2;
        p[EYES + 1] = -(b[EYE_L * 3 + 1] + b[EYE_R * 3 + 1]) / 2;
        float ears = (b[EAR_L * 3] + b[EAR_R * 3]) / 2, earsY = (b[EAR_L * 3 + 1] + b[EAR_R * 3 + 1]) / 2;
        p[TURN] = clamp((b[NOSE * 3] - ears) / 0.32f, 0.6f) * 0.9f;
        p[TURN + 1] = clamp((b[NOSE * 3 + 1] - earsY - 0.053f) / 0.32f, 0.4f);
        p[TURN + 2] = (float) Math.atan2(b[EYE_R * 3 + 1] - b[EYE_L * 3 + 1], b[EYE_L * 3] - b[EYE_R * 3]);

        arm(f.right, b, ELBOW_R, RIGHT, PoseFrame.ELBOW_R, WRIST_R);
        arm(f.left, b, ELBOW_L, LEFT, PoseFrame.ELBOW_L, WRIST_L);
    }

    private void arm(float[] hand, float[] b, int elbow, int at, int elbowIn, int wristIn) {
        p[elbow] = b[elbowIn * 3];
        p[elbow + 1] = -b[elbowIn * 3 + 1];
        p[elbow + 2] = -b[elbowIn * 3 + 2];
        if (hand == null) {
            // The resting hand travels with the wrist.
            float dx = b[wristIn * 3] - p[at], dy = -b[wristIn * 3 + 1] - p[at + 1];
            float dz = -b[wristIn * 3 + 2] - p[at + 2];
            for (int i = 0; i < 63; i += 3) {
                p[at + i] += dx;
                p[at + i + 1] += dy;
                p[at + i + 2] += dz;
            }
            return;
        }
        for (int i = 0; i < 63; i += 3) {
            p[at + i] = hand[i];
            p[at + i + 1] = -hand[i + 1];
            p[at + i + 2] = -hand[i + 2];
        }
    }

    // Blending

    /** What is between two poses. Hands turn at the wrist: in a straight line they would shrink on the way. */
    void blend(Pose from, float t) {
        hand(from, t, RIGHT);
        hand(from, t, LEFT);
        for (int i = ELBOW_R; i < SIZE; i++) {
            p[i] = from.p[i] + (p[i] - from.p[i]) * t;
        }
    }

    private void hand(Pose from, float t, int at) {
        float[] a = new float[63], b = new float[63];
        System.arraycopy(from.p, at, a, 0, 63);
        System.arraycopy(p, at, b, 0, 63);
        float[] turnA = new float[9], turnB = new float[9], turn = new float[9], u = new float[3], v = new float[3];
        Skeleton.palm(turnA, a, 0, 9, 5, 17);
        Skeleton.palm(turnB, b, 0, 9, 5, 17);
        Vec.turn(turn, turnA, turnB, t);
        Skeleton.transpose(turnA, turnA.clone());
        Skeleton.transpose(turnB, turnB.clone());
        for (int i = 0; i < 63; i += 3) {
            for (int k = 0; k < 3; k++) {
                u[k] = a[i + k] - a[k];
                v[k] = b[i + k] - b[k];
            }
            // The shape of the hand, as seen from its own palm.
            Vec.apply3(u, turnA, u);
            Vec.apply3(v, turnB, v);
            for (int k = 0; k < 3; k++) {
                u[k] += (v[k] - u[k]) * t;
            }
            Vec.apply3(u, turn, u);
            for (int k = 0; k < 3; k++) {
                p[at + i + k] = a[k] + (b[k] - a[k]) * t + u[k];
            }
        }
    }

    Pose copy() {
        Pose o = new Pose();
        System.arraycopy(p, 0, o.p, 0, SIZE);
        return o;
    }

    @Override
    public String toString() {
        return Arrays.toString(p);
    }

    private static float clamp(float x, float m) {
        return Math.max(-m, Math.min(m, x));
    }

    static float[] shoulder(boolean right, float[] p) {
        float s = right ? -1 : 1, c = (float) Math.cos(p[BODY + 2]), n = (float) Math.sin(p[BODY + 2]);
        float x = s * SHOULDER[0], y = SHOULDER[1];
        return new float[]{p[BODY] + x * c - y * n, p[BODY + 1] + x * n + y * c, SHOULDER[2]};
    }
}
