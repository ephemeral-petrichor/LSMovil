package com.example.lsmovil.vision;

import java.util.HashMap;
import java.util.Map;

/** Turns a stream of readings into text, one letter at a time. */
public final class Speller {
    /** Moving letters that start from the shape of a still letter. */
    private static final Map<String, String> STARTS_AS = new HashMap<>();

    static {
        STARTS_AS.put("J", "I");
        STARTS_AS.put("K", "P");
        STARTS_AS.put("Ñ", "N");
        STARTS_AS.put("Z", "D");
    }

    private final StringBuilder text = new StringBuilder();
    private String candidate;
    private long candidateSince;
    /** Still letter already written while the hand has not changed. */
    private String held;
    private long lastStillCommit = Long.MIN_VALUE / 2;
    private long lastMotionCommit = Long.MIN_VALUE / 2;

    /** @return the letter written by this update, or null */
    public String update(Reading r, long now) {
        boolean cooling = now - lastMotionCommit < VisionConfig.SPELL_MOTION_COOLDOWN_MS;
        if (r.motion != null && r.motionConfidence >= VisionConfig.SPELL_MOTION_CONFIDENCE && !cooling
                && r.speed > VisionConfig.STILL_SPEED * 0.5f) {
            String start = STARTS_AS.get(r.motion);
            // I written on the way to J: the J replaces it.
            if (start != null && start.equals(held) && now - lastStillCommit < 2500
                    && text.length() > 0 && text.toString().endsWith(start)) {
                text.setLength(text.length() - 1);
            }
            text.append(r.motion);
            lastMotionCommit = now;
            held = start;
            candidate = null;
            return r.motion;
        }
        boolean steady = r.still != null && r.stillConfidence >= VisionConfig.SPELL_CONFIDENCE
                && r.speed < VisionConfig.STILL_SPEED && !cooling;
        if (!steady) {
            candidate = null;
            if (r.still == null || !r.still.equals(held)) {
                held = null;
            }
            return null;
        }
        if (!r.still.equals(candidate)) {
            candidate = r.still;
            candidateSince = now;
            return null;
        }
        if (r.still.equals(held) || now - candidateSince < VisionConfig.SPELL_STABLE_MS) {
            return null;
        }
        held = r.still;
        lastStillCommit = now;
        text.append(r.still);
        return r.still;
    }

    /** The hand left the picture: the same letter can be written again. */
    public void handGone() {
        candidate = null;
        held = null;
    }

    /** Letter about to be written, and how close it is, from 0 to 1. */
    public String candidate() {
        return candidate != null && !candidate.equals(held) ? candidate : null;
    }

    public float candidateProgress(long now) {
        return candidate() == null ? 0
                : Math.min(1f, (now - candidateSince) / (float) VisionConfig.SPELL_STABLE_MS);
    }

    public String text() {
        return text.toString();
    }

    public void setText(String value) {
        text.setLength(0);
        text.append(value);
    }

    public void space() {
        if (text.length() > 0 && text.charAt(text.length() - 1) != ' ') {
            text.append(' ');
        }
    }

    public void delete() {
        if (text.length() > 0) {
            text.setLength(text.length() - 1);
        }
    }

    public void clear() {
        text.setLength(0);
        held = null;
        candidate = null;
    }
}
