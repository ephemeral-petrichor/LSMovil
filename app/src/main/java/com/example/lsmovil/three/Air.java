package com.example.lsmovil.three;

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
import java.util.Random;

/** What floats around the signer: petals, fireflies, sparks, and confetti for celebrations. */
final class Air {
    private static final int COUNT = 110, COPIES = 4;
    private static final int CONFETTI = 70;
    private static final int[] PARTY = {0xFFC533, 0xFF7A6B, 0x57D27E, 0x56AEFF, 0xB99AFF, 0xD6246E};

    private final Engine engine;
    private final Scene scene;
    private final VertexBuffer vertices;
    private final IndexBuffer indices;
    private final MaterialInstance paint;
    private final int entity;
    private final ByteBuffer[] positions = new ByteBuffer[COPIES], colors = new ByteBuffer[COPIES];
    private final ByteBuffer kinds;
    private int copy;
    private final Random random = new Random(9);
    private final float[] x = new float[COUNT], y = new float[COUNT], z = new float[COUNT];
    private final float[] vx = new float[COUNT], vy = new float[COUNT], vz = new float[COUNT];
    private final float[] size = new float[COUNT], phase = new float[COUNT], life = new float[COUNT];
    private final int[] color = new int[COUNT];
    private String kind = "polvo";

