package com.example.lsmovil.domain;

/** Every sign is a piece of the collection. Its material tells how well it is remembered. */
public enum Piece {
    /** Not met yet. */
    MISSING,
    CLAY,
    TALAVERA,
    JADE,
    GOLD;

    /** Boxes of the review plan: 1 to 2 are fresh, 3 lasted a week, 4 two weeks and 5 a month. */
    public static Piece of(LearnerState s, String sign) {
        int box = Math.max(s.get(sign, Skill.RECOGNIZE).box, 0);
        return box == 0 ? MISSING : box <= 2 ? CLAY : box == 3 ? TALAVERA : box == 4 ? JADE : GOLD;
    }
}
