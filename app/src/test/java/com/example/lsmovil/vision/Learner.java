package com.example.lsmovil.vision;

import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.PoseFrame;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** An invented person who makes a sign with the size, the speed and the mistakes of somebody else. */
final class Learner {
    private static final long STEP_MS = 66;

    private final Random dice;
    private final float speed, size, face, dx, dy, wide;
    private final float[][] turn = new float[2][];
    private final float[] bend = new float[5];
    private final boolean left;

    Learner(int who) {
        dice = new Random(who * 7919L + 13);
        speed = 0.45f + 0.75f * dice.nextFloat();
        size = 1 + 0.10f * noise();
        face = 1 + 0.07f * noise();
        wide = 1 + 0.15f * noise();
        dx = 0.06f * noise();
        dy = 0.06f * noise();
        for (int h = 0; h < 2; h++) {
            turn[h] = turn(0.18f * noise(), 0.18f * noise(), 0.18f * noise());
        }
        for (int f = 0; f < 5; f++) {
            bend[f] = 0.12f * noise();
        }
        left = who % 3 == 2;
    }

    private float noise() {
        return (float) Math.max(-2, Math.min(2, dice.nextGaussian()));
    }

    /** The best score while the person raises the hands, makes the sign once and lowers them. */
    static float lowest(PoseClip target, PoseClip done, boolean both, int who) {
        WordMatcher m = new WordMatcher(target);
        float best = 99;
        for (Scene s : new Learner(who).perform(done, both, true)) {
            m.update(s);
            best = Math.min(best, m.score());
        }
        return best;
    }

    /** The best score of somebody who only holds the hand in the pose of the cover. */
    static float still(PoseClip target, PoseClip done, boolean both) {
        WordMatcher m = new WordMatcher(target);
        float best = 99;
        for (Scene s : new Learner(1).perform(done, both, false)) {
            m.update(s);
            best = Math.min(best, m.score());
        }
        return best;
    }

    List<Scene> perform(PoseClip c, boolean both, boolean moving) {
        List<Scene> out = new ArrayList<>();
        float end = c.durationSeconds() / speed, rest = 0.9f;
        for (long t = 0; t < (end + 2 * rest) * 1000; t += STEP_MS) {
            float at = t / 1000f - rest;
            // The hands come from below and go back.
            float down = at < 0 ? -at / rest : at > end ? (at - end) / rest : 0;
            PoseFrame f = moving ? c.at(Math.max(0, Math.min(end, at)) * speed) : c.poster();
            Scene s = see(f, both, down * down * 1.3f, t);
            // The tracker misses some images.
            out.add(dice.nextFloat() < 0.12f && !s.hands.isEmpty() ? new Scene(s.hands.subList(1, s.hands.size()), s.face, s.width, s.height, t) : s);
        }
        return out;
    }

    private Scene see(PoseFrame f, boolean both, float down, long t) {
        Scene s = Scene.ofPose(f, both, t);
        float cx = s.width / 2f, unit = s.face[2];
        List<HandFrame> hands = new ArrayList<>();
        for (HandFrame h : s.hands) {
            float[] p = h.points.clone(), r = turn[h.leftHand ? 1 : 0], q = new float[63];
            float wx = p[0], wy = p[1], wz = p[2];
            for (int i = 0; i < 63; i += 3) {
                float x = p[i] - wx, y = p[i + 1] - wy, z = p[i + 2] - wz;
                q[i] = (r[0] * x + r[1] * y + r[2] * z) * size + noise() * unit * 0.006f;
                q[i + 1] = (r[3] * x + r[4] * y + r[5] * z) * size + noise() * unit * 0.006f;
                // Depth is what a single camera sees worst.
                q[i + 2] = (r[6] * x + r[7] * y + r[8] * z) * size + noise() * unit * 0.02f;
            }
            float px = s.face[0] + ((wx - s.face[0]) * wide + dx * unit), py = s.face[1] + (wy - s.face[1]) * wide + (dy + down) * unit;
            for (int i = 0; i < 63; i += 3) {
                q[i] += px;
                q[i + 1] += py;
                if (left) {
                    q[i] = 2 * cx - q[i];
                }
            }
            hands.add(new HandFrame(q, h.leftHand != left, s.width, s.height, t));
        }
        float x = s.face[0];
        return new Scene(hands, new float[]{left ? 2 * cx - x : x, s.face[1], unit * face}, s.width, s.height, t);
    }

    private static float[] turn(float a, float b, float c) {
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b),
                cc = (float) Math.cos(c), sc = (float) Math.sin(c);
        return new float[]{cb * cc, sa * sb * cc - ca * sc, ca * sb * cc + sa * sc,
                cb * sc, sa * sb * sc + ca * cc, ca * sb * sc - sa * cc, -sb, sa * cb, ca * cb};
    }
}
