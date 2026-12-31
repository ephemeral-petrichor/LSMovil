package com.example.lsmovil.three;

import com.google.android.filament.Camera;
import com.google.android.filament.View;

/** Places a camera so that a rectangle of the world fills the picture. */
final class Lens {
    private static final double FOV = 24, FARTHEST = 5.2;
    /** How far from the middle of the picture a hand may be. */
    private static final float INSIDE = 0.455f;

    /** What is framed: middle of the picture, half its width and half its height. */
    final float[] frame = {0, 0.2f, 0, 0.8f, 1.1f};
    float yaw, pitch;
    boolean mirror;
    /** From 0, somebody who watches, to 1, the eyes of the signer. */
    float inside;
    int left, top, right, bottom;

    final float[] eye = new float[3];
    /** Axes of the picture in the world. */
    final float[] across = new float[3], up = new float[3];
    private final float[] ahead = new float[3];
    private double tan;
    private float w = 1, h = 1;

    void aim(int width, int height) {
        w = Math.max(1, width);
        h = Math.max(1, height);
        float innerW = Math.max(1, w - left - right), innerH = Math.max(1, h - top - bottom);
        // Half of the whole picture, so that the subject fits inside the padding.
        float half = Math.max(frame[4] * h / innerH, frame[3] * w / innerW * h / w);
        // On tall screens the lens opens, because the camera cannot go through the backdrop.
        double distance = Math.min(FARTHEST, half / Math.tan(Math.toRadians(FOV / 2)));
        // From behind, the camera goes into the place of the head instead of looking through it.
        double own = Math.min(distance, Math.max(0.80, half / Math.tan(Math.toRadians(37))));
        distance += (own - distance) * inside;
        tan = half / distance;
        double sa = Math.sin(yaw), ca = Math.cos(yaw), sb = Math.sin(pitch), cb = Math.cos(pitch);
        ahead[0] = (float) (-sa * cb);
        ahead[1] = (float) -sb;
        ahead[2] = (float) (-ca * cb);
        for (int i = 0; i < 3; i++) {
            eye[i] = frame[i] - ahead[i] * (float) distance;
        }
        across[0] = (float) ca;
        across[1] = 0;
        across[2] = (float) -sa;
        Vec.cross(up, across, ahead);
    }

    void apply(Camera camera, View view) {
        camera.lookAt(eye[0], eye[1], eye[2], frame[0], frame[1], frame[2], 0, 1, 0);
        camera.setProjection(Math.toDegrees(2 * Math.atan(tan)), w / h, 0.1, 40, Camera.Fov.VERTICAL);
        camera.setScaling(mirror ? -1 : 1, 1);
        // Filament counts the shift in whole pictures, and the picture is 2 wide in its own space.
        camera.setShift((left - right) / w / 2, (bottom - top) / h / 2);
        view.setFrontFaceWindingInverted(mirror);
    }

    /** Place of a point in the picture, from 0 to 1 in both directions, with y down. */
    void project(float x, float y, float z, float[] out, int at) {
        float dx = x - eye[0], dy = y - eye[1], dz = z - eye[2];
        double depth = dx * ahead[0] + dy * ahead[1] + dz * ahead[2];
        double px = (dx * across[0] + dy * across[1] + dz * across[2]) / (depth * tan * w / h);
        double py = (dx * up[0] + dy * up[1] + dz * up[2]) / (depth * tan);
        out[at] = (float) (((mirror ? -px : px) + (left - right) / w) * 0.5 + 0.5);
        out[at + 1] = (float) (0.5 - (py + (bottom - top) / h) * 0.5);
    }

    /** Opens the picture until both hands are inside it, because what is near the camera looks larger. */
    void hold(com.example.lsmovil.catalog.PoseClip clip, int first, int last, Skeleton bones, int width, int height) {
        float[] at = new float[2];
        for (int turn = 0; turn < 3; turn++) {
            aim(width, height);
            float most = 0;
            for (int i = first; i <= last; i += Math.max(1, (last - first) / 12)) {
                float[] p = Pose.of(clip, i / clip.fps, bones).p;
                for (int k = 0; k < (clip.secondHand && works(p) ? 126 : 63); k += 3) {
                    project(p[k], p[k + 1], p[k + 2], at, 0);
                    most = Math.max(most, Math.max(Math.abs(at[0] - 0.5f), Math.abs(at[1] - 0.5f)));
                }
            }
            if (most <= INSIDE) {
                return;
            }
            frame[3] *= most / INSIDE;
            frame[4] *= most / INSIDE;
        }
        aim(width, height);
    }

    /**
     * Frames a performance.
     *
     * @param near only the hands that take part, instead of the whole signer
     */
    static float[] around(com.example.lsmovil.catalog.PoseClip clip, int first, int last, boolean near, Skeleton bones) {
        float[] box = {9, 9, 9, -9, -9, -9};
        int step = Math.max(1, (last - first) / 12);
        for (int i = first; i <= last; i += step) {
            Pose p = Pose.of(clip, i / clip.fps, bones);
            grow(box, p.p, Pose.RIGHT);
            if (clip.secondHand && works(p.p)) {
                grow(box, p.p, Pose.LEFT);
            }
        }
        if (!near) {
            // Hands reach towards the camera, where everything looks larger.
            float closer = 1 + Math.max(0, box[5]) / 4.5f;
            box[0] *= closer;
            box[3] *= closer;
            box[4] *= closer;
            // The whole signer: face, shoulders and all the room that the sign uses.
            box[0] = Math.min(box[0], -0.66f);
            box[3] = Math.max(box[3], 0.66f);
            box[1] = Math.min(box[1], -0.55f);
            box[4] = Math.max(box[4], 1.30f);
            box[2] = 0;
            box[5] = 0.3f;
        }
        return new float[]{(box[0] + box[3]) / 2, (box[1] + box[4]) / 2, (box[2] + box[5]) / 2,
                (box[3] - box[0]) / 2, (box[4] - box[1]) / 2};
    }

    /** The other hand may go down to rest before the sign ends, and then nobody has to see it. */
    private static boolean works(float[] p) {
        return p[Pose.LEFT + 1] > -0.95f;
    }

    private static void grow(float[] box, float[] p, int at) {
        for (int i = 0; i < 21; i++) {
            for (int k = 0; k < 3; k++) {
                float v = p[at + i * 3 + k];
                box[k] = Math.min(box[k], v);
                box[3 + k] = Math.max(box[3 + k], v);
            }
        }
    }
}
