package com.example.lsmovil.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Three small goals for each day. They invite to try the different ways of practicing. The ones
 * that are not finished just make room for the next: nothing is lost.
 */
public enum Challenge {
    LESSON(Event.LESSON, 1),
    MEET(Event.MET, 4),
    ANSWER(Event.RIGHT, 20),
    MAKE(Event.MADE, 5),
    SPELL(Event.SPELLED, 2),
    FLASH(Event.FLASH, 12),
    PAIRS(Event.PAIRS, 1),
    READ(Event.READ, 3),
    WRITE(Event.WRITTEN, 1);

    /** Things that happen while practicing. Counted for the day in progress only. */
    public enum Event { LESSON, MET, RIGHT, MADE, SPELLED, FLASH, PAIRS, READ, WRITTEN }

    public static final int PER_DAY = 3;
    /** One goal for the memory, one for the hands or the eyes, and one to play. */
    private static final Challenge[][] SLOTS = {{LESSON, MEET, ANSWER}, {MAKE, SPELL, READ}, {FLASH, PAIRS, WRITE}};

    public final Event event;
    public final int total;

    Challenge(Event event, int total) {
        this.event = event;
        this.total = total;
    }

    /** The same day gives the same goals on every phone. */
    public static List<Challenge> of(long day) {
        Random r = new Random(day * 7919);
        List<Challenge> out = new ArrayList<>();
        for (Challenge[] slot : SLOTS) {
            out.add(slot[r.nextInt(slot.length)]);
        }
        return out;
    }

    public int progress(LearnerState s, long day) {
        return finished(s, day) ? total : Math.min(total, s.eventsOn(day, event));
    }

    public boolean finished(LearnerState s, long day) {
        int slot = of(day).indexOf(this);
        return slot >= 0 && (s.challengesOn(day) & 1 << slot) != 0;
    }

    /** Counts something that happened, and returns the goals that it completed. */
    public static List<Challenge> count(LearnerState s, Event event, int n, long day) {
        s.addEvent(day, event, n);
        List<Challenge> out = new ArrayList<>();
        List<Challenge> today = of(day);
        for (int i = 0; i < today.size(); i++) {
            Challenge c = today.get(i);
            if (!c.finished(s, day) && s.eventsOn(day, c.event) >= c.total) {
                s.setChallenges(day, s.challengesOn(day) | 1 << i);
                out.add(c);
            }
        }
        return out;
    }
}
