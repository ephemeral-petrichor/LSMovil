package com.example.lsmovil.domain;

import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.catalog.SignUnit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Builds lessons: a short introduction, then mixed retrieval practice. */
public final class LessonPlanner {
    public static final int OPTIONS = 4;
    public static final int REVIEW_SIZE = 12;
    private static final int INTRO_BLOCK = 2;

    private final Catalog catalog;
    private final Random random;

    public LessonPlanner(Catalog catalog, Random random) {
        this.catalog = catalog;
        this.random = random;
    }

    public List<Exercise> lesson(List<String> signs, LearnerState state, boolean camera) {
        List<Exercise> out = new ArrayList<>();
        // New signs arrive in pairs and are recalled right away.
        for (int i = 0; i < signs.size(); i += INTRO_BLOCK) {
            List<String> block = signs.subList(i, Math.min(signs.size(), i + INTRO_BLOCK));
            boolean introduced = false;
            for (String id : block) {
                if (!state.knows(id)) {
                    out.add(new Exercise(Exercise.Type.INTRO, id, Collections.emptyList(), false));
                    introduced = true;
                }
            }
            if (introduced) {
                List<String> shuffled = new ArrayList<>(block);
                Collections.shuffle(shuffled, random);
                for (String id : shuffled) {
                    out.add(choice(Exercise.Type.SIGN_TO_TEXT, id, signs));
                }
            }
        }
        List<Exercise> mixed = new ArrayList<>(), words = new ArrayList<>();
        for (String id : signs) {
            mixed.add(choice(Exercise.Type.TEXT_TO_SIGN, id, signs));
            if (camera) {
                (atTheEnd(id) ? words : mixed).add(cameraStep(id));
            } else {
                mixed.add(choice(Exercise.Type.SIGN_TO_TEXT, id, signs));
            }
        }
        out.addAll(interleave(mixed));
        out.addAll(words);
        Exercise word = readWord(state, signs);
        if (word != null) {
            out.add(word);
        }
        return out;
    }

    /** Due signs first, the most overdue at the front. Falls back to the weakest known signs. */
    public List<Exercise> review(LearnerState state, long today, boolean camera) {
        List<String[]> picked = new ArrayList<>();
        for (String[] item : due(state, today)) {
            if (camera || !item[1].equals(Skill.PRODUCE.name())) {
                picked.add(item);
            }
        }
        if (picked.isEmpty()) {
            List<String> known = known(state);
            Collections.shuffle(known, random);
            Collections.sort(known, (a, b) -> Integer.compare(
                    state.get(a, Skill.RECOGNIZE).box, state.get(b, Skill.RECOGNIZE).box));
            for (String id : known) {
                picked.add(new String[]{id, Skill.RECOGNIZE.name()});
            }
        }
        List<Exercise> out = new ArrayList<>(), words = new ArrayList<>();
        for (String[] item : picked.subList(0, Math.min(REVIEW_SIZE, picked.size()))) {
            if (item[1].equals(Skill.PRODUCE.name())) {
                (atTheEnd(item[0]) ? words : out).add(cameraStep(item[0]));
            } else {
                out.add(choice(random.nextBoolean() ? Exercise.Type.SIGN_TO_TEXT
                        : Exercise.Type.TEXT_TO_SIGN, item[0], known(state)));
            }
        }
        out = interleave(out);
        out.addAll(words);
        Exercise word = readWord(state, Collections.emptyList());
        if (word != null && out.size() >= 4) {
            out.add(word);
        }
        return out;
    }

    /** Pairs of sign id and skill whose review day has arrived. */
    public List<String[]> due(LearnerState state, long today) {
        List<Object[]> rows = new ArrayList<>();
        for (Skill skill : Skill.values()) {
            for (String id : state.all(skill).keySet()) {
                SkillState s = state.get(id, skill);
                if (catalog.has(id) && Leitner.isDue(s, today)) {
                    rows.add(new Object[]{id, skill, s.dueDay});
                }
            }
        }
        Collections.sort(rows, (a, b) -> Long.compare((Long) a[2], (Long) b[2]));
        List<String[]> out = new ArrayList<>();
        for (Object[] r : rows) {
            out.add(new String[]{(String) r[0], ((Skill) r[1]).name()});
        }
        return out;
    }

    /** Next lesson on the path: the first one with a sign the learner has not met. */
    public int[] next(LearnerState state) {
        List<SignUnit> units = catalog.units();
        for (int u = 0; u < units.size(); u++) {
            List<List<String>> lessons = units.get(u).lessons();
            for (int l = 0; l < lessons.size(); l++) {
                for (String id : lessons.get(l)) {
                    if (!state.knows(id)) {
                        return new int[]{u, l};
                    }
                }
            }
        }
        return null;
    }

    private List<String> known(LearnerState state) {
        List<String> out = new ArrayList<>();
        for (Sign s : catalog.all()) {
            if (state.knows(s.id)) {
                out.add(s.id);
            }
        }
        return out;
    }

