package com.example.lsmovil.vision;

import com.example.lsmovil.catalog.PoseFrame;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What the camera saw in one image: up to two hands and the face, which tells where the body is. */
public final class Scene {
    public final List<HandFrame> hands;
    /** x and y of the middle of the eyes, and the width of the shoulders, in pixels. Null without a face. */
    public final float[] face;
    public final int width, height;
    public final long timeMs;

    public Scene(List<HandFrame> hands, float[] face, int width, int height, long timeMs) {
        this.hands = Collections.unmodifiableList(hands);
        this.face = face;
        this.width = width;
        this.height = height;
        this.timeMs = timeMs;
    }

    /** The first hand, for signs that only need one, or null. */
    public HandFrame hand() {
        return hands.isEmpty() ? null : hands.get(0);
    }

    /** A recorded pose as a camera in front of the signer would see it. */
    public static Scene ofPose(PoseFrame f, boolean bothHands, long timeMs) {
        List<HandFrame> hands = new ArrayList<>();
        if (f.right != null) {
            hands.add(hand(f.right, false, timeMs));
        }
        if (f.left != null && bothHands) {
            hands.add(hand(f.left, true, timeMs));
        }
        int l = PoseFrame.EYE_L * 3, r = PoseFrame.EYE_R * 3;
        return new Scene(hands, new float[]{X + UNIT * (f.body[l] + f.body[r]) / 2,
                Y + UNIT * (f.body[l + 1] + f.body[r + 1]) / 2, UNIT}, X * 2, Y * 2, timeMs);
    }

    private static final int X = 480, Y = 480;
    private static final float UNIT = 220;

    private static HandFrame hand(float[] p, boolean left, long timeMs) {
        float[] out = new float[p.length];
        for (int i = 0; i < p.length; i++) {
            out[i] = p[i] * UNIT + (i % 3 == 0 ? X : i % 3 == 1 ? Y : 0);
        }
        return new HandFrame(out, left, X * 2, Y * 2, timeMs);
    }
}
