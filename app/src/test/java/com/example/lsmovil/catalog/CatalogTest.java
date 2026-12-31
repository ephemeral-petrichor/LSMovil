package com.example.lsmovil.catalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.example.lsmovil.TestAssets;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class CatalogTest {
    private final Catalog catalog = TestAssets.catalog();

    @Test
    public void hasTheWholeAlphabetAndTenNumbers() {
        assertEquals(27, catalog.ofKind(SignKind.LETTER).size());
        assertEquals(10, catalog.ofKind(SignKind.NUMBER).size());
        assertEquals(73, catalog.ofKind(SignKind.WORD).size());
    }

    @Test
    public void everySignBelongsToExactlyOneUnit() {
        Set<String> seen = new HashSet<>();
        for (SignUnit u : catalog.units()) {
            for (String id : u.signs) {
                assertTrue(id + " is repeated", seen.add(id));
            }
        }
        assertEquals(catalog.all().size(), seen.size());
    }

    @Test
    public void everySignIsExplained() {
        Set<String> texts = new HashSet<>();
        for (Sign s : catalog.all()) {
            assertTrue(s.id, s.howTo.length() > 30);
            assertTrue(s.id + " shares its text with another sign", texts.add(s.howTo));
            assertTrue(s.id, s.confusables.size() >= (s.kind == SignKind.WORD ? 1 : 2));
            for (String c : s.confusables) {
                assertTrue(c, catalog.has(c) && !c.equals(s.id));
                assertEquals(c, s.kind, catalog.sign(c).kind);
            }
            if (s.kind == SignKind.WORD) {
                assertFalse(s.id, s.tip.isEmpty());
            }
        }
    }

    @Test
    public void facesComeFromAPublishedDescription() {
        int expressions = 0;
        for (Sign s : catalog.all()) {
            Face f = s.face;
            assertEquals(s.id, f.known == Face.Known.UNKNOWN, f.source.isEmpty());
            assertEquals(s.id, f.known == Face.Known.EXPRESSION, !f.how.isEmpty());
            assertTrue(s.id, s.kind == SignKind.WORD || f == Face.UNKNOWN);
            if (f.known == Face.Known.EXPRESSION) {
                expressions++;
                assertTrue(s.id, f.source.contains("p. "));
            } else {
                assertFalse(s.id + " has an expression without a source", f.isVisible());
            }
            for (Face.Mark m : Face.Mark.values()) {
                assertTrue(s.id + " " + m, f.of(m) >= 0 && f.of(m) <= 1);
            }
        }
        assertEquals(15, expressions);
    }

    @Test
    public void questionsShowTheyAreQuestions() {
        for (String id : Arrays.asList("W_como", "W_cuantos", "W_para_que")) {
            assertTrue(id, catalog.sign(id).face.of(Face.Mark.BROWS_UP) > 0.5f);
        }
        assertTrue(catalog.sign("W_por_que").face.of(Face.Mark.FROWN) > 0.5f);
    }

    @Test
    public void unknownPartsOfAFaceAreRefused() {
        assertThrows(org.json.JSONException.class,
                () -> Face.parse(new org.json.JSONObject("{\"marks\":{\"wink\":1},\"how\":\"x\",\"source\":\"y\"}")));
    }

    @Test
    public void wordsHaveKeyMomentsInOrder() {
        PoseLibrary poses = TestAssets.poses();
        for (Sign s : catalog.ofKind(SignKind.WORD)) {
            PoseClip clip = poses.clip(s.id);
            List<Integer> moments = clip.moments();
            assertTrue(s.id, moments.size() >= 1 && moments.size() <= 4);
            for (int i = 1; i < moments.size(); i++) {
                assertTrue(s.id, moments.get(i) > moments.get(i - 1));
            }
        }
    }

    @Test
    public void everySignHasItsBodyAndACoverWithTheHandInView() {
        PoseLibrary poses = TestAssets.poses();
        for (Sign s : catalog.all()) {
            PoseClip clip = poses.clip(s.id);
            for (PoseFrame f : clip.frames) {
                assertNotNull(s.id, f.body);
            }
            assertNotNull(s.id, clip.poster().right);
            assertEquals(s.id, s.kind != SignKind.LETTER, clip.hasBody);
        }
        assertNull("the camera saw only the hand", TestAssets.recordings().clip("L_A").poster().body);
    }

    @Test
    public void knowsWhichSignsUseBothHands() {
        PoseLibrary poses = TestAssets.poses();
        for (String id : Arrays.asList("W_esposo", "W_correr", "W_trabajar", "W_ahora")) {
            assertTrue(id, poses.clip(id).secondHand);
        }
        for (String id : Arrays.asList("W_si", "W_abril", "W_camaron", "W_dolor", "N_3")) {
            assertFalse(id, poses.clip(id).secondHand);
        }
    }

    @Test
    public void onlySixLettersMove() {
        StringBuilder moving = new StringBuilder();
        for (Sign s : catalog.ofKind(SignKind.LETTER)) {
            if (s.motion) {
                moving.append(s.label);
            }
        }
        assertEquals("JKÑQXZ", moving.toString());
    }

    @Test
    public void lessonsAreSmallAndCoverTheUnit() {
        for (SignUnit u : catalog.units()) {
            int n = 0;
            for (List<String> lesson : u.lessons()) {
                assertTrue(lesson.size() >= 2 && lesson.size() <= SignUnit.MAX_NEW_SIGNS);
                n += lesson.size();
            }
            assertEquals(u.signs.size(), n);
        }
    }

    @Test
    public void spellsWithoutAccents() {
        assertEquals(Arrays.asList("L_N", "L_I", "L_NN", "L_O"), Catalog.spell("NIÑO"));
        assertEquals(Arrays.asList("L_M", "L_E", "L_X", "L_I", "L_C", "L_O"), Catalog.spell("MÉXICO"));
        assertNull(Catalog.letterId('7'));
    }

    @Test
    public void everyNumberAndWordHasAnAnimation() {
        PoseLibrary poses = TestAssets.poses();
        for (Sign s : catalog.all()) {
            if (s.kind != SignKind.LETTER) {
                PoseClip clip = poses.clip(s.id);
                assertNotNull(s.id, clip);
                assertTrue(s.id, clip.frames.length > 1 && clip.fps > 0);
            }
        }
    }

    @Test
    public void lettersHaveAnAnimationOnceTheDataIsInstalled() {
        PoseLibrary poses = TestAssets.poses();
        org.junit.Assume.assumeTrue("letters not installed yet", poses.clip("L_A") != null);
        for (Sign s : catalog.ofKind(SignKind.LETTER)) {
            assertNotNull(s.id, poses.clip(s.id));
            assertEquals(s.id, s.motion, poses.clip(s.id).hasMotion);
        }
    }
}