    /** Words need the phone to stand on its own, so all of them come together. */
    private boolean atTheEnd(String id) {
        return catalog.sign(id).kind == SignKind.WORD;
    }

    private Exercise cameraStep(String id) {
        return new Exercise(Exercise.Type.CAMERA, id, Collections.emptyList(), false);
    }

    private Exercise choice(Exercise.Type type, String id, List<String> nearby) {
        return new Exercise(type, id, options(id, nearby), false);
    }

    /** Distractors: look-alikes first, then signs from the same lesson, then the same kind. */
    public List<String> options(String id, List<String> nearby) {
        Sign sign = catalog.sign(id);
        Set<String> picked = new LinkedHashSet<>();
        picked.add(id);
        List<String> similar = new ArrayList<>(sign.confusables);
        Collections.shuffle(similar, random);
        for (String s : similar) {
            if (picked.size() < 3) {
                picked.add(s);
            }
        }
        List<String> same = new ArrayList<>();
        for (String s : nearby) {
            if (catalog.sign(s).kind == sign.kind) {
                same.add(s);
            }
        }
        Collections.shuffle(same, random);
        fill(picked, same);
        List<String> group = new ArrayList<>();
        List<String> kind = new ArrayList<>();
        for (Sign s : catalog.ofKind(sign.kind)) {
            (s.group.equals(sign.group) ? group : kind).add(s.id);
        }
        Collections.shuffle(group, random);
        Collections.shuffle(kind, random);
        fill(picked, group);
        fill(picked, kind);
        List<String> out = new ArrayList<>(picked);
        Collections.shuffle(out, random);
        return out;
    }

    private static void fill(Set<String> picked, List<String> from) {
        for (String s : from) {
            if (picked.size() >= OPTIONS) {
                return;
            }
            picked.add(s);
        }
    }

    /** A word to read, with known letters when there are enough of them. */
    Exercise word(LearnerState state) {
        Exercise e = readWord(state, Collections.emptyList());
        if (e != null && state.knownCount() >= 12) {
            return e;
        }
        List<String> words = catalog.spellingWords();
        return reading(words.get(random.nextInt(words.size())));
    }

    /** A fingerspelled word made only of letters the learner has met, or null. */
    Exercise readWord(LearnerState state, List<String> justLearned) {
        Set<String> letters = new HashSet<>(justLearned);
        for (String id : state.all(Skill.RECOGNIZE).keySet()) {
            if (state.knows(id)) {
                letters.add(id);
            }
        }
        List<String> candidates = new ArrayList<>();
        for (String w : catalog.spellingWords()) {
            List<String> spelled = Catalog.spell(w);
            boolean relevant = justLearned.isEmpty() || !Collections.disjoint(spelled, justLearned);
            if (relevant && letters.containsAll(spelled)) {
                candidates.add(w);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        return reading(candidates.get(random.nextInt(candidates.size())));
    }

    private Exercise reading(String word) {
        List<String> others = new ArrayList<>(catalog.spellingWords());
        others.remove(word);
        Collections.shuffle(others, random);
        // Close alternatives force the learner to read every letter.
        Collections.sort(others, (a, b) -> Integer.compare(distance(word, a), distance(word, b)));
        List<String> options = new ArrayList<>(others.subList(0, OPTIONS - 1));
        options.add(word);
        Collections.shuffle(options, random);
        return new Exercise(Exercise.Type.READ_WORD, word, options, false);
    }

    static int distance(String a, String b) {
        int d = Math.abs(a.length() - b.length()) * 2;
        for (int i = 0; i < Math.min(a.length(), b.length()); i++) {
            if (a.charAt(i) != b.charAt(i)) {
                d++;
            }
        }
        return d;
    }

    /** Shuffles without leaving the same sign twice in a row when it can be avoided. */
    List<Exercise> interleave(List<Exercise> in) {
        List<Exercise> pool = new ArrayList<>(in);
        Collections.shuffle(pool, random);
        List<Exercise> out = new ArrayList<>();
        while (!pool.isEmpty()) {
            String last = out.isEmpty() ? null : out.get(out.size() - 1).target;
            String common = mostCommon(pool);
            int pick = -1;
            for (int i = 0; i < pool.size(); i++) {
                String t = pool.get(i).target;
                if (!t.equals(last) && (pick < 0 || t.equals(common))) {
                    pick = i;
                    if (t.equals(common)) {
                        break;
                    }
                }
            }
            out.add(pool.remove(Math.max(pick, 0)));
        }
        return out;
    }

    private static String mostCommon(List<Exercise> pool) {
        String best = null;
        int bestCount = 1;
        for (Exercise e : pool) {
            int n = 0;
            for (Exercise f : pool) {
                if (f.target.equals(e.target)) {
                    n++;
                }
            }
            if (n > bestCount) {
                bestCount = n;
                best = e.target;
            }
        }
        return best;
    }
}
