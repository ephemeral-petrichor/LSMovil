package com.example.lsmovil.three;

import com.example.lsmovil.catalog.Face.Mark;
import com.example.lsmovil.domain.Look;
import com.google.android.filament.Box;
import com.google.android.filament.Engine;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndexBuffer;
import com.google.android.filament.Material;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.RenderableManager;
import com.google.android.filament.Scene;
import com.google.android.filament.TransformManager;
import com.google.android.filament.VertexBuffer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** The person on the stage. Wears a look and takes poses. */
final class Signer {
    /** Layers, so that the camera of the signer can leave out what would cover the view. */
    static final int HANDS = 1, BODY = 2;
    /** Base of the skull from the middle of the shoulders, and the eyes measured from it. See ml/avatar/anatomy.py. */
    private static final float PIVOT_Y = 0.5948f, PIVOT_Z = 0.0501f;
    private static final float[] EYE = {0.0987f, 0.1182f, 0.2895f};
    private static final Box EVERYWHERE = new Box(0, -0.1f, 0.2f, 1.5f, 1.7f, 1.2f);

    private final Studio studio;
    private final Engine engine;
    private final Scene scene;
    private final RenderableManager renderables;
    private final TransformManager transforms;
    private final List<Integer> fixed = new ArrayList<>(), dressed = new ArrayList<>();
    private final List<MaterialInstance> paints = new ArrayList<>(), dressPaints = new ArrayList<>();
    /** Pieces that move with the shoulders, and the ones that move with the head. */
    private final List<Integer> onBody = new ArrayList<>(), onHead = new ArrayList<>();
    private final Tube[] sleeves = new Tube[2];
    private final MaterialInstance skin, handSkin, brow;
    private final MaterialInstance[] eyes = new MaterialInstance[2], sleevePaint = new MaterialInstance[1];
    private final int head, browEntity;
    private final int[] hands = new int[2], eyeEntities = new int[2];
    private int hairEntity;
    private final float[] fingers = new float[18];

    private final float[] headMatrix = new float[16], bodyMatrix = new float[16], bones = new float[64];
    private final float[] handBones = new float[Skeleton.MATRICES * 16];
    private final FloatBuffer boneBuffer = ByteBuffer.allocateDirect(Skeleton.MATRICES * 64)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final Random random = new Random(4);
    private double blinkAt = 1.6;
    private float lookYaw, lookPitch;
    private Look look;
    /** How much of the other figure: 0 a woman, 1 a man. */
    private float man;

    Signer(Studio studio, Scene scene, int[] fingerColors) {
        this.studio = studio;
        this.scene = scene;
        engine = studio.engine;
        renderables = engine.getRenderableManager();
        transforms = engine.getTransformManager();
        for (int i = 0; i < 5; i++) {
            System.arraycopy(Paint3.linear(fingerColors[i]), 0, fingers, (i + 1) * 3, 3);
        }
        skin = paint("skin");
        skin.setParameter("hand", 0f);
        skin.setParameter("thick", 0f);
        handSkin = paint("skin");
        handSkin.setParameter("hand", 1f);
        for (MaterialInstance m : new MaterialInstance[]{skin, handSkin}) {
            m.setParameter("fingers", MaterialInstance.FloatElement.FLOAT3, fingers, 0, 6);
        }
        setTint(0.85f);
        brow = paint("hair");
        eyes[0] = paint("eye");
        eyes[1] = paint("eye");
        head = add(studio.mesh("head"), skin, 4, BODY, fixed);
        // The shadow of the nose crosses the mouth and twists the expression. Faces are lit kindly.
        renderables.setReceiveShadows(renderables.getInstance(head), false);
        browEntity = add(studio.mesh("brows"), brow, 4, BODY, fixed);
        eyeEntities[0] = add(studio.mesh("eye_l"), eyes[0], 0, BODY, fixed);
        eyeEntities[1] = add(studio.mesh("eye_r"), eyes[1], 0, BODY, fixed);
        hands[0] = add(studio.mesh("hand_right"), handSkin, Skeleton.MATRICES, HANDS, fixed);
        hands[1] = add(studio.mesh("hand_left"), handSkin, Skeleton.MATRICES, HANDS, fixed);
        sleevePaint[0] = paint("cloth");
        sleevePaint[0].setParameter("sleeve", 1f);
        for (int i = 0; i < 2; i++) {
            sleeves[i] = new Tube(engine);
            add(sleeves[i].vertices, sleeves[i].indices, null, sleevePaint[0], 0, HANDS, fixed);
        }
    }

