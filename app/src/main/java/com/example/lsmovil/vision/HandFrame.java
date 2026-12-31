package com.example.lsmovil.vision;

import com.example.lsmovil.catalog.PoseFrame;

/** Hand landmarks detected in one image, in pixels of the unmirrored image. */
public final class HandFrame {
    /** x, y, z of the 21 landmarks. y grows downwards and z shares the scale of x. */
    public final float[] points;
    public final boolean leftHand;
    public final int width;
    public final int height;
    public final long timeMs;

    public HandFrame(float[] points, boolean leftHand, int width, int height, long timeMs) {
        this.points = points;
        this.leftHand = leftHand;
        this.width = width;
        this.height = height;
        this.timeMs = timeMs;
    }

    /** The right hand of a recorded pose, as a large and centered camera hand. */
    public static HandFrame ofPose(PoseFrame pose) {
        float[] p = new float[VisionConfig.LANDMARKS * 3];
        for (int i = 0; i < p.length; i++) {
            p[i] = pose.right[i] * 300 + (i % 3 == 2 ? 0 : 500);
        }
        return new HandFrame(p, false, 1000, 1000, 0);
    }

    /** x as if the hand were a right hand, so both hands share models and rules. */
    public float x(int i) {
        return leftHand ? -points[i * 3] : points[i * 3];
    }

    public float y(int i) {
        return points[i * 3 + 1];
    }

    public float z(int i) {
        return points[i * 3 + 2];
    }

    public float dist(int a, int b) {
        float dx = x(a) - x(b), dy = y(a) - y(b), dz = z(a) - z(b);
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Largest 2D distance from the wrist: the size used to normalize. */
    public float reach() {
        float max = 0;
        for (int i = 1; i < VisionConfig.LANDMARKS; i++) {
            max = Math.max(max, (float) Math.hypot(x(i) - x(0), y(i) - y(0)));
        }
        return Math.max(max, 1e-3f);
    }
}
