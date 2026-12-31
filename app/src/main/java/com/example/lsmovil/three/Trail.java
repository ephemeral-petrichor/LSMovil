package com.example.lsmovil.three;

import android.os.Handler;
import android.os.Looper;

import com.google.android.filament.Box;
import com.google.android.filament.Engine;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndexBuffer;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.RenderableManager;
import com.google.android.filament.Scene;
import com.google.android.filament.VertexBuffer;
import com.google.android.filament.VertexBuffer.AttributeType;
import com.google.android.filament.VertexBuffer.VertexAttribute;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;

/** Ribbons of light behind the fingertips, each one in the color of its finger. The ones that matter are clear. */
final class Trail {
    private static final int POINTS = 34, COUNT = Tips.COUNT * POINTS * 2;
    private static final float WIDTH = 0.026f;
    /** Shorter ways are the trembling of a hand that stays, not a movement. */
    private static final float STILL = 0.12f, MOVING = 0.34f;
    /** The fingers that do not make the shape of the sign are only a hint. */
    private static final float OTHERS = 0.34f;

    private final Engine engine;
    private final Scene scene;
    private final VertexBuffer vertices;
    private final IndexBuffer indices;
    private final MaterialInstance paint;
    private final int entity;
    /** Positions and colors that the driver has finished reading. */
    private final ArrayDeque<ByteBuffer[]> free = new ArrayDeque<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float[] rgb = new float[Tips.COUNT * 3], view = new float[3];
    /** From the most important finger to the least: its way, and how much of it is seen. */
    private final float[][] ways = new float[Tips.COUNT][POINTS * 3], seen = new float[Tips.COUNT][POINTS], taper = new float[Tips.COUNT][POINTS];
    private final int[] order = new int[Tips.COUNT];
    private boolean shown;

