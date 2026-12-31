package com.example.lsmovil.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.lsmovil.TestAssets;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.SignKind;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;

public class LearningTest {
    private static final long TODAY = 20_000;
    private final Catalog catalog = TestAssets.catalog();

    @Test
    public void intervalsExpandWhenAnsweredOnTime() {
        SkillState s = SkillState.NEW;
        long day = TODAY;
        int[] expected = {1, 3, 7, 16, 35, 35};
        for (int gap : expected) {
            s = Leitner.answer(s, true, day);
            assertEquals(gap, s.dueDay - day);
            day = s.dueDay;
        }
        assertEquals(Leitner.TOP_BOX, s.box);
    }

    @Test
    public void crammingDoesNotRaiseTheBox() {
        SkillState s = Leitner.answer(SkillState.NEW, true, TODAY);
        for (int i = 0; i < 10; i++) {
            s = Leitner.answer(s, true, TODAY);
        }
        assertEquals(1, s.box);
        assertEquals(TODAY + 1, s.dueDay);
        assertEquals(11, s.right);
    }

    @Test
    public void mistakesComeBackSoonerButKeepSomeProgress() {
        SkillState s = Leitner.answer(new SkillState(4, TODAY, TODAY - 16, 4, 0), false, TODAY);
        assertEquals(2, s.box);
        assertEquals(TODAY + 3, s.dueDay);
        assertEquals(0, Leitner.answer(SkillState.NEW, false, TODAY).box);
    }

    private static TreeMap<Long, Integer> days(long... d) {
        TreeMap<Long, Integer> m = new TreeMap<>();
        for (long x : d) {
            m.put(x, 3);
        }
        return m;
    }

    @Test
    public void streakCountsAndTodayIsNotRequiredYet() {
        Streak s = Streak.of(days(TODAY - 2, TODAY - 1), TODAY);
        assertEquals(2, s.days);
        assertFalse(s.practicedToday);
        assertEquals(3, Streak.of(days(TODAY - 2, TODAY - 1, TODAY), TODAY).days);
    }

    @Test
    public void graceDayCoversOneMissedDay() {
        Streak s = Streak.of(days(TODAY - 3, TODAY - 1, TODAY), TODAY);
        assertEquals(3, s.days);
        assertTrue(s.graceDays.contains(TODAY - 2));
        assertEquals(0, s.graceLeft);
        assertEquals(1, Streak.of(days(TODAY - 4, TODAY), TODAY).days);
    }

    @Test
    public void emptyHistoryHasNoStreak() {
        Streak s = Streak.of(new TreeMap<>(), TODAY);
        assertEquals(0, s.days);
        assertEquals(1, s.graceLeft);
    }

    @Test
    public void mergeKeepsWorkFromBothPhonesInAnyOrder() {
        LearnerState a = new LearnerState(), b = new LearnerState();
        a.record("L_A", Skill.RECOGNIZE, true, TODAY - 1);
        a.record("L_E", Skill.PRODUCE, true, TODAY);
        a.addSpelled("SOL", 2);
        a.dailyGoal = 25;
        a.updatedAt = 10;
        b.record("L_A", Skill.RECOGNIZE, true, TODAY);
        b.record("N_1", Skill.RECOGNIZE, true, TODAY);
        b.addSpelled("SOL", 1);
        b.unlock("vocales", TODAY);
        b.updatedAt = 5;
        LearnerState ab = ProgressMerge.merge(a, b), ba = ProgressMerge.merge(b, a);
        for (LearnerState m : new LearnerState[]{ab, ba, ProgressMerge.merge(ab, ab), ProgressMerge.merge(ab, b)}) {
            assertEquals(TODAY, m.get("L_A", Skill.RECOGNIZE).lastDay);
            assertEquals(1, m.get("L_E", Skill.PRODUCE).box);
            assertTrue(m.knows("N_1"));
            assertEquals(2, (int) m.spelled().get("SOL"));
            assertEquals(25, m.dailyGoal);
            assertEquals(2, m.activityOn(TODAY));
            assertTrue(m.achievements().containsKey("vocales"));
        }
    }

    @Test
    public void lessonIntroducesBeforeAsking() {
        for (int seed = 0; seed < 40; seed++) {
            LessonPlanner p = new LessonPlanner(catalog, new Random(seed));
            List<String> signs = catalog.unit("vocales").lessons().get(0);
            HashSet<String> met = new HashSet<>();
            int camera = 0;
            for (Exercise e : p.lesson(signs, new LearnerState(), true)) {
                if (e.type == Exercise.Type.INTRO) {
                    met.add(e.target);
                } else if (e.type != Exercise.Type.READ_WORD) {
                    assertTrue(met.contains(e.target));
                }
                if (e.type == Exercise.Type.CAMERA) {
                    camera++;
                }
                if (!e.options.isEmpty()) {
                    assertEquals(4, new HashSet<>(e.options).size());
                    assertTrue(e.options.contains(e.target));
                }
            }
            assertEquals(5, met.size());
            assertEquals(5, camera);
        }
    }

