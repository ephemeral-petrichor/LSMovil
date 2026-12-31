package com.example.lsmovil.vision;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** The last couple of seconds of hand landmarks. */
public final class HandHistory {
    private final ArrayDeque<HandFrame> frames = new ArrayDeque<>();

    public void add(HandFrame f) {
        HandFrame last = frames.peekLast();
        if (last != null && (f.timeMs - last.timeMs > VisionConfig.GAP_MS
                || f.leftHand != last.leftHand)) {
            frames.clear();
        }
        frames.addLast(f);
        while (f.timeMs - frames.peekFirst().timeMs > VisionConfig.HISTORY_MS) {
            frames.removeFirst();
        }
    }

    public void clear() {
        frames.clear();
    }

    /** Frames of the last {@code ms}, or null when there is not enough history yet. */
    public List<HandFrame> window(long ms) {
        if (frames.isEmpty()) {
            return null;
        }
        long end = frames.peekLast().timeMs;
        List<HandFrame> out = new ArrayList<>();
        for (HandFrame f : frames) {
            if (end - f.timeMs <= ms) {
                out.add(f);
            }
        }
        boolean covered = end - out.get(0).timeMs >= ms * 0.8f;
        return covered && out.size() >= VisionConfig.MIN_WINDOW_FRAMES ? out : null;
    }

    public List<HandFrame> all() {
        return new ArrayList<>(frames);
    }

    /** Speed of wrist and index tip in hand sizes per second over the last 300 ms. */
    public float speed() {
        HandFrame last = frames.peekLast();
        if (last == null) {
            return 0;
        }
        HandFrame old = last;
        for (HandFrame f : frames) {
            if (last.timeMs - f.timeMs <= 300) {
                old = f;
                break;
            }
        }
        float dt = (last.timeMs - old.timeMs) / 1000f;
        if (dt <= 0) {
            return 0;
        }
        double wrist = Math.hypot(last.x(0) - old.x(0), last.y(0) - old.y(0));
        double tip = Math.hypot(last.x(8) - old.x(8), last.y(8) - old.y(8));
        return (float) (Math.max(wrist, tip) / last.reach() / dt);
    }
}
