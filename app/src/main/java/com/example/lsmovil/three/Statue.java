package com.example.lsmovil.three;

import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.domain.Piece;
import com.google.android.filament.Box;
import com.google.android.filament.EntityManager;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.RenderableManager;
import com.google.android.filament.Scene;
import com.google.android.filament.TransformManager;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** A piece of the collection: the hands of one sign, made of a material, over a pedestal. */
final class Statue {
    /** Middle of the picture and half its size when the piece is alone on it. */
    static final float[] FRAME = {0, -0.13f, 0, 0.50f, 0.68f};
    private static final float HALF = 0.42f, BASE = -0.50f;
    private static final Box EVERYWHERE = new Box(0, -0.13f, 0, 0.55f, 0.68f, 0.55f);

    private final Studio studio;
    private final Scene scene;
    private final MaterialInstance paint, stone;
    private final int[] hands = new int[2];
    private final int base;
    private final float[] bones = new float[Skeleton.MATRICES * 16], matrix = new float[16];
    private final FloatBuffer buffer = ByteBuffer.allocateDirect(Skeleton.MATRICES * 64)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final float[] middle = new float[3];
    private float size = 1;
    private boolean both, visible;

    Statue(Studio studio, Scene scene) {
        this.studio = studio;
        this.scene = scene;
        paint = studio.material("thing").createInstance();
        stone = studio.material("thing").createInstance();
        set(stone, 0, 0x33415A, 0.45f, 1f);
        hands[0] = add(studio.mesh("hand_right"), paint, true);
        hands[1] = add(studio.mesh("hand_left"), paint, true);
        base = add(studio.mesh("pedestal"), stone, false);
        float[] r = new float[9];
        Vec.euler(r, 0, 0, 0);
        Vec.put(matrix, 0, r, 0, BASE, 0);
        TransformManager t = studio.engine.getTransformManager();
        t.setTransform(t.getInstance(base), matrix);
    }

    private int add(Mesh m, MaterialInstance paint, boolean skinned) {
        int e = EntityManager.get().create();
        RenderableManager.Builder b = new RenderableManager.Builder(1)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, m.vertices, m.indices).material(0, paint)
                .boundingBox(EVERYWHERE).culling(false).castShadows(true).receiveShadows(true);
        if (skinned) {
            b.skinning(Skeleton.MATRICES);
        }
        b.build(studio.engine, e);
        studio.engine.getTransformManager().create(e);
        return e;
    }

    private static void set(MaterialInstance m, int finish, int color, float rough, float scale) {
        float[] c = Paint3.linear(color);
        m.setParameter("base", c[0], c[1], c[2]);
        m.setParameter("metal", 0f);
        m.setParameter("rough", rough);
        m.setParameter("finish", finish);
        m.setParameter("scale", scale);
    }

    void setRim(float[] color, float strength) {
        for (MaterialInstance m : new MaterialInstance[]{paint, stone}) {
            m.setParameter("rim", color[0] * strength, color[1] * strength, color[2] * strength);
        }
    }

    void show(PoseClip clip, Piece piece) {
        // A piece that was not found yet is only a shape in the dark.
        set(paint, piece.ordinal(), 0x1C2C44, 0.85f, 2.4f);
        float[] p = Pose.of(clip, clip.posterIndex() / clip.fps, studio.skeleton).p;
        both = clip.secondHand;
        float[] low = {9, 9, 9}, high = {-9, -9, -9};
        for (int at : both ? new int[]{Pose.RIGHT, Pose.LEFT} : new int[]{Pose.RIGHT}) {
            for (int i = 0; i < 63; i++) {
                low[i % 3] = Math.min(low[i % 3], p[at + i]);
                high[i % 3] = Math.max(high[i % 3], p[at + i]);
            }
        }
        for (int k = 0; k < 3; k++) {
            middle[k] = (low[k] + high[k]) / 2;
        }
        size = Math.min(1.5f, HALF / Math.max(0.05f, Math.max(high[0] - low[0], high[1] - low[1]) / 2 + 0.03f));
        RenderableManager r = studio.engine.getRenderableManager();
        for (int side = 0; side < 2; side++) {
            studio.skeleton.solve(bones, p, side == 0 ? Pose.RIGHT : Pose.LEFT,
                    side == 0 ? Pose.ELBOW_R : Pose.ELBOW_L, side == 0);
            buffer.clear();
            buffer.put(bones).flip();
            r.setBonesAsMatrices(r.getInstance(hands[side]), buffer, Skeleton.MATRICES, 0);
        }
        setVisible(false);
        setVisible(true);
        turn(0, 0);
    }

    void setVisible(boolean on) {
        if (on == visible) {
            return;
        }
        visible = on;
        for (int e : new int[]{hands[0], hands[1], base}) {
            if (!on) {
                scene.removeEntity(e);
            } else if (e != hands[1] || both) {
                scene.addEntity(e);
            }
        }
    }

    /** @param lift how far it floats over its place */
    void turn(float yaw, float lift) {
        float[] r = new float[9], c = {-middle[0], -middle[1], -middle[2]};
        Vec.euler(r, yaw, 0, 0);
        for (int i = 0; i < 9; i++) {
            r[i] *= size;
        }
        Vec.apply3(c, r, c);
        Vec.put(matrix, 0, r, c[0], c[1] + lift, c[2]);
        TransformManager t = studio.engine.getTransformManager();
        for (int e : hands) {
            t.setTransform(t.getInstance(e), matrix);
        }
    }

    void destroy() {
        for (int e : new int[]{hands[0], hands[1], base}) {
            scene.removeEntity(e);
            studio.engine.destroyEntity(e);
            EntityManager.get().destroy(e);
        }
        studio.engine.destroyMaterialInstance(paint);
        studio.engine.destroyMaterialInstance(stone);
    }
}