    @Test
    public void wordsUseTheCameraTogetherAtTheEnd() {
        LessonPlanner p = new LessonPlanner(catalog, new Random(1));
        List<String> signs = catalog.unit("familia").lessons().get(0);
        List<Exercise> steps = p.lesson(signs, new LearnerState(), true);
        HashSet<String> made = new HashSet<>();
        for (Exercise e : steps.subList(steps.size() - signs.size(), steps.size())) {
            assertEquals(Exercise.Type.CAMERA, e.type);
            made.add(e.target);
        }
        assertEquals(new HashSet<>(signs), made);
        for (Exercise e : p.lesson(signs, new LearnerState(), false)) {
            assertTrue(e.type != Exercise.Type.CAMERA);
        }
    }

    @Test
    public void distractorsPreferLookAlikes() {
        LessonPlanner p = new LessonPlanner(catalog, new Random(3));
        List<String> options = p.options("L_M", Arrays.asList("L_M"));
        assertTrue(options.contains("L_N") && options.contains("L_NN"));
        for (String o : options) {
            assertEquals(SignKind.LETTER, catalog.sign(o).kind);
        }
    }

    @Test
    public void readsOnlyWordsWithKnownLetters() {
        LessonPlanner p = new LessonPlanner(catalog, new Random(5));
        LearnerState s = new LearnerState();
        assertNull(p.readWord(s, Arrays.asList("L_A", "L_E")));
        for (String l : Catalog.spell("SOLA")) {
            s.record(l, Skill.RECOGNIZE, true, TODAY);
        }
        for (int i = 0; i < 30; i++) {
            Exercise e = p.readWord(s, Arrays.asList());
            assertNotNull(e);
            for (String l : Catalog.spell(e.target)) {
                assertTrue(s.knows(l));
            }
        }
    }

    @Test
    public void reviewStartsWithDueSigns() {
        LessonPlanner p = new LessonPlanner(catalog, new Random(2));
        LearnerState s = new LearnerState();
        s.record("L_A", Skill.RECOGNIZE, true, TODAY - 5);
        s.record("L_E", Skill.RECOGNIZE, true, TODAY);
        s.record("L_A", Skill.PRODUCE, true, TODAY - 5);
        List<Exercise> with = p.review(s, TODAY, true), without = p.review(s, TODAY, false);
        assertEquals(2, with.size());
        assertEquals(1, without.size());
        assertEquals("L_A", without.get(0).target);
        assertTrue(p.review(new LearnerState(), TODAY, true).isEmpty());
    }

    @Test
    public void pathPointsToTheFirstPendingLesson() {
        LessonPlanner p = new LessonPlanner(catalog, new Random(2));
        LearnerState s = new LearnerState();
        assertEquals(0, p.next(s)[0]);
        for (String id : catalog.unit("vocales").signs) {
            s.record(id, Skill.RECOGNIZE, true, TODAY);
        }
        assertEquals(1, p.next(s)[0]);
    }

    @Test
    public void spelledWordsSpeedUpWithTheWeakestLetter() {
        LearnerState s = new LearnerState();
        List<String> sol = Catalog.spell("SOL");
        long slow = ReadingPace.holdMs(s, sol);
        for (String l : sol) {
            s.put(l, Skill.RECOGNIZE, new SkillState(5, TODAY, TODAY, 9, 0));
        }
        long fast = ReadingPace.holdMs(s, sol);
        assertTrue(fast < slow);
        s.put("L_O", Skill.RECOGNIZE, new SkillState(1, TODAY, TODAY, 1, 0));
        assertEquals(slow, ReadingPace.holdMs(s, sol));
    }

    @Test
    public void mistakesReturnAtTheEnd() {
        Exercise a = new Exercise(Exercise.Type.SIGN_TO_TEXT, "L_A", Arrays.asList("L_A", "L_S"), false);
        Exercise cam = new Exercise(Exercise.Type.CAMERA, "L_A", Arrays.asList(), false);
        LessonSession s = new LessonSession(Arrays.asList(a, cam, cam));
        s.answer(false);
        s.advance();
        float before = s.progress();
        assertEquals(1, s.skipCamera());
        s.advance();
        assertTrue(s.progress() >= before);
        assertTrue(s.current().retry);
        s.answer(true);
        s.advance();
        assertTrue(s.finished());
        assertEquals(1f, s.progress(), 0);
        assertEquals(0, s.firstTryRight());
        assertEquals(1, s.firstTryTotal());
        assertTrue(s.missed().contains("L_A"));
    }

    @Test
    public void achievementsDescribeWhatTheLearnerCanDo() {
        LearnerState s = new LearnerState();
        assertTrue(Achievements.unlockNew(catalog, s, TODAY).isEmpty());
        for (String id : catalog.unit("vocales").signs) {
            s.record(id, Skill.RECOGNIZE, true, TODAY);
        }
        assertEquals(Arrays.asList("vocales"), Achievements.unlockNew(catalog, s, TODAY));
        assertTrue(Achievements.unlockNew(catalog, s, TODAY).isEmpty());
    }
}