    /** @param fingers color of every finger, from the thumb */
    Trail(Studio studio, Scene scene, int[] fingers) {
        engine = studio.engine;
        this.scene = scene;
        for (int i = 0; i < Tips.COUNT; i++) {
            System.arraycopy(Paint3.linear(fingers[i % 5]), 0, rgb, i * 3, 3);
        }
        vertices = new VertexBuffer.Builder().vertexCount(COUNT).bufferCount(3)
                .attribute(VertexAttribute.POSITION, 0, AttributeType.FLOAT3)
                .attribute(VertexAttribute.UV0, 1, AttributeType.FLOAT2)
                .attribute(VertexAttribute.COLOR, 2, AttributeType.UBYTE4).normalized(VertexAttribute.COLOR)
                .build(engine);
        ByteBuffer uv = bytes(COUNT * 8), tri = bytes(Tips.COUNT * (POINTS - 1) * 12);
        for (int t = 0; t < Tips.COUNT; t++) {
            for (int i = 0; i < POINTS; i++) {
                float v = i / (POINTS - 1f);
                uv.putFloat(0).putFloat(v).putFloat(1).putFloat(v);
                if (i < POINTS - 1) {
                    int a = (t * POINTS + i) * 2;
                    for (int k : new int[]{0, 1, 3, 0, 3, 2}) {
                        tri.putShort((short) (a + k));
                    }
                }
            }
        }
        uv.flip();
        tri.flip();
        vertices.setBufferAt(engine, 1, uv);
        indices = new IndexBuffer.Builder().indexCount(Tips.COUNT * (POINTS - 1) * 6)
                .bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine);
        indices.setBuffer(engine, tri);
        paint = studio.material("trail").createInstance();
        entity = EntityManager.get().create();
        new RenderableManager.Builder(1)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices)
                .material(0, paint).boundingBox(new Box(0, 0, 0, 9, 9, 9)).culling(false)
                .castShadows(false).receiveShadows(false).layerMask(0xFF, Signer.HANDS).build(engine, entity);
    }

    private static ByteBuffer bytes(int n) {
        return ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());
    }

    void hide() {
        if (shown) {
            scene.removeEntity(entity);
            shown = false;
        }
    }

    /** @param eye where the viewer is, because ribbons always show their wide side */
    void show(Tips tips, float seconds, float[] eye) {
        ByteBuffer[] pair = free.isEmpty() ? new ByteBuffer[]{bytes(COUNT * 12), bytes(COUNT * 4)} : free.poll();
        ByteBuffer p = pair[0], c = pair[1];
        p.clear();
        c.clear();
        // The fingers that make the sign go first, and the others leave them free.
        int n = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int t = 0; t < Tips.COUNT; t++) {
                if (tips.isMain(t) == (pass == 0)) {
                    float strength = Vec.smooth(STILL, MOVING, tips.past(t, seconds, ways[n]));
                    order[n] = t;
                    fade(n, pass == 0 ? strength : strength * OTHERS, pass == 0 ? 0 : 0.7f, eye);
                    n++;
                }
            }
        }
        // The last ones to be drawn stay on top.
        for (int k = Tips.COUNT - 1; k >= 0; k--) {
            ribbon(p, c, k, eye);
        }
        p.flip();
        c.flip();
        vertices.setBufferAt(engine, 0, p);
        // They are read in order, so the end of the second one is the end of both.
        vertices.setBufferAt(engine, 2, c, 0, 0, main, () -> free.add(pair));
        if (!shown) {
            scene.addEntity(entity);
            shown = true;
        }
    }

    /**
     * How much every point of a trail is seen. Two colors on the same place would look like mud,
     * so a trail disappears where a more important one passes, as the viewer sees them.
     *
     * @param tail how much sooner than the others it ends
     */
    private void fade(int k, float strength, float tail, float[] eye) {
        float[] way = ways[k];
        float open = 0;
        for (int i = 0; i < POINTS; i++) {
            float near = Float.MAX_VALUE;
            for (int a = 0; a < 3; a++) {
                view[a] = eye[a] - way[i * 3 + a];
            }
            Vec.normalize(view);
            for (int o = 0; o < k && strength > 0; o++) {
                for (int q = 0; q < POINTS; q++) {
                    if (seen[o][q] > 0.05f) {
                        float x = ways[o][q * 3] - way[i * 3], y = ways[o][q * 3 + 1] - way[i * 3 + 1], z = ways[o][q * 3 + 2] - way[i * 3 + 2];
                        float deep = x * view[0] + y * view[1] + z * view[2];
                        near = Math.min(near, x * x + y * y + z * z - deep * deep);
                    }
                }
            }
            float free = near == Float.MAX_VALUE ? 1 : Vec.smooth(WIDTH * 0.7f, WIDTH * 2.1f, (float) Math.sqrt(Math.max(0, near)));
            seen[k][i] = strength * free * (1 - tail * i / (POINTS - 1f));
            open += free / POINTS;
        }
        // Loose pieces of a trail that is almost covered say nothing. The end is thin, even when the hand has just started.
        float length = 0, gone = 0;
        for (int i = 1; i < POINTS; i++) {
            length += step(way, i);
        }
        for (int i = 0; i < POINTS; i++) {
            gone += i > 0 ? step(way, i) : 0;
            taper[k][i] = Vec.smooth(0, 0.5f, 1 - gone / Math.max(length, 1e-6f)) * (i > 0 && i < POINTS - 1 ? goesOn(way, i) : 1);
            seen[k][i] *= taper[k][i] * Vec.smooth(0.45f, 0.75f, open);
        }
    }

    /** Near 0 where the finger comes back by the same way. There a ribbon would end in a square. */
    private static float goesOn(float[] way, int i) {
        float dot = 0;
        for (int a = 0; a < 3; a++) {
            dot += (way[i * 3 + a] - way[i * 3 - 3 + a]) * (way[i * 3 + 3 + a] - way[i * 3 + a]);
        }
        float size = step(way, i) * step(way, i + 1);
        return size < 1e-9f ? 1 : Vec.smooth(-0.6f, 0.5f, dot / size);
    }

    private static float step(float[] way, int i) {
        float x = way[i * 3] - way[i * 3 - 3], y = way[i * 3 + 1] - way[i * 3 - 2], z = way[i * 3 + 2] - way[i * 3 - 1];
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    private void ribbon(ByteBuffer p, ByteBuffer c, int k, float[] eye) {
        float[] way = ways[k], d = new float[3], side = new float[3], s = new float[3];
        for (int i = 0; i < POINTS; i++) {
            Vec.sub(d, way, Math.max(0, i - 1), Math.min(POINTS - 1, i + 1));
            for (int a = 0; a < 3; a++) {
                view[a] = eye[a] - way[i * 3 + a];
            }
            // Where the finger stops there is no direction, and the one before is still good.
            if (Vec.normalize(d) > 1e-5f) {
                Vec.cross(s, d, view);
                if (Vec.normalize(s) > 1e-4f) {
                    System.arraycopy(s, 0, side, 0, 3);
                }
            }
            float w = seen[k][i] > 0 ? WIDTH * (1 - 0.6f * i / (POINTS - 1f)) * (0.15f + 0.85f * taper[k][i]) : 0;
            for (int e = -1; e <= 1; e += 2) {
                for (int a = 0; a < 3; a++) {
                    p.putFloat(way[i * 3 + a] + side[a] * w * e);
                }
                for (int a = 0; a < 3; a++) {
                    c.put((byte) Math.round(255 * rgb[order[k] * 3 + a]));
                }
                c.put((byte) Math.round(255 * seen[k][i]));
            }
        }
    }

    void destroy() {
        hide();
        engine.destroyEntity(entity);
        EntityManager.get().destroy(entity);
        engine.destroyMaterialInstance(paint);
        engine.destroyVertexBuffer(vertices);
        engine.destroyIndexBuffer(indices);
    }
}
