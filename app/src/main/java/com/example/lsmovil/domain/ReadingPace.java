package com.example.lsmovil.domain;

import java.util.List;

/** How long each letter of a fingerspelled word is held: slow at first, faster with practice. */
public final class ReadingPace {
    /** By the box of the letter that the learner knows least. */
    private static final long[] HOLD_MS = {1700, 1700, 1400, 1150, 900, 700};

    private ReadingPace() {
    }

    public static long holdMs(LearnerState state, List<String> letters) {
        int weakest = Leitner.TOP_BOX;
        for (String id : letters) {
            weakest = Math.min(weakest, state.get(id, Skill.RECOGNIZE).box);
        }
        return HOLD_MS[weakest];
    }
}
