package com.example.lsmovil.domain;

import java.util.Map;

/**
 * Joins the progress of two devices without losing work. The result does not depend on
 * the order, and merging the same data twice changes nothing.
 */
public final class ProgressMerge {
    private ProgressMerge() {
    }

    public static LearnerState merge(LearnerState a, LearnerState b) {
        LearnerState out = new LearnerState();
        for (Skill skill : Skill.values()) {
            for (LearnerState s : new LearnerState[]{a, b}) {
                for (Map.Entry<String, SkillState> e : s.all(skill).entrySet()) {
                    SkillState current = out.all(skill).get(e.getKey());
                    out.put(e.getKey(), skill,
                            current == null ? e.getValue() : pick(current, e.getValue()));
                }
            }
        }
        for (LearnerState s : new LearnerState[]{a, b}) {
            for (Map.Entry<Long, Integer> e : s.activity().entrySet()) {
                out.setActivity(e.getKey(), Math.max(out.activityOn(e.getKey()), e.getValue()));
            }
            for (Map.Entry<String, Long> e : s.achievements().entrySet()) {
                out.unlock(e.getKey(), e.getValue());
            }
            for (Map.Entry<String, Integer> e : s.spelled().entrySet()) {
                Integer have = out.spelled().get(e.getKey());
                out.addSpelled(e.getKey(), Math.max(0, e.getValue() - (have == null ? 0 : have)));
            }
            for (Map.Entry<Long, Integer> e : s.challenges().entrySet()) {
                out.setChallenges(e.getKey(), out.challengesOn(e.getKey()) | e.getValue());
            }
        }
        // Only the last day matters. What both devices counted that day may be the same thing.
        long last = Math.max(a.eventsDay(), b.eventsDay());
        for (Challenge.Event e : Challenge.Event.values()) {
            int n = Math.max(a.eventsOn(last, e), b.eventsOn(last, e));
            if (n > 0) {
                out.addEvent(last, e, n);
            }
        }
        boolean aWins = a.updatedAt != b.updatedAt ? a.updatedAt > b.updatedAt
                : a.dailyGoal >= b.dailyGoal;
        out.dailyGoal = aWins ? a.dailyGoal : b.dailyGoal;
        out.updatedAt = Math.max(a.updatedAt, b.updatedAt);
        return out;
    }

    /** The most recent review wins; ties are broken in a fixed order. */
    private static SkillState pick(SkillState x, SkillState y) {
        long[] kx = {x.lastDay, x.right + x.wrong, x.box, x.dueDay, x.right};
        long[] ky = {y.lastDay, y.right + y.wrong, y.box, y.dueDay, y.right};
        for (int i = 0; i < kx.length; i++) {
            if (kx[i] != ky[i]) {
                return kx[i] > ky[i] ? x : y;
            }
        }
        return x;
    }
}
