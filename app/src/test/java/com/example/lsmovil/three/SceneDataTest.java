package com.example.lsmovil.three;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.example.lsmovil.TestAssets;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.Face;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.PoseLibrary;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.domain.Look;
import com.example.lsmovil.domain.Wardrobe;

import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;

/** The files that Blender wrote, and the mathematics that move them. */
public class SceneDataTest {
    private final Skeleton bones = new Skeleton(TestAssets.bytes("tres/huesos.bin"));

    @Test
    public void meshesAreWellFormed() throws IOException {
        for (String file : Arrays.asList("cuerpo", "manos", "peinados")) {
            Map<String, PartData> parts = PartData.parse(TestAssets.bytes("tres/" + file + ".bin"));
            assertTrue(file, parts.size() > 0);
            for (PartData p : parts.values()) {
                assertTrue(p.name, p.vertices > 0 && p.vertices <= 65_536);
                assertEquals(p.name, 0, p.indices % 3);
                for (int i = 0; i < p.indices; i++) {
                    assertTrue(p.name, (p.triangles.getShort(i * 2) & 0xffff) < p.vertices);
                }
                for (int i = 0; i < p.vertices * 3; i++) {
                    float x = p.positions.getFloat(i * 4);
                    assertTrue(p.name + " " + x, Math.abs(x) < 20);
                }
            }
        }
    }

    /** The signer moves these shapes by their place in the list. */
    @Test
    public void theFaceHasEveryGesture() throws IOException {
        Map<String, PartData> parts = PartData.parse(TestAssets.bytes("tres/cuerpo.bin"));
        assertEquals(9, parts.get("head").morphs.length);
        assertEquals(3, parts.get("brows").morphs.length);
        for (String cloth : Arrays.asList("playera", "sudadera", "cordones", "chamarra", "bufanda", "overol")) {
            assertEquals(cloth, 1, parts.get(cloth).morphs.length);
        }
        for (PartData p : PartData.parse(TestAssets.bytes("tres/peinados.bin")).values()) {
            assertEquals(p.name, p.name.startsWith("hair_") ? 2 : 0, p.morphs.length);
        }
    }

    @Test
    public void onlySignsWithASourceMoveTheFace() {
        PoseLibrary poses = TestAssets.poses();
        for (Sign s : TestAssets.catalog().all()) {
            Pose p = Pose.of(poses.clip(s.id), 0, bones);
            for (Face.Mark m : Face.Mark.values()) {
                assertEquals(s.id + " " + m, s.face.of(m), p.face(m), 0);
            }
        }
    }

    @Test
    public void brokenMeshesAreRefused() {
        byte[] whole = TestAssets.bytes("tres/manos.bin");
        assertThrows(IOException.class, () -> PartData.parse(new byte[]{1, 2, 3, 4, 5, 6, 7, 8}));
        assertThrows(IOException.class, () -> PartData.parse(Arrays.copyOf(whole, whole.length / 2)));
    }

    @Test
    public void everyPlaceHasItsFiles() throws Exception {
        JSONObject places = new JSONObject(new String(TestAssets.bytes("tres/lugares.json"), StandardCharsets.UTF_8));
        for (Wardrobe.Item i : Wardrobe.of(Look.Slot.PLACE)) {
            assertTrue(i.id, places.has(i.id));
            assertTrue(i.id, TestAssets.exists("tres/" + i.id + ".ktx"));
            assertTrue(i.id, TestAssets.exists("tres/" + i.id + ".webp"));
        }
    }

    @Test
    public void everySignMovesTheBonesWithoutBreakingThem() {
        Catalog catalog = TestAssets.catalog();
        PoseLibrary poses = TestAssets.poses();
        float[] out = new float[Skeleton.MATRICES * 16];
        for (Sign s : catalog.all()) {
            PoseClip clip = poses.clip(s.id);
            for (int f = 0; f < clip.frames.length; f++) {
                Pose o = Pose.of(clip, f / clip.fps, bones);
                for (int side = 0; side < 2; side++) {
                    bones.solve(out, o.p, side == 0 ? Pose.RIGHT : Pose.LEFT, side == 0 ? Pose.ELBOW_R : Pose.ELBOW_L, side == 0);
                    for (float x : out) {
                        assertTrue(s.id + " frame " + f + ": " + x, Math.abs(x) < 20);
                    }
                }
            }
        }
    }

    @Test
    public void blendsStartAndEndExactly() {
        PoseLibrary poses = TestAssets.poses();
        Pose from = Pose.of(poses.clip("L_P"), 0, bones), to = Pose.applause(bones, 0.3f);
        for (int end = 0; end < 2; end++) {
            Pose o = to.copy();
            o.blend(from, end);
            for (int i = 0; i < o.p.length; i++) {
                assertEquals("number " + i, (end == 0 ? from : to).p[i], o.p[i], 1e-4f);
            }
        }
    }

