package com.example.lsmovil.vision;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.lsmovil.TestAssets;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/** Invented learners in front of the camera. They say how the rules behave, not how well they work with real people. */
public class WordPracticeTest {
    private final List<Sign> words = TestAssets.catalog().ofKind(SignKind.WORD);

    private static PoseClip clip(String id) {
        return TestAssets.poses().clip(id);
    }

    @Test
    public void everyWordIsAcceptedFromDifferentPeople() {
        List<String> missed = words.parallelStream().flatMap(w -> {
            List<String> out = new ArrayList<>();
            for (int who = 0; who < 6; who++) {
                float s = Learner.lowest(clip(w.id), clip(w.id), clip(w.id).secondHand, who);
                if (s >= VisionConfig.WORD_LIMIT) {
                    out.add(w.id + " by " + who + ": " + s);
                }
            }
            return out.stream();
        }).collect(Collectors.toList());
        assertEquals(Collections.emptyList(), missed);
    }

    @Test
    public void otherWordsAreRarelyAccepted() {
        List<String> wrong = Collections.synchronizedList(new ArrayList<>());
        int step = 6;
        words.parallelStream().forEach(w -> {
            for (int i = words.indexOf(w) % step; i < words.size(); i += step) {
                PoseClip other = clip(words.get(i).id);
                if (words.get(i) != w && Learner.lowest(clip(w.id), other, other.secondHand, i % 4) < VisionConfig.WORD_LIMIT) {
                    wrong.add(w.id + " <- " + other.id);
                }
            }
        });
        assertTrue(wrong.size() + " " + wrong, wrong.size() < words.size() * words.size() / step * 0.06f);
    }

    @Test
    public void aHandThatDoesNotMoveIsNotASignThatMoves() {
        List<String> wrong = words.parallelStream().map(w -> w.id).filter(id -> {
            WordMatcher m = new WordMatcher(clip(id));
            Scene s = Scene.ofPose(clip(id).poster(), clip(id).secondHand, 0);
            boolean ok = false;
            for (long t = 0; t < 5000; t += 66) {
                ok |= m.update(new Scene(s.hands, s.face, s.width, s.height, t));
            }
            return ok;
        }).sorted().collect(Collectors.toList());
        System.out.println("held still and accepted: " + wrong);
        // Their movement is smaller than what a learner moves without wanting to.
        assertTrue(wrong.toString(), wrong.size() <= 8);
    }

    @Test
    public void practiceCountsThreeRepetitions() {
        PracticeEngine engine = new PracticeEngine(new SignMatcher(null));
        Sign bee = TestAssets.catalog().sign("W_abeja");
        engine.startWord(bee, clip(bee.id), 3, 0);
        int done = 0;
        long start = 0, now = 0;
        PracticeEngine.Result r = null;
        for (int i = 0; i < 4; i++) {
            for (Scene s : new Learner(i).perform(clip(bee.id), clip(bee.id).secondHand, true)) {
                now = start + s.timeMs;
                r = engine.update(new Scene(s.hands, s.face, s.width, s.height, now), now);
                done += r.completedRepetition ? 1 : 0;
            }
            start = now + 66;
        }
        assertEquals(3, done);
        assertEquals(SignJudge.State.DONE, r.state);
    }

    @Test
    public void hintsFixTheViewFirst() {
        PoseClip two = clip("W_esposo");
        WordMatcher m = new WordMatcher(two);
        Scene s = Scene.ofPose(two.poster(), true, 0);
        assertTrue(two.secondHand);
        assertEquals(Hint.Kind.SHOW_FACE, m.hint(new Scene(s.hands, null, s.width, s.height, 0)).kind);
        assertEquals(Hint.Kind.STEP_BACK, m.hint(new Scene(s.hands, new float[]{480, 480, 500}, s.width, s.height, 0)).kind);
        assertEquals(Hint.Kind.NO_HAND, m.hint(new Scene(Collections.emptyList(), s.face, s.width, s.height, 0)).kind);
        assertEquals(Hint.Kind.OTHER_HAND, m.hint(new Scene(s.hands.subList(0, 1), s.face, s.width, s.height, 0)).kind);
    }

    @Test
    public void hintsSayWhereTheHandGoes() {
        PoseClip c = clip("W_mama");
        Scene s = Scene.ofPose(c.poster(), c.secondHand, 0);
        WordMatcher m = new WordMatcher(c);
        // The same as moving the hand: the face goes the other way.
        for (int way = -1; way <= 1; way += 2) {
            Scene moved = new Scene(s.hands, new float[]{s.face[0], s.face[1] + way * 0.8f * s.face[2], s.face[2]}, s.width, s.height * 2, 0);
            m.clear();
            m.update(moved);
            assertEquals(way > 0 ? Hint.Kind.LOWER : Hint.Kind.HIGHER, m.hint(moved).kind);
        }
        m.clear();
        m.update(s);
        Hint right = m.hint(s);
        assertNotNull(right);
        assertTrue(right.kind.toString(), right.kind == Hint.Kind.MOVE || right.kind == Hint.Kind.ALMOST);
    }

    @Test
    public void aLostFaceStopsTheComparison() {
        PoseClip c = clip("W_mama");
        Scene s = Scene.ofPose(c.poster(), c.secondHand, 0);
        assertFalse(new WordMatcher(c).update(new Scene(s.hands, null, s.width, s.height, 0)));
    }
}
