package com.example.lsmovil.catalog;

/** One frame of a sign: hands as 21 xyz points and, fifteen upper body points. */
public final class PoseFrame {
    public static final int NOSE = 0, SHOULDER_L = 1, SHOULDER_R = 2, ELBOW_L = 3, ELBOW_R = 4,
            WRIST_L = 5, WRIST_R = 6, HIP_L = 7, HIP_R = 8, EYE_L = 9, EYE_R = 10, EAR_L = 11, EAR_R = 12,
            MOUTH_L = 13, MOUTH_R = 14;
    public static final int BODY_POINTS = 15;

    /** Null when that hand is not visible. */
    public final float[] right;
    public final float[] left;
    /** xyz points, or null when only a hand was recorded. */
    public final float[] body;

    public PoseFrame(float[] right, float[] left, float[] body) {
        this.right = right;
        this.left = left;
        this.body = body;
    }

    public static PoseFrame lerp(PoseFrame a, PoseFrame b, float t) {
        return new PoseFrame(mix(a.right, b.right, t), mix(a.left, b.left, t), mix(a.body, b.body, t));
    }

    private static float[] mix(float[] a, float[] b, float t) {
        if (a == null || b == null) {
            return t < 0.5f ? a : b;
        }
        float[] out = new float[a.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = a[i] + (b[i] - a[i]) * t;
        }
        return out;
    }
}
