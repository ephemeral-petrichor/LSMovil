package com.example.lsmovil.catalog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The animation of a sign. */
public final class PoseClip {
    private static final int MAX_MOMENTS = 4;
    /** Changes smaller than this, in shoulder widths, do not deserve their own picture. */
    private static final float MOMENT_CHANGE = 0.16f;
    public final String id;
    /** Whether the sign needs the whole signer: words and numbers. Letters are only a hand shape. */
    public final boolean hasBody;
    public final boolean hasMotion;
    public final float fps;
    public final PoseFrame[] frames;
    /** Whether the other hand takes part. A hand that only rests does not. */
    public final boolean secondHand;
    public final Face face;
    private final int cover;

    /** @param cover the frame that best stands for the sign, or -1 to look for it */
    public PoseClip(String id, boolean hasBody, boolean hasMotion, float fps, PoseFrame[] frames, int cover, Face face) {
        this.id = id;
        this.hasBody = hasBody;
        this.hasMotion = hasMotion;
        this.fps = fps;
        this.frames = frames;
        this.cover = cover;
        // Performances only have the hands that take part.
        this.secondHand = hasBody && (cover >= 0 ? frames[cover].left != null : secondHand(frames));
        this.face = face;
    }

    public float durationSeconds() {
        return Math.max(0f, (frames.length - 1) / fps);
    }

    public PoseFrame at(float seconds) {
        float pos = Math.max(0f, Math.min(frames.length - 1, seconds * fps));
        int i = (int) pos;
        return i >= frames.length - 1 ? frames[frames.length - 1]
                : PoseFrame.lerp(frames[i], frames[i + 1], pos - i);
    }

    public PoseFrame poster() {
        return frames[posterIndex()];
    }

    /** The single frame that best stands for the sign in a thumbnail. */
    public int posterIndex() {
        if (cover >= 0) {
            return cover;
        }
        if (hasBody) {
            List<Integer> moments = moments();
            return moments.get(moments.size() / 2);
        }
        int best = 0;
        float bestView = 0;
        for (int i = 0; hasMotion && i < frames.length; i++) {
            float view = frames[i].right == null ? 0 : openness(frames[i].right);
            if (view > bestView) {
                bestView = view;
                best = i;
            }
        }
        return best;
    }

    /**
     * How much of the straight fingers and of the palm is visible. A finger that points at the
     * viewer looks short, and a bent one says little in either case.
     */
    private static float openness(float[] p) {
        double fingers = 0;
        for (int base = 1; base < 21; base += 4) {
            int a = base * 3, b = a + 9;
            fingers += Math.hypot(p[b] - p[a], p[b + 1] - p[a + 1]);
        }
        // A palm seen from the side hides the shape even when the fingers are long.
        double palm = Math.abs((p[15] - p[0]) * (p[52] - p[1]) - (p[16] - p[1]) * (p[51] - p[0]));
        return (float) (fingers + 3 * palm);
    }

    private static boolean secondHand(PoseFrame[] frames) {
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        float closest = Float.MAX_VALUE;
        for (PoseFrame f : frames) {
            if (f.left == null) {
                return false;
            }
            minX = Math.min(minX, f.left[0]);
            maxX = Math.max(maxX, f.left[0]);
            minY = Math.min(minY, f.left[1]);
            maxY = Math.max(maxY, f.left[1]);
            if (f.right != null) {
                closest = Math.min(closest,
                        (float) Math.hypot(f.left[27] - f.right[27], f.left[28] - f.right[28]));
            }
        }
        return Math.hypot(maxX - minX, maxY - minY) > 0.25 || closest < 0.9f;
    }

    /**
     * Frames that tell the sign when they are seen side by side. Starts with the first and the
     * last one, and keeps adding the frame that is worst explained by the ones already chosen.
     */
    public List<Integer> moments() {
        List<Integer> out = new ArrayList<>();
        out.add(0);
        if (frames.length > 1) {
            out.add(frames.length - 1);
        }
        while (out.size() < MAX_MOMENTS) {
            int pick = -1;
            float worst = MOMENT_CHANGE;
            for (int i = 0; i + 1 < out.size(); i++) {
                int a = out.get(i), b = out.get(i + 1);
                for (int k = a + 2; k < b - 1; k++) {
                    float d = change(frames[k], PoseFrame.lerp(frames[a], frames[b], (k - a) / (float) (b - a)));
                    if (d > worst) {
                        worst = d;
                        pick = k;
                    }
                }
            }
            if (pick < 0) {
                break;
            }
            out.add(pick);
            Collections.sort(out);
        }
        // A sign that ends as it started does not need the same picture twice.
        if (out.size() > 2 && change(frames[0], frames[frames.length - 1]) < MOMENT_CHANGE * 0.6f) {
            out.remove(out.size() - 1);
        } else if (out.size() == 2 && change(frames[0], frames[frames.length - 1]) < MOMENT_CHANGE * 0.6f) {
            out.remove(1);
        }
        return out;
    }

    private float change(PoseFrame a, PoseFrame b) {
        float d = change(a.right, b.right);
        return secondHand ? Math.max(d, change(a.left, b.left)) : d;
    }

    /** Largest move among the wrist and the fingertips. */
    private static float change(float[] a, float[] b) {
        if (a == null || b == null) {
            return 0;
        }
        float most = 0;
        for (int i = 0; i < 21; i += 4) {
            most = Math.max(most, (float) Math.hypot(a[i * 3] - b[i * 3], a[i * 3 + 1] - b[i * 3 + 1]));
        }
        return most;
    }
}
