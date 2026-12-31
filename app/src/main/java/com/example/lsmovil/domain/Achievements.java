package com.example.lsmovil.domain;

import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.catalog.SignUnit;

import java.util.ArrayList;
import java.util.List;

/** Goals that describe something the learner can now do, never time spent or points. */
public final class Achievements {
    public static final class Status {
        public final String id;
        public final int done;
        public final int total;

        Status(String id, int done, int total) {
            this.id = id;
            this.done = Math.min(done, total);
            this.total = total;
        }

        public boolean complete() {
            return done >= total;
        }
    }

    private Achievements() {
    }

    public static List<Status> evaluate(Catalog catalog, LearnerState s) {
        List<Status> out = new ArrayList<>();
        SignUnit vowels = catalog.unit("vocales");
        out.add(count("vocales", vowels.signs, s, Skill.RECOGNIZE, 1));
        out.add(new Status("primera_sena", started(s, Skill.PRODUCE), 1));
        out.add(new Status("primera_palabra", s.spelled().size(), 1));
        out.add(count("alfabeto_leer", ids(catalog, SignKind.LETTER, false), s, Skill.RECOGNIZE, 1));
        out.add(count("alfabeto_hacer", ids(catalog, SignKind.LETTER, false), s, Skill.PRODUCE, 1));
        out.add(count("movimiento", ids(catalog, SignKind.LETTER, true), s, Skill.PRODUCE, 1));
        out.add(count("numeros", ids(catalog, SignKind.NUMBER, false), s, Skill.PRODUCE, 1));
        out.add(new Status("diez_palabras", s.spelled().size(), 10));
        out.add(new Status("vocabulario", known(ids(catalog, SignKind.WORD, false), s), 30));
        out.add(new Status("memoria", strong(s), 20));
        out.add(new Status("siete_dias", s.activity().size(), 7));
        out.add(new Status("treinta_dias", s.activity().size(), 30));
        out.add(new Status("retos", s.challengesDone(), 10));
        out.add(new Status("oro", gold(catalog, s), 10));
        out.add(new Status("todas", s.knownCount(), catalog.all().size()));
        return out;
    }

    /** Records newly completed goals and returns their ids. */
    public static List<String> unlockNew(Catalog catalog, LearnerState s, long today) {
        List<String> out = new ArrayList<>();
        for (Status st : evaluate(catalog, s)) {
            if (st.complete() && !s.achievements().containsKey(st.id)) {
                s.unlock(st.id, today);
                out.add(st.id);
            }
        }
        return out;
    }

    private static List<String> ids(Catalog c, SignKind kind, boolean onlyMotion) {
        List<String> out = new ArrayList<>();
        for (Sign s : c.ofKind(kind)) {
            if (!onlyMotion || s.motion) {
                out.add(s.id);
            }
        }
        return out;
    }

    private static Status count(String id, List<String> signs, LearnerState s, Skill k, int box) {
        int n = 0;
        for (String sign : signs) {
            if (s.get(sign, k).box >= box) {
                n++;
            }
        }
        return new Status(id, n, signs.size());
    }

    private static int known(List<String> signs, LearnerState s) {
        int n = 0;
        for (String sign : signs) {
            if (s.knows(sign)) {
                n++;
            }
        }
        return n;
    }

    private static int started(LearnerState s, Skill k) {
        int n = 0;
        for (SkillState st : s.all(k).values()) {
            if (st.box > 0) {
                n++;
            }
        }
        return n;
    }

    private static int gold(Catalog catalog, LearnerState s) {
        int n = 0;
        for (Sign sign : catalog.all()) {
            n += Piece.of(s, sign.id) == Piece.GOLD ? 1 : 0;
        }
        return n;
    }

    /** Signs still remembered after a two-week gap. */
    private static int strong(LearnerState s) {
        int n = 0;
        for (SkillState st : s.all(Skill.RECOGNIZE).values()) {
            if (st.box >= 4) {
                n++;
            }
        }
        return n;
    }
}
