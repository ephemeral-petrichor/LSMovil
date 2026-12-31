package com.example.lsmovil.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.lsmovil.TestAssets;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.data.ProgressJson;

import org.json.JSONException;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public class RewardsTest {
    private static final long TODAY = 20_000;
    private final Catalog catalog = TestAssets.catalog();

    private static SkillState box(int n) {
        return new SkillState(n, TODAY + 1, TODAY, n, 0);
    }

    /** Someone who has done everything there is to do. */
    private LearnerState expert() {
        LearnerState s = new LearnerState();
        for (Sign sign : catalog.all()) {
            s.put(sign.id, Skill.RECOGNIZE, box(5));
            s.put(sign.id, Skill.PRODUCE, box(5));
        }
        for (int i = 0; i < 40; i++) {
            s.setActivity(TODAY - i, 20);
            s.setChallenges(TODAY - i, 7);
            s.addSpelled("PALABRA" + (char) ('A' + i), 1);
        }
        Achievements.unlockNew(catalog, s, TODAY);
        return s;
    }

    @Test
    public void everyItemCanBeEarnedAndHasAName() throws Exception {
        String strings = new String(Files.readAllBytes(Paths.get("src/main/res/values/strings.xml")), StandardCharsets.UTF_8);
        LearnerState fresh = new LearnerState(), expert = expert();
        Set<String> ids = new HashSet<>(), keys = new HashSet<>();
        for (Look.Slot slot : Look.Slot.values()) {
            assertEquals("the first item is what everybody starts with", Wardrobe.Need.NONE, Wardrobe.of(slot).get(0).need);
            for (Wardrobe.Item i : Wardrobe.of(slot)) {
                assertTrue(i.id, strings.contains("name=\"item_" + i.id + "\""));
                assertTrue("two items share the name " + i.id, ids.add(i.id));
                assertEquals(i.id, i.need == Wardrobe.Need.NONE, Wardrobe.open(i, catalog, fresh));
                assertTrue(i.id, Wardrobe.open(i, catalog, expert));
                assertEquals(i, Wardrobe.byKey(i.key()));
                keys.add(i.key());
            }
        }
        assertTrue(Wardrobe.openKeys(catalog, fresh).isEmpty());
        assertTrue(keys.containsAll(Wardrobe.openKeys(catalog, expert)));
    }

    @Test
    public void whoSomebodyIsIsNeverAPrize() {
        for (Look.Slot slot : new Look.Slot[]{Look.Slot.BODY, Look.Slot.SKIN}) {
            for (Wardrobe.Item i : Wardrobe.of(slot)) {
                assertEquals(Wardrobe.Need.NONE, i.need);
            }
        }
        assertEquals(2, Wardrobe.of(Look.Slot.BODY).size());
    }

    @Test
    public void looksSurviveSavingAndUnknownItems() {
        Look l = new Look();
        l.wear(Look.Slot.HAIR, "trenzas");
        l.wear(Look.Slot.PLACE, "plaza");
        assertEquals(l, Look.decode(l.encode()));
        assertEquals(l, Look.decode(l.encode() + ";HAT=corona;TOP=armadura;;=;x"));
        assertEquals(new Look(), Look.decode(null));
        assertEquals(new Look(), Look.decode(""));
        Look copy = new Look(l);
        copy.wear(Look.Slot.HAIR, "afro");
        assertNotEquals(l, copy);
    }

    @Test
    public void piecesFollowTheMemory() {
        Piece[] expected = {Piece.MISSING, Piece.CLAY, Piece.CLAY, Piece.TALAVERA, Piece.JADE, Piece.GOLD};
        for (int i = 0; i < expected.length; i++) {
            LearnerState s = new LearnerState();
            s.put("L_A", Skill.RECOGNIZE, box(i));
            assertEquals(expected[i], Piece.of(s, "L_A"));
        }
    }

    @Test
    public void everyDayHasThreeDifferentGoals() {
        Set<Challenge> seen = new HashSet<>();
        for (long day = TODAY; day < TODAY + 200; day++) {
            List<Challenge> goals = Challenge.of(day);
            assertEquals(goals, Challenge.of(day));
            assertEquals(Challenge.PER_DAY, new HashSet<>(goals).size());
            seen.addAll(goals);
        }
        assertEquals(Challenge.values().length, seen.size());
    }

    @Test
    public void goalsAreCountedOnce() {
        LearnerState s = new LearnerState();
        Challenge c = Challenge.of(TODAY).get(0);
        if (c.total > 1) {
            assertTrue(Challenge.count(s, c.event, c.total - 1, TODAY).isEmpty());
            assertEquals(c.total - 1, c.progress(s, TODAY));
        }
        assertEquals(Collections.singletonList(c), Challenge.count(s, c.event, 1, TODAY));
        assertTrue(Challenge.count(s, c.event, 50, TODAY).isEmpty());
        assertEquals(c.total, c.progress(s, TODAY));
        assertEquals(1, s.challengesDone());
        // The next day starts from zero, and what was finished stays finished.
        s.addEvent(TODAY + 1, c.event, 1);
        assertEquals(0, s.eventsOn(TODAY, c.event));
        assertTrue(c.finished(s, TODAY));
        assertEquals(1, s.challengesDone());
    }

    @Test
    public void goalsAreSavedAndMerged() throws JSONException {
        LearnerState a = new LearnerState(), b = new LearnerState();
        a.setChallenges(TODAY, 1);
        b.setChallenges(TODAY, 4);
        b.setChallenges(TODAY - 1, 7);
        a.addEvent(TODAY, Challenge.Event.RIGHT, 8);
        b.addEvent(TODAY, Challenge.Event.RIGHT, 5);
        b.addEvent(TODAY, Challenge.Event.READ, 2);
        for (LearnerState m : Arrays.asList(ProgressMerge.merge(a, b), ProgressMerge.merge(b, a))) {
            LearnerState back = ProgressJson.read(ProgressJson.write(m));
            assertEquals(5, back.challengesDone());
            assertEquals(8, back.eventsOn(TODAY, Challenge.Event.RIGHT));
            assertEquals(2, back.eventsOn(TODAY, Challenge.Event.READ));
            assertEquals(ProgressJson.write(m), ProgressJson.write(ProgressMerge.merge(m, a)));
        }
    }

    @Test
    public void theClockEndsOnlyTheTimedGame() {
        List<String> pool = Arrays.asList("L_A", "L_E", "L_I", "L_O", "L_U");
        FlashGame timed = new FlashGame(FlashGame.Mode.TIMED, pool);
        FlashGame calm = new FlashGame(FlashGame.Mode.CALM, pool);
        for (FlashGame g : Arrays.asList(timed, calm)) {
            g.next(catalog, new LearnerState(), new Random(1));
            assertEquals(1000, g.mode == FlashGame.Mode.TIMED ? g.progress() : 1000);
            g.spend(FlashGame.LENGTH_MS + 5);
        }
        assertTrue(timed.finished());
        assertEquals(0, timed.progress());
        assertFalse(calm.finished());
    }

    @Test
    public void everySignAppearsBeforeAnyComesBack() {
        List<String> pool = Arrays.asList("L_A", "L_E", "L_I", "L_O", "L_U");
        FlashGame g = new FlashGame(FlashGame.Mode.CALM, pool);
        Random r = new Random(3);
        List<String> asked = new ArrayList<>();
        while (!g.finished()) {
            g.next(catalog, new LearnerState(), r);
            asked.add(g.round().target);
            assertTrue(g.round().options.contains(g.round().target));
            g.answer(asked.size() == 2 ? "nothing" : g.round().target);
        }
        for (int i = 0; i < asked.size(); i += pool.size()) {
            assertEquals(new HashSet<>(pool), new HashSet<>(asked.subList(i, i + pool.size())));
        }
        for (int i = 1; i < asked.size(); i++) {
            assertNotEquals(asked.get(i - 1), asked.get(i));
        }
        assertEquals(14, g.right());
        assertEquals(13, g.bestStreak());
        assertEquals(Collections.singletonList(asked.get(1)), g.missed());
    }

    @Test
    public void beginnersCanReadWordsToo() {
        FlashGame g = new FlashGame(FlashGame.Mode.WORDS, Arrays.asList("L_A", "L_E"));
        Random r = new Random(9);
        Set<String> words = new HashSet<>();
        while (!g.finished()) {
            g.next(catalog, new LearnerState(), r);
            assertNotNull(g.round());
            assertTrue(g.round().options.contains(g.round().target));
            words.add(g.round().target);
            g.answer(g.round().target);
        }
        assertEquals(FlashGame.Mode.WORDS.rounds, words.size());
    }
}