    /** The hands must keep their size on the way from any pose to the applause and to the rest. */
    @Test
    public void handsNeverVanishBetweenPoses() {
        PoseLibrary poses = TestAssets.poses();
        for (Sign s : TestAssets.catalog().all()) {
            PoseClip clip = poses.clip(s.id);
            Pose from = Pose.of(clip, clip.posterIndex() / clip.fps, bones);
            for (int i = 0; i <= 20; i++) {
                Pose cheer = Pose.applause(bones, 0.37f * i), rest = Pose.rest(bones);
                cheer.blend(from, i / 20f);
                rest.blend(from, i / 20f);
                check(s.id + " to applause " + i, cheer);
                check(s.id + " to rest " + i, rest);
            }
        }
        for (int i = 0; i < 2000; i++) {
            check("applause " + i, Pose.applause(bones, i * 0.05f));
        }
    }

    private void check(String what, Pose o) {
        for (int at : new int[]{Pose.RIGHT, Pose.LEFT}) {
            float x = o.p[at + 27] - o.p[at], y = o.p[at + 28] - o.p[at + 1], z = o.p[at + 29] - o.p[at + 2];
            float palm = (float) Math.sqrt(x * x + y * y + z * z) / Pose.KNUCKLE;
            assertTrue(what + ": palm of size " + palm, palm > 0.6f && palm < 1.7f);
        }
        float[] out = new float[Skeleton.MATRICES * 16];
        for (int side = 0; side < 2; side++) {
            bones.solve(out, o.p, side == 0 ? Pose.RIGHT : Pose.LEFT, side == 0 ? Pose.ELBOW_R : Pose.ELBOW_L, side == 0);
            for (int b = 0; b < Skeleton.MATRICES; b++) {
                int m = b * 16;
                float volume = out[m] * (out[m + 5] * out[m + 10] - out[m + 6] * out[m + 9])
                        - out[m + 4] * (out[m + 1] * out[m + 10] - out[m + 2] * out[m + 9])
                        + out[m + 8] * (out[m + 1] * out[m + 6] - out[m + 2] * out[m + 5]);
                float whole = Pose.KNUCKLE * Pose.KNUCKLE * Pose.KNUCKLE;
                assertTrue(what + " bone " + b + ": " + volume / whole, volume > whole * 0.4f && volume < whole * 2);
            }
        }
    }

    /** The trails must follow the fingers that the catalog names for these letters. From the thumb. */
    @Test
    public void trailsKnowTheMainFingers() {
        String[][] expected = {{"L_J", "00001"}, {"L_K", "01100"}, {"L_NN", "01100"}, {"L_Q", "11000"}, {"L_X", "11000"}, {"L_Z", "01000"}};
        PoseLibrary poses = TestAssets.poses();
        for (String[] e : expected) {
            Tips tips = new Tips(poses.clip(e[0]), bones);
            StringBuilder main = new StringBuilder();
            for (int f = 0; f < 5; f++) {
                main.append(tips.isMain(f) ? 1 : 0);
            }
            assertEquals(e[0], e[1], main.toString());
        }
        for (Sign s : TestAssets.catalog().all()) {
            Tips tips = new Tips(poses.clip(s.id), bones);
            int n = 0;
            for (int f = 0; f < 5; f++) {
                n += tips.isMain(f) ? 1 : 0;
            }
            assertTrue(s.id + ": " + n, n >= 1 && n <= 4);
        }
    }

    /** The bones of a finger do not change their length, and no joint bends more than a real one. */
    @Test
    public void handsAreAnatomical() {
        PoseLibrary poses = TestAssets.poses();
        for (Sign s : TestAssets.catalog().all()) {
            PoseClip clip = poses.clip(s.id);
            for (int f = 0; f < clip.frames.length; f++) {
                for (float[] h : new float[][]{clip.frames[f].right, clip.frames[f].left}) {
                    if (h == null) {
                        continue;
                    }
                    float palm = length(h, 0, 9);
                    for (int k = 5; k < 21; k += 4) {
                        float a = length(h, k, k + 1), b = length(h, k + 1, k + 2), c = length(h, k + 2, k + 3);
                        String what = s.id + " frame " + f + " finger " + k;
                        assertTrue(what + ": " + a / palm + " " + b / palm, a / palm > 0.34f && a / palm < 0.55f && b / palm > 0.19f && b / palm < 0.33f);
                        assertTrue(what + ": middle joint " + bend(h, k), bend(h, k) < 118);
                        assertTrue(what + ": last joint " + bend(h, k + 1), bend(h, k + 1) < 78);
                    }
                }
            }
        }
    }

