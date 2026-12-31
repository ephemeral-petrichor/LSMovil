package com.example.lsmovil.domain;

import com.example.lsmovil.catalog.Catalog;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Two people and one phone: one signs, the other says what it was. They swap after every sign
 * and share a single result, because understanding each other is something both do.
 */
public final class PairGame implements Serializable {
    private static final long serialVersionUID = 1L;
    public static final int ROUNDS = 8;

    public enum Phase {
        /** The person who will sign takes the phone and nobody else looks. */
        READY,
        /** The signer sees the sign. */
        SIGN,
        /** The other person chooses what they saw. */
        GUESS,
        /** Both see the answer. */
        ANSWER,
        DONE
    }

    private final ArrayList<Exercise> rounds;
    private final ArrayList<String> missed = new ArrayList<>();
    private int index;
    private Phase phase = Phase.READY;
    private String answer;

    /** @param pool ids of the signs that may appear, at least one */
    public PairGame(Catalog catalog, List<String> pool, Random random) {
        LessonPlanner planner = new LessonPlanner(catalog, random);
        List<String> signs = new ArrayList<>(pool);
        Collections.shuffle(signs, random);
        rounds = new ArrayList<>();
        for (String id : signs.subList(0, Math.min(ROUNDS, signs.size()))) {
            rounds.add(new Exercise(Exercise.Type.SIGN_TO_TEXT, id, planner.options(id, pool), false));
        }
    }

    public Phase phase() {
        return phase;
    }

    public Exercise round() {
        return rounds.get(Math.min(index, rounds.size() - 1));
    }

    /** 0 for the person who started, 1 for the other one. */
    public int signer() {
        return index % 2;
    }

    public int position() {
        return index;
    }

    public int total() {
        return rounds.size();
    }

    public int understood() {
        return (phase == Phase.ANSWER ? index + 1 : index) - missed.size();
    }

    public List<String> missed() {
        return Collections.unmodifiableList(missed);
    }

    public String answer() {
        return answer;
    }

    /** Moves to the next phase. From GUESS only an answer does. */
    public void advance() {
        switch (phase) {
            case READY:
                phase = Phase.SIGN;
                break;
            case SIGN:
                phase = Phase.GUESS;
                break;
            case ANSWER:
                index++;
                answer = null;
                phase = index < rounds.size() ? Phase.READY : Phase.DONE;
                break;
            default:
                break;
        }
    }

    public boolean guess(String option) {
        if (phase != Phase.GUESS) {
            throw new IllegalStateException("Nobody has signed yet");
        }
        answer = option;
        phase = Phase.ANSWER;
        boolean ok = option.equals(round().target);
        if (!ok) {
            missed.add(round().target);
        }
        return ok;
    }
}
