package com.example.lsmovil.domain;

import com.example.lsmovil.catalog.Catalog;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Quick reading. A mistake shows the answer and costs nothing else. Only one mode has a clock,
 * because many people need or want more time.
 */
public final class FlashGame implements Serializable {
    private static final long serialVersionUID = 1L;
    public static final long LENGTH_MS = 60_000;

    public enum Mode {
        /** As many signs as possible in a minute. */
        TIMED(0),
        /** A fixed number of signs. */
        CALM(15),
        /** Fingerspelled words. */
        WORDS(5);

        public final int rounds;

        Mode(int rounds) {
            this.rounds = rounds;
        }
    }

    public final Mode mode;
    private final ArrayList<String> pool;
    private final ArrayList<String> queue = new ArrayList<>();
    private final ArrayList<String> asked = new ArrayList<>();
    private final ArrayList<String> missed = new ArrayList<>();
    private Exercise round;
    private String answer;
    private int answered, right, streak, bestStreak;
    private long left = LENGTH_MS;

    /** @param pool ids of the signs that may appear, at least two */
    public FlashGame(Mode mode, List<String> pool) {
        this.mode = mode;
        this.pool = new ArrayList<>(pool);
    }

    public Exercise round() {
        return round;
    }

    /** What was answered in this round, or null. */
    public String answer() {
        return answer;
    }

    public void next(Catalog catalog, LearnerState state, Random random) {
        if (finished()) {
            return;
        }
        answer = null;
        LessonPlanner planner = new LessonPlanner(catalog, random);
        if (mode == Mode.WORDS) {
            for (int i = 0; i < 12; i++) {
                round = planner.word(state);
                if (!asked.contains(round.target)) {
                    break;
                }
            }
            asked.add(round.target);
            return;
        }
        if (queue.isEmpty()) {
            // Every sign appears once before any of them comes back.
            queue.addAll(pool);
            Collections.shuffle(queue, random);
            if (round != null && queue.size() > 1 && queue.get(0).equals(round.target)) {
                Collections.swap(queue, 0, queue.size() - 1);
            }
        }
        String id = queue.remove(0);
        round = new Exercise(Exercise.Type.SIGN_TO_TEXT, id, planner.options(id, pool), false);
    }

    public boolean answer(String option) {
        if (answer != null) {
            throw new IllegalStateException("This round has an answer");
        }
        answer = option;
        boolean ok = option.equals(round.target);
        answered++;
        if (ok) {
            right++;
            streak++;
            bestStreak = Math.max(bestStreak, streak);
        } else {
            streak = 0;
            if (mode != Mode.WORDS && !missed.contains(round.target)) {
                missed.add(round.target);
            }
        }
        return ok;
    }

    /** The clock runs only while there is something to answer. */
    public void spend(long ms) {
        left = Math.max(0, left - ms);
    }

    public long left() {
        return left;
    }

    /** From 0 to 1000: the time left, or the rounds done. */
    public int progress() {
        return mode == Mode.TIMED ? (int) (left * 1000 / LENGTH_MS) : answered * 1000 / mode.rounds;
    }

    public boolean finished() {
        return mode == Mode.TIMED ? left == 0 : answered >= mode.rounds;
    }

    public int answered() {
        return answered;
    }

    public int right() {
        return right;
    }

    public int streak() {
        return streak;
    }

    public int bestStreak() {
        return bestStreak;
    }

    public List<String> missed() {
        return Collections.unmodifiableList(missed);
    }
}