    private MaterialInstance paint(String material) {
        Material m = studio.material(material);
        MaterialInstance i = m.createInstance();
        paints.add(i);
        return i;
    }

    private int add(Mesh m, MaterialInstance paint, int boneCount, int layer, List<Integer> list) {
        return add(m.vertices, m.indices, m, paint, boneCount, layer, list);
    }

    private int add(VertexBuffer v, IndexBuffer i, Mesh m, MaterialInstance paint, int boneCount, int layer,
                    List<Integer> list) {
        int e = EntityManager.get().create();
        RenderableManager.Builder b = new RenderableManager.Builder(1)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, v, i)
                .material(0, paint).boundingBox(EVERYWHERE).culling(false)
                .castShadows(true).receiveShadows(true).layerMask(0xFF, layer);
        if (boneCount > 0) {
            b.skinning(boneCount);
        }
        if (m != null && m.morphs != null) {
            b.morphing(m.morphs);
        }
        b.build(engine, e);
        transforms.create(e);
        scene.addEntity(e);
        list.add(e);
        return e;
    }

    /** How much of its own color every finger keeps. */
    void setTint(float tint) {
        handSkin.setParameter("tint", tint);
        skin.setParameter("tint", 0f);
    }

    void setRim(float[] color, float strength) {
        for (List<MaterialInstance> list : Arrays.asList(paints, dressPaints)) {
            for (MaterialInstance m : list) {
                if (m.getMaterial().hasParameter("rim")) {
                    m.setParameter("rim", color[0] * strength, color[1] * strength, color[2] * strength);
                }
            }
        }
    }

    // Clothes

    void wear(Look next) {
        if (next.equals(look)) {
            return;
        }
        look = new Look(next);
        man = look.get(Look.Slot.BODY).equals("hombre") ? 1 : 0;
        undress();
        for (MaterialInstance m : new MaterialInstance[]{skin, handSkin}) {
            set(m, "skin", Paint3.linear(look, Look.Slot.SKIN, 0));
            set(m, "warm", Paint3.linear(look, Look.Slot.SKIN, 1));
            float[] lips = Paint3.linear(look, Look.Slot.SKIN, 2), bare = Paint3.linear(look, Look.Slot.SKIN, 0);
            for (int i = 0; i < 3; i++) {
                lips[i] += (bare[i] - lips[i]) * 0.45f * man;
            }
            set(m, "lips", lips);
        }
        // Hands of a man are a little thicker.
        handSkin.setParameter("thick", man > 0 ? 0.0042f : -0.0022f);
        // Thick clothes have thick sleeves.
        String over = look.get(Look.Slot.TOP);
        float thick = over.equals("sudadera") || over.equals("chamarra") ? 0.12f : 0;
        for (Tube t : sleeves) {
            t.width = (man > 0 ? 1.05f : 0.92f) + thick;
        }
        float[] root = Paint3.linear(look, Look.Slot.HAIR_COLOR, 0), tip = Paint3.linear(look, Look.Slot.HAIR_COLOR, 1);
        set(brow, "root", root);
        set(brow, "tip", root);
        for (MaterialInstance m : eyes) {
            set(m, "iris", Paint3.linear(look, Look.Slot.EYES, 0));
        }

        String extra = look.get(Look.Slot.EXTRA), style = look.get(Look.Slot.HAIR), top = look.get(Look.Slot.TOP);
        hairEntity = 0;
        if (!style.equals("ninguno")) {
            MaterialInstance hair = dressPaint("hair");
            set(hair, "root", root);
            set(hair, "tip", tip);
            hairEntity = add(studio.mesh("hair_" + style), hair, 4, BODY, dressed);
            boolean hat = extra.equals("gorra");
            // Under a hat the hair goes flat. Headphones only press it a little.
            renderables.setMorphWeights(renderables.getInstance(hairEntity),
                    new float[]{hat ? 1f : !extra.equals("audifonos") ? 0f : style.equals("afro") ? 0.12f : 0.55f, man}, 0);
        }
        int pattern = Math.max(0, Arrays.asList("liso", "rayas", "bordado", "greca", "degradado", "estrellas", "mangas")
                .indexOf(look.get(Look.Slot.PATTERN)));
        boolean layered = !top.equals("playera") && !top.equals("sudadera");
        // Under a jacket or dungarees goes a plain shirt in the light color.
        int fabric = top.equals("sudadera") ? 3 : top.equals("chamarra") ? 4 : 0;
        body(top.equals("sudadera") ? "sudadera" : "playera", top.equals("sudadera") ? 3 : 0, top.equals("chamarra") || top.equals("overol") ? 1 : 0,
                layered && !top.equals("bufanda") ? 0 : pattern);
        cloth(sleevePaint[0], fabric, top.equals("overol") ? 1 : 0, top.equals("overol") ? 0 : pattern);
        if (top.equals("sudadera")) {
            body("cordones", 5, 1, 0);
        } else if (layered) {
            body(top, top.equals("bufanda") ? 2 : top.equals("overol") ? 1 : 4, top.equals("bufanda") ? 2 : 0, top.equals("chamarra") ? pattern : 0);
        }
        if (!extra.equals("nada")) {
            MaterialInstance m = dressPaint("thing");
            boolean gold = extra.equals("aretes");
            int[] c = {0x2A2F3A, 0xE8B04A, 0xD6246E, 0xF08A12};
            float[] color = extra.equals("gorra") ? Paint3.linear(look, Look.Slot.TOP_COLOR, 0)
                    : extra.equals("audifonos") ? Paint3.linear(look, Look.Slot.TOP_COLOR, 1)
                    : Paint3.linear(gold ? c[1] : extra.equals("flores") ? c[3] : c[0]);
            set(m, "base", color);
            m.setParameter("metal", gold ? 1f : 0f);
            m.setParameter("rough", gold ? 0.22f : extra.startsWith("lentes") || extra.equals("audifonos") ? 0.28f : 0.75f);
            m.setParameter("finish", 0);
            m.setParameter("scale", 1f);
            onHead.add(add(studio.mesh(extra), m, 0, BODY, dressed));
            if (extra.startsWith("lentes")) {
                onHead.add(add(studio.mesh(extra.replace("lentes", "cristales")), dressPaint("glass"), 0, BODY, dressed));
            }
        }
    }

    private MaterialInstance dressPaint(String material) {
        MaterialInstance m = studio.material(material).createInstance();
        dressPaints.add(m);
        return m;
    }

    private void body(String mesh, int fabric, int color, int pattern) {
        MaterialInstance m = dressPaint("cloth");
        m.setParameter("sleeve", 0f);
        cloth(m, fabric, color, pattern);
        int e = add(studio.mesh(mesh), m, 0, BODY, dressed);
        renderables.setMorphWeights(renderables.getInstance(e), new float[]{man}, 0);
        onBody.add(e);
    }

    /** @param fabric 0 knitted, 1 denim, 2 thick wool, 3 fleece, 4 canvas, 5 cord */
    private void cloth(MaterialInstance m, int fabric, int color, int pattern) {
        set(m, "base", Paint3.linear(look, Look.Slot.TOP_COLOR, color));
        set(m, "second", Paint3.linear(look, Look.Slot.TOP_COLOR, color == 1 ? 0 : 1));
        set(m, "third", Paint3.linear(look, Look.Slot.TOP_COLOR, 2));
        m.setParameter("pattern", pattern);
        m.setParameter("fabric", fabric);
    }

    private static void set(MaterialInstance m, String name, float[] c) {
        m.setParameter(name, c[0], c[1], c[2]);
    }

    private void undress() {
        remove(dressed);
        onBody.clear();
        onHead.clear();
        for (MaterialInstance m : dressPaints) {
            engine.destroyMaterialInstance(m);
        }
        dressPaints.clear();
    }

    private void remove(List<Integer> list) {
        for (int e : list) {
            scene.removeEntity(e);
            engine.destroyEntity(e);
            EntityManager.get().destroy(e);
        }
        list.clear();
    }

    /** Leaves the scene without losing the clothes. */
    void setVisible(boolean on) {
        for (List<Integer> list : Arrays.asList(fixed, dressed)) {
            for (int e : list) {
                scene.removeEntity(e);
                if (on) {
                    scene.addEntity(e);
                }
            }
        }
    }

    // Movement

    /**
     * @param time   seconds since the stage opened, or a negative number to stand still
     * @param camera where the viewer is, for the eyes to meet
     */
    void pose(Pose pose, double time, float[] camera) {
        float[] p = pose.p;
        boolean alive = time >= 0;
        float breath = alive ? (float) Math.sin(time * 1.7) : 0;
        float sway = alive ? (float) Math.sin(time * 0.63 + 1) : 0;

        float[] r = new float[9];
        float back = pose.face(Mark.HEAD_BACK), forward = pose.face(Mark.HEAD_FORWARD);
        Vec.euler(r, p[Pose.TURN] + sway * 0.018f, p[Pose.TURN + 1] + breath * 0.008f - back * 0.26f + forward * 0.05f, p[Pose.TURN + 2] + sway * 0.010f);
        float[] eye = {0, EYE[1], EYE[2]};
        Vec.apply3(eye, r, eye);
        // The eyes go where the pose says. In depth, the head stays over the shoulders.
        float hx = p[Pose.EYES] - eye[0], hy = p[Pose.EYES + 1] - eye[1] + breath * 0.004f - pose.face(Mark.HUNCHED) * 0.055f;
        Vec.put(headMatrix, 0, r, hx, hy, PIVOT_Z + forward * 0.09f - back * 0.05f);

        // The chest follows the head half of the way, as when a person leans.
        float bx = p[Pose.BODY], by = p[Pose.BODY + 1] + breath * 0.007f;
        float roll = p[Pose.BODY + 2];
        float lean = clamp((hx - bx + PIVOT_Y * (float) Math.sin(roll)) * 0.55f, 0.12f);
        bx += lean * 0.5f;
        roll -= lean * 0.5f / PIVOT_Y;
        Vec.euler(r, 0, 0, roll);
        Vec.put(bodyMatrix, 0, r, bx, by, 0);
        for (int e : onBody) {
            transforms.setTransform(transforms.getInstance(e), bodyMatrix);
        }
        for (int e : onHead) {
            transforms.setTransform(transforms.getInstance(e), headMatrix);
        }
        System.arraycopy(headMatrix, 0, bones, 0, 16);
        // The neck starts inside the collar.
        float[] neck = {0, PIVOT_Y, PIVOT_Z};
        Vec.apply3(neck, r, neck);
        Vec.put(bones, 16, r, bx + neck[0], by + neck[1], neck[2]);
        for (int i = 2; i < 4; i++) {
            System.arraycopy(headMatrix, 0, bones, i * 16, 16);
            float up = pose.face(Mark.SMILE) * 0.005f;
            for (int k = 0; k < 3; k++) {
                bones[i * 16 + 12 + k] += headMatrix[4 + k] * up;
            }
        }
        for (int e : hairEntity == 0 ? new int[]{head, browEntity} : new int[]{head, browEntity, hairEntity}) {
            setBones(e, bones, 4);
        }
        face(pose, time, alive);
        gaze(camera, alive);

        for (int side = 0; side < 2; side++) {
            boolean right = side == 0;
            int at = right ? Pose.RIGHT : Pose.LEFT, elbow = right ? Pose.ELBOW_R : Pose.ELBOW_L;
            studio.skeleton.solve(handBones, p, at, elbow, right);
            setBones(hands[side], handBones, Skeleton.MATRICES);
            float[] a = Pose.shoulder(right, p);
            a[1] += breath * 0.007f;
            // Men have wider shoulders.
            a[0] += (right ? -1 : 1) * man * 0.035f;
            float[] m = {p[elbow], p[elbow + 1], p[elbow + 2]};
            float[] b = {p[at], p[at + 1], p[at + 2]};
            // The cuff covers the beginning of the hand.
            float[] d = {b[0] - m[0], b[1] - m[1], b[2] - m[2]};
            Vec.normalize(d);
            float[] s = {m[0] - a[0], m[1] - a[1], m[2] - a[2]};
            Vec.normalize(s);
            for (int k = 0; k < 3; k++) {
                b[k] += d[k] * 0.012f;
                a[k] -= s[k] * 0.03f;
            }
            float[] root = {a[0] + (right ? 0.21f : -0.21f), a[1] + 0.035f, a[2] - 0.01f};
            float[] palm = new float[3];
            Vec.sub(palm, p, at / 3 + 17, at / 3 + 5);
            Vec.normalize(palm);
            sleeves[side].bend(engine, root, a, m, b, palm);
        }
    }

    private static float clamp(float v, float most) {
        return Math.max(-most, Math.min(most, v));
    }

    /** The engine copies the numbers before it returns, so one buffer is enough. */
    private void setBones(int entity, float[] matrices, int count) {
        boneBuffer.clear();
        boneBuffer.put(matrices, 0, count * 16).flip();
        renderables.setBonesAsMatrices(renderables.getInstance(entity), boneBuffer, count, 0);
    }

    private void face(Pose pose, double time, boolean alive) {
        float lids = 0;
        if (alive) {
            double since = time - blinkAt;
            if (since > 0.26) {
                // Sometimes two in a row, as people do.
                blinkAt = time + (random.nextFloat() < 0.18f ? 0.05 : 1.8 + random.nextFloat() * 3.4);
            } else if (since > 0) {
                lids = since < 0.09 ? (float) (since / 0.09) : 1 - (float) ((since - 0.09) / 0.17);
            }
        }
        float smile = pose.face(Mark.SMILE), up = pose.face(Mark.BROWS_UP), frown = pose.face(Mark.FROWN);
        // The order is the one of ml/avatar/build.py.
        renderables.setMorphWeights(renderables.getInstance(head), new float[]{
                // Relaxed lids rest over the edge of the iris.
                Math.max(lids, Math.max(0.12f * (1 - up) + smile * 0.08f, pose.face(Mark.SQUINT))), smile, up, frown,
                pose.face(Mark.OPEN_MOUTH), pose.face(Mark.PUFFED_CHEEKS), pose.face(Mark.CORNERS_DOWN),
                pose.face(Mark.ROUND_LIPS), man}, 0);
        renderables.setMorphWeights(renderables.getInstance(browEntity), new float[]{up, frown, man}, 0);
    }

    private void gaze(float[] camera, boolean alive) {
        // Direction to the camera in the space of the head.
        float x = camera[0] - headMatrix[12], y = camera[1] - headMatrix[13] - EYE[1], z = camera[2] - headMatrix[14] - EYE[2];
        float lx = headMatrix[0] * x + headMatrix[1] * y + headMatrix[2] * z;
        float ly = headMatrix[4] * x + headMatrix[5] * y + headMatrix[6] * z;
        float lz = headMatrix[8] * x + headMatrix[9] * y + headMatrix[10] * z;
        float yaw = (float) Math.atan2(lx, Math.max(lz, 0.01f)), pitch = (float) Math.atan2(-ly, Math.max(lz, 0.01f));
        yaw = Math.max(-0.42f, Math.min(0.42f, yaw));
        pitch = Math.max(-0.26f, Math.min(0.26f, pitch));
        lookYaw += (yaw - lookYaw) * (alive ? 0.25f : 1f);
        lookPitch += (pitch - lookPitch) * (alive ? 0.25f : 1f);
        float[] r = new float[9], h = new float[9], m = new float[16];
        Vec.euler(r, lookYaw, lookPitch, 0);
        for (int c = 0; c < 3; c++) {
            System.arraycopy(headMatrix, c * 4, h, c * 3, 3);
        }
        Vec.mul3(r, h, r);
        for (int i = 0; i < 2; i++) {
            float[] e = {i == 0 ? EYE[0] : -EYE[0], EYE[1], EYE[2]};
            Vec.apply3(e, h, e);
            Vec.put(m, 0, r, headMatrix[12] + e[0], headMatrix[13] + e[1], headMatrix[14] + e[2]);
            transforms.setTransform(transforms.getInstance(eyeEntities[i]), m);
        }
    }

    void destroy() {
        undress();
        remove(fixed);
        for (MaterialInstance m : paints) {
            engine.destroyMaterialInstance(m);
        }
        for (Tube t : sleeves) {
            t.destroy(engine);
        }
    }
}