    /** Arms are always as long, and elbows only bend. */
    @Test
    public void armsKeepTheirLength() {
        PoseLibrary poses = TestAssets.poses();
        for (Sign s : TestAssets.catalog().all()) {
            PoseClip clip = poses.clip(s.id);
            for (int f = 0; f < clip.frames.length; f++) {
                float[] p = Pose.of(clip, f / clip.fps, bones).p;
                for (int side = 0; side < 2; side++) {
                    if ((side == 0 ? clip.frames[f].right : clip.frames[f].left) == null) {
                        continue;
                    }
                    int hand = side == 0 ? Pose.RIGHT : Pose.LEFT, elbow = side == 0 ? Pose.ELBOW_R : Pose.ELBOW_L;
                    float[] shoulder = Pose.shoulder(side == 0, p);
                    float upper = 0, fore = 0;
                    for (int k = 0; k < 3; k++) {
                        upper += (p[elbow + k] - shoulder[k]) * (p[elbow + k] - shoulder[k]);
                        fore += (p[elbow + k] - p[hand + k]) * (p[elbow + k] - p[hand + k]);
                    }
                    assertEquals(s.id + " upper arm in " + f, 0.88, Math.sqrt(upper), 0.03);
                    assertEquals(s.id + " forearm in " + f, 0.80, Math.sqrt(fore), 0.03);
                }
            }
        }
    }

    /** Hands touch the chest, but they do not go through it. */
    @Test
    public void handsStayInFrontOfTheBody() throws IOException {
        PartData shirt = PartData.parse(TestAssets.bytes("tres/cuerpo.bin")).get("playera");
        int n = 220;
        float[] front = new float[n * n];
        Arrays.fill(front, -9);
        float[] a = new float[3], b = new float[3], c = new float[3];
        for (int i = 0; i < shirt.indices; i += 3) {
            corner(shirt, i, a);
            corner(shirt, i + 1, b);
            corner(shirt, i + 2, c);
            for (int u = 0; u <= 6; u++) {
                for (int v = 0; v <= 6 - u; v++) {
                    float x = a[0] + (b[0] - a[0]) * u / 6 + (c[0] - a[0]) * v / 6, y = a[1] + (b[1] - a[1]) * u / 6 + (c[1] - a[1]) * v / 6;
                    int at = cell(x, y, n);
                    if (at >= 0) {
                        front[at] = Math.max(front[at], a[2] + (b[2] - a[2]) * u / 6 + (c[2] - a[2]) * v / 6);
                    }
                }
            }
        }
        PoseLibrary poses = TestAssets.poses();
        for (Sign s : TestAssets.catalog().all()) {
            PoseClip clip = poses.clip(s.id);
            for (int f = 0; f < clip.frames.length; f++) {
                float[] p = Pose.of(clip, f / clip.fps, bones).p;
                for (int k = 0; k < 126; k += 3) {
                    if ((k < 63 ? clip.frames[f].right : clip.frames[f].left) == null) {
                        continue;
                    }
                    float x = p[k] - p[Pose.BODY], y = p[k + 1] - p[Pose.BODY + 1];
                    // Beside the arms the shirt has its sleeves, which move with them.
                    int at = Math.abs(x) < 0.36f ? cell(x, y, n) : -1;
                    if (at >= 0 && front[at] > -9) {
                        assertTrue(s.id + " frame " + f + " point " + k / 3 + ": " + (front[at] - p[k + 2]), p[k + 2] > front[at] - 0.05f);
                    }
                }
            }
        }
    }

    private static void corner(PartData p, int i, float[] out) {
        int v = p.triangles.getShort(i * 2) & 0xffff;
        for (int k = 0; k < 3; k++) {
            out[k] = p.positions.getFloat((v * 3 + k) * 4);
        }
    }

    private static int cell(float x, float y, int n) {
        int i = Math.round((x + 1) / 2 * n), j = Math.round((y + 1.6f) / 2 * n);
        return i < 0 || j < 0 || i >= n || j >= n ? -1 : j * n + i;
    }

    private static float length(float[] h, int a, int b) {
        float[] d = new float[3];
        Vec.sub(d, h, b, a);
        return Vec.normalize(d);
    }

    /** Degrees between the two bones that start at the joint k and at the next one. */
    private static double bend(float[] h, int k) {
        float[] a = new float[3], b = new float[3];
        Vec.sub(a, h, k + 1, k);
        Vec.sub(b, h, k + 2, k + 1);
        Vec.normalize(a);
        Vec.normalize(b);
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, Vec.dot(a, b)))));
    }
}
