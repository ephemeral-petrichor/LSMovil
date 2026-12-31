package com.example.lsmovil.vision;

import java.util.List;

/** Runs both letter models over the hand history. */
public final class LetterReader {
    private final Mlp still;
    private final Mlp motion;

    public LetterReader(Mlp still, Mlp motion) {
        if (still.inputs() != VisionConfig.STATIC_FEATURES
                || motion.inputs() != VisionConfig.MOTION_FEATURES) {
            throw new IllegalArgumentException("Model input size does not match the features");
        }
        this.still = still;
        this.motion = motion;
    }

    public Reading read(HandFrame hand, HandHistory history) {
        float[] p = still.predict(Features.still(hand));
        int s = best(still, p);
        String motionClass = null;
        float motionConfidence = 0;
        for (long ms : VisionConfig.MOTION_WINDOWS_MS) {
            List<HandFrame> w = history.window(ms);
            if (w == null) {
                continue;
            }
            float[] q = motion.predict(Features.motion(w));
            int m = best(motion, q);
            if (m >= 0 && q[m] > motionConfidence && shapeAgrees(motion.classes[m], w)) {
                motionClass = motion.classes[m];
                motionConfidence = q[m];
            }
        }
        return new Reading(s < 0 ? null : still.classes[s], s < 0 ? 0 : p[s],
                motionClass, motionConfidence, history.speed());
    }

    /** K and Q share the wrist movement. The middle finger tells them apart: up in K, bent in Q. */
    private static boolean shapeAgrees(String letter, List<HandFrame> window) {
        boolean k = "K".equals(letter);
        if (!k && !"Q".equals(letter)) {
            return true;
        }
        int up = 0;
        for (HandFrame f : window) {
            up += Fingers.of(f).extended(Finger.MIDDLE) ? 1 : 0;
        }
        return k == (up * 2 > window.size());
    }

    /** Index of the winner, or -1 when "none" wins. */
    private static int best(Mlp model, float[] p) {
        int b = 0;
        for (int i = 1; i < p.length; i++) {
            if (p[i] > p[b]) {
                b = i;
            }
        }
        return VisionConfig.NONE.equals(model.classes[b]) ? -1 : b;
    }
}
