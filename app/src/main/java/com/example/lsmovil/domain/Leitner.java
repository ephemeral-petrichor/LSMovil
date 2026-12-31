package com.example.lsmovil.domain;

/** Spaced repetition with expanding intervals. Simple enough to explain to the learner. */
public final class Leitner {
    public static final int TOP_BOX = 5;
    private static final int[] INTERVAL_DAYS = {0, 1, 3, 7, 16, 35};

    private Leitner() {
    }

    public static int intervalDays(int box) {
        return INTERVAL_DAYS[box];
    }

    public static SkillState answer(SkillState s, boolean correct, long today) {
        if (correct) {
            // Extra practice before the due date is welcome but does not fake long-term memory.
            boolean promote = s.box == 0 || today >= s.dueDay;
            int box = promote ? Math.min(TOP_BOX, s.box + 1) : s.box;
            long due = promote ? today + INTERVAL_DAYS[box] : s.dueDay;
            return new SkillState(box, due, today, s.right + 1, s.wrong);
        }
        int box = s.box == 0 ? 0 : Math.max(1, s.box - 2);
        return new SkillState(box, today + INTERVAL_DAYS[box], today, s.right, s.wrong + 1);
    }

    public static boolean isDue(SkillState s, long today) {
        return s.started() && today >= s.dueDay;
    }
}
