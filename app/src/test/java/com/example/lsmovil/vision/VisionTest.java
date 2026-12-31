package com.example.lsmovil.vision;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.lsmovil.TestAssets;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.PoseLibrary;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class VisionTest {
    private final PoseLibrary poses = TestAssets.recordings();

    private static HandFrame mirrored(HandFrame f) {
        float[] p = f.points.clone();
        for (int i = 0; i < p.length; i += 3) {
            p[i] = f.width - p[i];
        }
        return new HandFrame(p, !f.leftHand, f.width, f.height, f.timeMs);
    }

    private static HandFrame at(HandFrame f, long time) {
        return new HandFrame(f.points, f.leftHand, f.width, f.height, time);
    }

    private HandFrame model(String id) {
        PoseClip c = poses.clip(id);
        return TestAssets.hand(c, c.frames.length / 2);
    }

    /** The reference recordings must pass the rules that check the learner. */
    @Test
    public void recordedNumbersAreRecognized() {
        StringBuilder report = new StringBuilder();
        boolean ok = true;
        for (int n = 1; n <= 8; n++) {
            PoseClip c = poses.clip("N_" + n);
            int hits = 0, total = 0, other = 0;
            for (int f = c.frames.length / 3; f < c.frames.length; f++) {
                if (c.frames[f].right == null) {
                    continue;
                }
                total++;
                int got = NumberRules.still(TestAssets.hand(c, f));
                hits += got == n ? 1 : 0;
                other += got != n && got != 0 ? 1 : 0;
            }
            Fingers h = Fingers.of(model("N_" + n));
            report.append(n).append(": ").append(hits).append('/').append(total).append(" other ")
                    .append(other).append(' ').append(Arrays.toString(h.curl)).append('\n');
            ok &= hits >= total * 0.8 && other <= total * 0.1;
        }
        assertTrue(report.toString(), ok);
    }

    private List<HandFrame> clip(String id) {
        List<HandFrame> out = new ArrayList<>();
        PoseClip c = poses.clip(id);
        for (int i = 0; i < c.frames.length; i++) {
            if (c.frames[i].right != null) {
                out.add(TestAssets.hand(c, i));
            }
        }
        return out;
    }

    @Test
    public void movingNumbersNeedTheirMovement() {
        assertTrue("9", NumberRules.nine(clip("N_9")));
        assertTrue("10", NumberRules.ten(clip("N_10")));
        assertFalse(NumberRules.ten(clip("N_9")));
        assertFalse(NumberRules.nine(clip("N_10")));
        for (int n = 2; n <= 8; n++) {
            assertFalse("9 vs " + n, NumberRules.nine(clip("N_" + n)));
            assertFalse("10 vs " + n, NumberRules.ten(clip("N_" + n)));
        }
    }

    @Test
    public void bothHandsProduceTheSameFeatures() {
        HandFrame right = model("N_7"), left = mirrored(right);
        assertTrue(left.leftHand);
        float[] a = Features.still(right), b = Features.still(left);
        for (int i = 0; i < a.length; i++) {
            assertEquals(a[i], b[i], 1e-3);
        }
        assertEquals(NumberRules.still(right), NumberRules.still(left));
    }

    @Test
    public void handLabelNamesTheRealHand() {
        assertTrue(Handedness.isLeft("Left"));
        assertFalse(Handedness.isLeft("Right"));
    }

    @Test
    public void stillFeaturesIgnorePositionAndSize() {
        HandFrame f = model("N_3");
        float[] p = f.points.clone();
        for (int i = 0; i < p.length; i++) {
            p[i] = p[i] * 0.4f + (i % 3 == 0 ? 90 : i % 3 == 1 ? 33 : 0);
        }
        float[] a = Features.still(f), b = Features.still(new HandFrame(p, false, 1000, 1000, 0));
        for (int i = 0; i < a.length; i++) {
            assertEquals(a[i], b[i], 1e-3);
        }
        assertEquals(0, a[0], 0);
    }

    /** Outputs of the training code for real signers. Java has to give the same probabilities. */
    @Test
    public void stillModelMatchesTraining() throws Exception {
        JSONObject o = fixture("paridad_estatica.json");
        Mlp model = Mlp.parse(TestAssets.bytes("modelo/letras_estaticas.bin"));
        JSONArray cases = o.getJSONArray("cases");
        assertTrue(cases.length() > 0);
        for (int i = 0; i < cases.length(); i++) {
            JSONObject c = cases.getJSONObject(i);
            float[] p = model.predict(Features.still(
                    new HandFrame(floats(c.getJSONArray("lm")), false, 640, 480, 0)));
            compare(c.getString("label"), o.getJSONArray("classes"), model, c.getJSONArray("p"), p);
        }
    }

    @Test
    public void motionModelMatchesTraining() throws Exception {
        JSONObject o = fixture("paridad_movimiento.json");
        Mlp model = Mlp.parse(TestAssets.bytes("modelo/letras_movimiento.bin"));
        JSONArray cases = o.getJSONArray("cases");
        assertTrue(cases.length() > 0);
        for (int i = 0; i < cases.length(); i++) {
            JSONObject c = cases.getJSONObject(i);
            List<HandFrame> w = new ArrayList<>();
            for (int k = 0; k < c.getJSONArray("t").length(); k++) {
                // Finer than milliseconds, and far from zero as in a phone that has been on for weeks.
                long t = 4_000_000_000L + Math.round(c.getJSONArray("t").getDouble(k) * 1e5);
                w.add(new HandFrame(floats(c.getJSONArray("frames").getJSONArray(k)), false, 640, 480, t));
            }
            compare(c.getString("label"), o.getJSONArray("classes"), model, c.getJSONArray("p"),
                    model.predict(Features.motion(w)));
        }
    }

    private static JSONObject fixture(String name) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(Paths.get("src/test/resources/paridad", name)),
                StandardCharsets.UTF_8));
    }

    private static float[] floats(JSONArray a) throws Exception {
        float[] out = new float[a.length()];
        for (int i = 0; i < out.length; i++) {
            out[i] = (float) a.getDouble(i);
        }
        return out;
    }

    private static void compare(String label, JSONArray classes, Mlp model, JSONArray expected, float[] actual)
            throws Exception {
        for (int i = 0; i < actual.length; i++) {
            assertEquals(classes.getString(i), model.classes[i]);
            assertEquals(label + " / " + model.classes[i], expected.getDouble(i), actual[i], 1e-2);
        }
    }

    @Test
    public void networkMatchesHandComputedValues() throws IOException {
        ByteBuffer b = ByteBuffer.allocate(200).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(Mlp.MAGIC).putInt(2);
        b.putShort((short) 1).put((byte) 'A').putShort((short) 1).put((byte) '_');
        b.putInt(2).putFloat(1).putFloat(0).putFloat(2).putFloat(1);
        b.putInt(2);
        b.putInt(2).putInt(2).putFloat(1).putFloat(-1).putFloat(2).putFloat(0).putFloat(0).putFloat(0.5f);
        b.putInt(2).putInt(2).putFloat(1).putFloat(0).putFloat(0).putFloat(1).putFloat(0).putFloat(0);
        Mlp m = Mlp.parse(b.array());
        // x = (3,1) -> scaled (1,1) -> hidden (1+2, max(0,-1+0+0.5)) = (3,0) -> softmax(3,0)
        float[] p = m.predict(new float[]{3, 1});
        assertEquals(1 / (1 + Math.exp(-3)), p[0], 1e-5);
        assertEquals(1, p[0] + p[1], 1e-5);
    }

    @Test(expected = IOException.class)
    public void damagedModelIsRejected() throws IOException {
        Mlp.parse(new byte[]{1, 2, 3, 4, 5, 6, 7, 8});
    }

    @Test
    public void installedModelsMatchTheContract() throws IOException {
        org.junit.Assume.assumeTrue(TestAssets.exists("modelo/letras_estaticas.bin")
                && TestAssets.exists("modelo/letras_movimiento.bin"));
        Mlp still = Mlp.parse(TestAssets.bytes("modelo/letras_estaticas.bin"));
        Mlp motion = Mlp.parse(TestAssets.bytes("modelo/letras_movimiento.bin"));
        new LetterReader(still, motion);
        List<String> classes = new ArrayList<>(Arrays.asList(still.classes));
        classes.addAll(Arrays.asList(motion.classes));
        for (com.example.lsmovil.catalog.Sign s
                : TestAssets.catalog().ofKind(com.example.lsmovil.catalog.SignKind.LETTER)) {
            assertTrue(s.label, classes.contains(s.label));
        }
    }

    @Test
    public void coachNamesTheWrongFinger() {
        HandFrame one = model("N_1"), two = model("N_2"), three = model("N_3");
        assertEquals(new Hint(Hint.Kind.EXTEND, Finger.MIDDLE), Coach.compare(one, two, false));
        assertEquals(new Hint(Hint.Kind.BEND, Finger.RING), Coach.compare(three, two, false));
        assertEquals(Hint.Kind.ALMOST, Coach.compare(two, two, false).kind);
        assertEquals(Hint.Kind.MOVE, Coach.compare(two, two, true).kind);
    }

    @Test
    public void coachFixesTheFramingFirst() {
        HandFrame f = model("N_5");
        assertEquals(Hint.Kind.NO_HAND, Coach.compare(null, f, false).kind);
        float[] small = f.points.clone(), out = f.points.clone();
        for (int i = 0; i < 63; i++) {
            small[i] = i % 3 == 2 ? small[i] * .1f : 500 + (small[i] - 500) * .1f;
            out[i] += i % 3 == 0 ? 600 : 0;
        }
        assertEquals(Hint.Kind.TOO_FAR, Coach.framing(new HandFrame(small, false, 1000, 1000, 0)).kind);
        assertEquals(Hint.Kind.OUT_OF_FRAME, Coach.framing(new HandFrame(out, false, 1000, 1000, 0)).kind);
        assertNull(Coach.framing(f));
    }

    private static int feed(SignJudge j, boolean match, long from, long to) {
        int n = 0;
        for (long t = from; t < to; t += 50) {
            n += j.update(match, t) ? 1 : 0;
        }
        return n;
    }

    @Test
    public void holdingOnceCountsOnce() {
        SignJudge j = new SignJudge(false, 3);
        assertEquals(1, feed(j, true, 0, 9000));
        assertEquals(SignJudge.State.RELEASE, j.state());
        assertEquals(0, feed(j, false, 9000, 9500));
        assertEquals(1, feed(j, true, 9500, 11000));
        feed(j, false, 11000, 11500);
        assertEquals(1, feed(j, true, 11500, 13000));
        assertEquals(SignJudge.State.DONE, j.state());
    }

    @Test
    public void shortDropoutsAreForgivenAndLongOnesAreNot() {
        SignJudge j = new SignJudge(false, 1);
        feed(j, true, 0, 600);
        feed(j, false, 600, 800);
        assertEquals(1, feed(j, true, 800, 1300));
        SignJudge k = new SignJudge(false, 1);
        feed(k, true, 0, 600);
        feed(k, false, 600, 1000);
        assertEquals(0, feed(k, true, 1000, 1500));
    }

    @Test
    public void pausingCancelsTheHold() {
        SignJudge j = new SignJudge(false, 1);
        feed(j, true, 0, 1000);
        // The app was in the background: time went by without frames.
        assertFalse(j.update(true, 60_000));
        assertEquals(0f, j.hold(60_000), 0.01f);
        assertEquals(1, feed(j, true, 60_050, 61_500));
    }

    @Test
    public void movingSignsCountOnCompletion() {
        SignJudge j = new SignJudge(true, 2);
        assertEquals(1, feed(j, true, 0, 400));
        assertEquals(0, feed(j, false, 400, 1500));
        assertEquals(1, feed(j, true, 1500, 1600));
        assertEquals(SignJudge.State.DONE, j.state());
    }

    @Test
    public void practiceCountsARealSignAndExplainsAWrongOne() {
        com.example.lsmovil.catalog.Sign three = TestAssets.catalog().sign("N_3");
        PracticeEngine engine = new PracticeEngine(new SignMatcher(null));
        engine.start(three, model("N_3"), 1, 0);
        PracticeEngine.Result r = null;
        for (long t = 0; t < 1000; t += 50) {
            r = engine.update(at(model("N_2"), t), t);
        }
        assertEquals(SignJudge.State.SEARCHING, r.state);
        assertEquals(Hint.Kind.EXTEND, r.hint.kind);
        for (long t = 1000; t < 2500; t += 50) {
            r = engine.update(at(model("N_3"), t), t);
        }
        assertEquals(SignJudge.State.DONE, r.state);
        assertNull(r.hint);
    }

    @Test
    public void historyRestartsAfterAGap() {
        HandHistory h = new HandHistory();
        HandFrame f = model("N_2");
        for (int t = 0; t <= 1000; t += 40) {
            h.add(at(f, t));
        }
        assertTrue(h.window(700) != null);
        assertEquals(0, h.speed(), 1e-4);
        h.add(at(f, 5000));
        assertNull(h.window(700));
    }

    private static Reading still(String s) {
        return new Reading(s, .95f, null, 0, 0.1f);
    }

    private static void spell(Speller s, Reading r, long from, long to) {
        for (long t = from; t < to; t += 50) {
            s.update(r, t);
        }
    }

    @Test
    public void spellsStableLettersOnce() {
        Speller s = new Speller();
        spell(s, still("S"), 0, 3000);
        spell(s, still("O"), 3000, 4000);
        spell(s, still("L"), 4000, 4300);
        assertEquals("SO", s.text());
        spell(s, still("L"), 4300, 5000);
        assertEquals("SOL", s.text());
        s.handGone();
        spell(s, still("L"), 5100, 6000);
        assertEquals("SOLL", s.text());
        s.delete();
        s.space();
        s.space();
        assertEquals("SOL ", s.text());
        s.clear();
        assertEquals("", s.text());
    }

    @Test
    public void movementReplacesTheLetterItStartsFrom() {
        Speller s = new Speller();
        spell(s, still("N"), 0, 900);
        assertEquals("N", s.text());
        s.update(new Reading("N", .9f, "Ñ", .95f, 2f), 1200);
        assertEquals("Ñ", s.text());
        spell(s, still("N"), 1250, 3000);
        assertEquals("Ñ", s.text());
    }

    @Test
    public void unclearHandsWriteNothing() {
        Speller s = new Speller();
        spell(s, new Reading("A", .5f, "J", .5f, 0.1f), 0, 3000);
        spell(s, new Reading("A", .95f, null, 0, 5f), 3000, 6000);
        spell(s, Reading.NOTHING, 6000, 7000);
        assertEquals("", s.text());
    }
}
