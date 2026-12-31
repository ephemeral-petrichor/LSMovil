package com.example.lsmovil.domain;

/** Memory of one skill for one sign. Immutable. Days are local epoch days. */
public final class SkillState {
    public static final SkillState NEW = new SkillState(0, 0, 0, 0, 0);

    /** 0 = never answered right, 1..5 = Leitner box. */
    public final int box;
    public final long dueDay;
    public final long lastDay;
    public final int right;
    public final int wrong;

    public SkillState(int box, long dueDay, long lastDay, int right, int wrong) {
        this.box = box;
        this.dueDay = dueDay;
        this.lastDay = lastDay;
        this.right = right;
        this.wrong = wrong;
    }

    public boolean started() {
        return right + wrong > 0;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof SkillState)) {
            return false;
        }
        SkillState s = (SkillState) o;
        return box == s.box && dueDay == s.dueDay && lastDay == s.lastDay
                && right == s.right && wrong == s.wrong;
    }

    @Override
    public int hashCode() {
        return (int) (31 * (31 * (31 * box + dueDay) + lastDay) + 7L * right + wrong);
    }
}