    Air(Studio studio, Scene scene) {
        engine = studio.engine;
        this.scene = scene;
        vertices = new VertexBuffer.Builder().vertexCount(COUNT * 4).bufferCount(4)
                .attribute(VertexAttribute.POSITION, 0, AttributeType.FLOAT3)
                .attribute(VertexAttribute.UV0, 1, AttributeType.FLOAT2)
                .attribute(VertexAttribute.UV1, 2, AttributeType.FLOAT2)
                .attribute(VertexAttribute.COLOR, 3, AttributeType.UBYTE4).normalized(VertexAttribute.COLOR)
                .build(engine);
        ByteBuffer uv = bytes(COUNT * 32), tri = bytes(COUNT * 12);
        for (int i = 0; i < COUNT; i++) {
            uv.putFloat(0).putFloat(0).putFloat(1).putFloat(0).putFloat(1).putFloat(1).putFloat(0).putFloat(1);
            for (int k : new int[]{0, 1, 2, 0, 2, 3}) {
                tri.putShort((short) (i * 4 + k));
            }
        }
        uv.flip();
        tri.flip();
        vertices.setBufferAt(engine, 1, uv);
        kinds = bytes(COUNT * 32);
        indices = new IndexBuffer.Builder().indexCount(COUNT * 6)
                .bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine);
        indices.setBuffer(engine, tri);
        for (int i = 0; i < COPIES; i++) {
            positions[i] = bytes(COUNT * 48);
            colors[i] = bytes(COUNT * 16);
        }
        paint = studio.material("particle").createInstance();
        entity = EntityManager.get().create();
        new RenderableManager.Builder(1)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices)
                .material(0, paint).boundingBox(new Box(0, 0, 0, 9, 9, 9)).culling(false)
                .castShadows(false).receiveShadows(false).layerMask(0xFF, Signer.HANDS).build(engine, entity);
        scene.addEntity(entity);
        setKind(kind);
    }

    private static ByteBuffer bytes(int n) {
        return ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());
    }

    void setKind(String kind) {
        this.kind = kind;
        float drawing = kind.equals("petalos") ? 1 : kind.equals("polvo") ? 0 : 2;
        ByteBuffer k = bytes(COUNT * 32);
        for (int i = 0; i < COUNT * 4; i++) {
            k.putFloat(i / 4 < CONFETTI ? 3 : drawing).putFloat(0);
        }
        k.flip();
        vertices.setBufferAt(engine, 2, k);
        for (int i = 0; i < COUNT; i++) {
            life[i] = 0;
            if (i >= CONFETTI) {
                spread(i);
                y[i] = -1.6f + random.nextFloat() * 3.6f;
            }
        }
    }

    private void spread(int i) {
        x[i] = (random.nextFloat() - 0.5f) * 4.2f;
        // Never right in front of the hands.
        z[i] = random.nextFloat() < 0.75f ? -0.8f - random.nextFloat() * 2.6f : 1.2f + random.nextFloat() * 0.8f;
        phase[i] = random.nextFloat() * 6.28f;
        life[i] = 1;
        vx[i] = (random.nextFloat() - 0.5f) * 0.10f;
        vz[i] = 0;
        switch (kind) {
            case "petalos":
                y[i] = 2.1f;
                vy[i] = -0.16f - random.nextFloat() * 0.16f;
                size[i] = 0.035f + random.nextFloat() * 0.035f;
                color[i] = random.nextInt(3) == 0 ? 0xFFE8650A : 0xFFFFA62B;
                break;
            case "luciernagas":
                y[i] = -1.4f + random.nextFloat() * 3;
                vy[i] = (random.nextFloat() - 0.5f) * 0.10f;
                size[i] = 0.03f + random.nextFloat() * 0.035f;
                color[i] = 0xFFE8FF8A;
                break;
            case "luces":
                y[i] = -1.4f;
                vy[i] = 0.06f + random.nextFloat() * 0.08f;
                size[i] = 0.02f + random.nextFloat() * 0.03f;
                color[i] = random.nextBoolean() ? 0xFFFFD27A : 0xFFFF9EC8;
                break;
            case "estrellas":
                y[i] = -1.6f + random.nextFloat() * 3.6f;
                vy[i] = 0.02f;
                size[i] = 0.03f + random.nextFloat() * 0.05f;
                color[i] = random.nextBoolean() ? 0xFFFFF2C9 : 0xFFA9B8FF;
                break;
            default:
                y[i] = -1.4f;
                vy[i] = 0.03f + random.nextFloat() * 0.05f;
                size[i] = 0.012f + random.nextFloat() * 0.025f;
                color[i] = 0x70FFFFFF;
        }
    }

    void party() {
        for (int i = 0; i < CONFETTI; i++) {
            float side = i % 2 == 0 ? -1 : 1;
            x[i] = side * 1.15f;
            y[i] = -0.9f;
            z[i] = 0.2f + random.nextFloat() * 0.6f;
            vx[i] = -side * (0.3f + random.nextFloat() * 1.5f);
            vy[i] = 2.4f + random.nextFloat() * 1.9f;
            vz[i] = (random.nextFloat() - 0.6f) * 0.8f;
            size[i] = 0.030f + random.nextFloat() * 0.022f;
            phase[i] = random.nextFloat() * 6.28f;
            life[i] = 1;
            color[i] = 0xFF000000 | PARTY[random.nextInt(PARTY.length)];
        }
    }

    /** @param right and up are the axes of the camera */
    void update(float dt, double time, float[] right, float[] up) {
        copy = (copy + 1) % COPIES;
        ByteBuffer p = positions[copy], c = colors[copy];
        p.clear();
        c.clear();
        for (int i = 0; i < COUNT; i++) {
            float shine = 1;
            float turn = phase[i], squash = 1;
            if (life[i] > 0) {
                x[i] += vx[i] * dt;
                y[i] += vy[i] * dt;
                z[i] += vz[i] * dt;
                if (i < CONFETTI) {
                    vy[i] -= 2.6f * dt;
                    vx[i] *= 1 - 1.3f * dt;
                    vy[i] = Math.max(vy[i], -0.9f);
                    turn += (float) time * 3;
                    squash = 0.25f + 0.75f * Math.abs((float) Math.sin(time * 6 + phase[i]));
                    if (y[i] < -1.9f) {
                        life[i] = 0;
                    }
                } else {
                    x[i] += (float) Math.sin(time * 0.8 + phase[i]) * 0.05f * dt;
                    if (kind.equals("petalos")) {
                        turn += (float) time * 0.8f;
                        squash = 0.35f + 0.65f * Math.abs((float) Math.sin(time * 1.4 + phase[i]));
                    } else {
                        shine = 0.45f + 0.55f * (float) Math.sin(time * 1.9 + phase[i] * 3);
                    }
                    if (y[i] < -1.9f || y[i] > 2.3f || Math.abs(x[i]) > 2.4f) {
                        spread(i);
                    }
                }
            }
            float s = life[i] > 0 ? size[i] : 0;
            float cs = (float) Math.cos(turn) * s, sn = (float) Math.sin(turn) * s;
            for (int k = 0; k < 4; k++) {
                float a = k == 0 || k == 3 ? -1 : 1, b = (k < 2 ? -1 : 1) * squash;
                float u = a * cs - b * sn, v = a * sn + b * cs;
                p.putFloat(x[i] + right[0] * u + up[0] * v).putFloat(y[i] + right[1] * u + up[1] * v)
                        .putFloat(z[i] + right[2] * u + up[2] * v);
                float[] l = Paint3.linear(color[i]);
                for (int q = 0; q < 3; q++) {
                    c.put((byte) Math.round(255 * l[q]));
                }
                c.put((byte) Math.round((color[i] >>> 24) * Math.max(0, shine)));
            }
        }
        p.flip();
        c.flip();
        vertices.setBufferAt(engine, 0, p);
        vertices.setBufferAt(engine, 3, c);
    }

    void destroy() {
        scene.removeEntity(entity);
        engine.destroyEntity(entity);
        EntityManager.get().destroy(entity);
        engine.destroyMaterialInstance(paint);
        engine.destroyVertexBuffer(vertices);
        engine.destroyIndexBuffer(indices);
    }
}
