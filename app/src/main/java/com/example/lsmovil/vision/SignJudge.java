package com.example.lsmovil.vision;

/**
 * Counts repetitions of a sign. A still sign has to be held; a moving sign counts when it is
 * completed. Either way the hand must leave the sign before the next repetition.
 */
public final class SignJudge {
    public enum State {
        SEARCHING, HOLDING, RELEASE, DONE
    }

    private final boolean motion;
    private final int needed;
    private State state = State.SEARCHING;
    private int done;
    private long holdStart;
    private long lastMatch;
    private long lastUpdate = -1;
    private long releaseStart = -1;

    public SignJudge(boolean motion, int repetitions) {
        this.motion = motion;
        this.needed = repetitions;
    }

    /** @return true when this update completed a repetition */
    public boolean update(boolean match, long now) {
        if (state == State.DONE) {
            return false;
        }
        if (lastUpdate >= 0 && now - lastUpdate > VisionConfig.GAP_MS) {
            pause();
        }
        lastUpdate = now;
        switch (state) {
            case SEARCHING:
                if (match) {
                    if (motion) {
                        return complete();
                    }
                    state = State.HOLDING;
                    holdStart = now;
                    lastMatch = now;
                }
                return false;
            case HOLDING:
                if (match) {
                    lastMatch = now;
                    if (now - holdStart >= VisionConfig.HOLD_MS) {
                        return complete();
                    }
                } else if (now - lastMatch > VisionConfig.DROPOUT_MS) {
                    state = State.SEARCHING;
                }
                return false;
            default:
                if (match) {
                    releaseStart = -1;
                } else if (releaseStart < 0) {
                    releaseStart = now;
                } else if (now - releaseStart
                        >= (motion ? VisionConfig.MOTION_RELEASE_MS : VisionConfig.RELEASE_MS)) {
                    state = State.SEARCHING;
                    releaseStart = -1;
                }
                return false;
        }
    }

    private boolean complete() {
        done++;
        state = done >= needed ? State.DONE : State.RELEASE;
        releaseStart = -1;
        return true;
    }

    /** Drops a half-finished hold. Completed repetitions stay. */
    public void pause() {
        if (state == State.HOLDING) {
            state = State.SEARCHING;
        }
        releaseStart = -1;
        lastUpdate = -1;
    }

    /** Restores repetitions after a rotation. */
    public void restore(int repetitions) {
        done = Math.min(repetitions, needed);
        state = done >= needed ? State.DONE : State.SEARCHING;
    }

    public State state() {
        return state;
    }

    public int repetitions() {
        return done;
    }

    /** Progress of the current hold, from 0 to 1. */
    public float hold(long now) {
        return state == State.HOLDING
                ? Math.min(1f, (now - holdStart) / (float) VisionConfig.HOLD_MS) : 0f;
    }
}
