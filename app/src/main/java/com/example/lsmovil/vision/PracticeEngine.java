package com.example.lsmovil.vision;

import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.Sign;

/** Judges one sign frame by frame and decides what to tell the learner. Safe to use from two threads. */
public final class PracticeEngine {
    /** A hint has to be true for a moment before it is shown, or the text would flicker. */
    private static final long HINT_STABLE_MS = 500;

    public static final class Result {
        public final SignJudge.State state;
        public final int repetitions;
        /** How long the sign has been held, or how near a word is, from 0 to 1. */
        public final float hold;
        /** Null while the sign is right or before there is something useful to say. */
        public final Hint hint;
        public final boolean completedRepetition;

        Result(SignJudge.State state, int repetitions, float hold, Hint hint, boolean completed) {
            this.state = state;
            this.repetitions = repetitions;
            this.hold = hold;
            this.hint = hint;
            this.completedRepetition = completed;
        }
    }

    private final SignMatcher matcher;
    private final HandHistory history = new HandHistory();
    private Sign sign;
    private HandFrame model;
    /** Only for words. */
    private WordMatcher word;
    private SignJudge judge;
    private Hint shown;
    private Hint pending;
    private long pendingSince;

    public PracticeEngine(SignMatcher matcher) {
        this.matcher = matcher;
    }

    /** @param model hand of the reference animation, or null when there is none */
    public synchronized void start(Sign sign, HandFrame model, int repetitions, int alreadyDone) {
        this.sign = sign;
        this.model = model;
        word = null;
        judge = new SignJudge(sign.motion, repetitions);
        judge.restore(alreadyDone);
        history.clear();
        shown = null;
        pending = null;
    }

    /** Words are compared with the performance of the signer of the app. */
    public synchronized void startWord(Sign sign, PoseClip clip, int repetitions, int alreadyDone) {
        start(sign, null, repetitions, alreadyDone);
        word = new WordMatcher(clip);
        // A word counts when it is complete, even if the hand hardly moves.
        judge = new SignJudge(true, repetitions);
        judge.restore(alreadyDone);
    }

    public synchronized Result update(Scene scene, long now) {
        if (word == null) {
            return update(scene.hand(), now);
        }
        boolean match = word.update(scene);
        float near = match ? 1 : word.closeness();
        boolean completed = judge.update(match, now);
        if (completed) {
            word.clear();
        }
        settle(match, match ? null : word.hint(scene), now);
        return new Result(judge.state(), judge.repetitions(), near, shown, completed);
    }

    public synchronized Result update(HandFrame hand, long now) {
        if (sign == null) {
            return new Result(SignJudge.State.SEARCHING, 0, 0, null, false);
        }
        boolean match = false;
        if (hand != null) {
            history.add(hand);
            match = matcher.matches(sign, hand, history);
        }
        boolean completed = judge.update(match, now);
        if (completed) {
            // The same movement must not count twice.
            history.clear();
        }
        updateHint(match, hand, now);
        return new Result(judge.state(), judge.repetitions(), judge.hold(now), shown, completed);
    }

    private void updateHint(boolean match, HandFrame hand, long now) {
        settle(match, match ? null : model == null ? Coach.framing(hand) : Coach.compare(hand, model, sign.motion), now);
    }

    private void settle(boolean match, Hint next, long now) {
        boolean same = next == null ? pending == null : next.equals(pending);
        if (!same) {
            pending = next;
            pendingSince = now;
        }
        if (match || now - pendingSince >= HINT_STABLE_MS) {
            shown = pending;
        }
    }
}
