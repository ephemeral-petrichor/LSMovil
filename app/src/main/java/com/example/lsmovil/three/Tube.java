package com.example.lsmovil.three;

import android.os.Handler;
import android.os.Looper;

import com.google.android.filament.Engine;
import com.google.android.filament.IndexBuffer;
import com.google.android.filament.VertexBuffer;
import com.google.android.filament.VertexBuffer.AttributeType;
import com.google.android.filament.VertexBuffer.VertexAttribute;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;

/** A sleeve that bends with the arm. It is built again for every frame, so elbows stay round. */
final class Tube {
    private static final int RINGS = 84, SIDES = 44, COUNT = RINGS * (SIDES + 1);
    /** The last rings turn around the edge and go back inside, so the cuff is open and has thickness. */
    private static final int INNER = 7;
    /** How wide it is. The cuff does not change, because it follows the wrist. */
    float width = 1;
    private static final float[] BACK = {0.0015f, 0.004f, 0.004f, 0f, -0.012f, -0.035f, -0.065f};
    private static final float[] TIGHT = {0.995f, 0.975f, 0.94f, 0.915f, 0.90f, 0.89f, 0.88f};
    /** Wrists are wide and flat. */
    private static final float WIDE = 0.17f, FLAT = 0.03f;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    final VertexBuffer vertices;
    final IndexBuffer indices;
    /** Positions and tangents that the driver has finished reading. How many are waiting depends on the phone. */
    private final ArrayDeque<ByteBuffer[]> free = new ArrayDeque<>();
    private final float[] path = new float[RINGS * 3], ring = new float[COUNT * 3];
    private static final float[] COS = new float[SIDES + 1], SIN = new float[SIDES + 1];

    static {
        for (int k = 0; k <= SIDES; k++) {
            COS[k] = (float) Math.cos(2 * Math.PI * k / SIDES);
            SIN[k] = (float) Math.sin(2 * Math.PI * k / SIDES);
        }
    }

    Tube(Engine e) {
        vertices = new VertexBuffer.Builder().vertexCount(COUNT).bufferCount(3)
                .attribute(VertexAttribute.POSITION, 0, AttributeType.FLOAT3)
                .attribute(VertexAttribute.TANGENTS, 1, AttributeType.SHORT4).normalized(VertexAttribute.TANGENTS)
                .attribute(VertexAttribute.COLOR, 2, AttributeType.UBYTE4).normalized(VertexAttribute.COLOR)
                .build(e);
        ByteBuffer color = bytes(COUNT * 4);
        for (int i = 0; i < RINGS; i++) {
            float t = along(i);
            // The armpit and the inside of the cuff see little light.
            float open = 0.72f + 0.28f * Vec.smooth(0.02f, 0.25f, t);
            open *= 1 - 0.75f * Vec.smooth(RINGS - INNER, RINGS - 2, i);
            for (int k = 0; k <= SIDES; k++) {
                color.put((byte) Math.round(255f * k / SIDES)).put((byte) Math.round(255 * t))
                        .put((byte) Math.round(255 * open)).put((byte) 0);
            }
        }
        color.flip();
        vertices.setBufferAt(e, 2, color);
        ByteBuffer tri = bytes((RINGS - 1) * SIDES * 12);
        for (int i = 0; i < RINGS - 1; i++) {
            for (int k = 0; k < SIDES; k++) {
                int a = i * (SIDES + 1) + k, b = a + SIDES + 1;
                for (int v : new int[]{a, a + 1, b + 1, a, b + 1, b}) {
                    tri.putShort((short) v);
                }
            }
        }
        tri.flip();
        indices = new IndexBuffer.Builder().indexCount((RINGS - 1) * SIDES * 6)
                .bufferType(IndexBuffer.Builder.IndexType.USHORT).build(e);
        indices.setBuffer(e, tri);
    }

    private static ByteBuffer bytes(int n) {
        return ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());
    }

    /** Place of a ring between the shoulder (0) and the edge of the cuff (1). */
    private static float along(int ring) {
        return Math.min(1, ring / (RINGS - 1f - INNER));
    }

    /** Thickness from the shoulder to the wrist, with a cuff at the end. */
    private static float sleeve(float t) {
        float r = 0.168f - 0.060f * Vec.smooth(0.06f, 0.50f, t) - 0.012f * Vec.smooth(0.5f, 1f, t);
        // A knitted cuff holds the sleeve, which falls over it a little.
        float cuff = Vec.smooth(0.918f, 0.930f, t), over = (float) Math.exp(-sq((t - 0.895f) / 0.022f));
        // It begins thin inside the trunk and grows into the shoulder.
        float x = 1 - Math.min(1, t / 0.10f);
        r *= (float) Math.sqrt(1 - 0.80f * x * x);
        return r + 0.012f * over + 0.004f * cuff + 0.004f * Vec.smooth(0.97f, 1f, t);
    }

    /**
     * @param root where the sleeve begins, inside the trunk
     * @param palm direction from one side of the wrist to the other
     */
    void bend(Engine e, float[] root, float[] a, float[] m, float[] b, float[] palm) {
        float[] fore = {b[0] - m[0], b[1] - m[1], b[2] - m[2]}, first = {m[0] - a[0], m[1] - a[1], m[2] - a[2]};
        Vec.normalize(fore);
        Vec.normalize(first);
        // How much the elbow is closed: from 0, straight, to 1.
        float closed = Vec.smooth(0.95f, -0.45f, Vec.dot(fore, first));
        // Straight parts with a round corner at the elbow.
        for (int i = 0; i < RINGS; i++) {
            float t = along(i);
            float k = Vec.smooth(0.5f - 0.17f, 0.5f + 0.17f, t);
            float up = Math.min(1, t * 2), low = Math.max(0, t * 2 - 1);
            float inner = i < RINGS - INNER ? 0 : BACK[i - (RINGS - INNER)];
            // From the collarbone it turns down over the shoulder.
            float start = sq(1 - Math.min(1, t / 0.20f));
            for (int c = 0; c < 3; c++) {
                float p0 = a[c] + (m[c] - a[c]) * up, p1 = m[c] + (b[c] - m[c]) * low;
                float corner = 0.25f * (a[c] + 2 * m[c] + b[c]);
                float near = (float) Math.exp(-sq((t - 0.5f) / 0.085f));
                path[i * 3 + c] = p0 + (p1 - p0) * k + (corner - m[c]) * near * 0.38f + fore[c] * inner
                        + (root[c] - a[c]) * start;
            }
        }
        ByteBuffer[] pair = free.isEmpty() ? new ByteBuffer[]{bytes(COUNT * 12), bytes(COUNT * 8)} : free.poll();
        ByteBuffer pos = pair[0], tan = pair[1];
        pos.clear();
        tan.clear();
        float[] d = new float[3], side = new float[3], out = new float[3], last = new float[3];
        for (int i = 0; i < RINGS; i++) {
            boolean inside = i >= RINGS - INNER;
            if (inside) {
                System.arraycopy(fore, 0, d, 0, 3);
            } else {
                Vec.sub(d, path, Math.min(RINGS - 1 - INNER, i + 1), Math.max(0, i - 1));
                Vec.normalize(d);
            }
            if (i == 0) {
                float[] helper = Math.abs(d[2]) < 0.9f ? new float[]{0, 0, 1} : new float[]{0, 1, 0};
                Vec.cross(side, helper, d);
            } else {
                // Carry the frame along the path instead of building a new one that could spin.
                float k = Vec.dot(last, d);
                for (int c = 0; c < 3; c++) {
                    side[c] = last[c] - d[c] * k;
                }
            }
            Vec.normalize(side);
            System.arraycopy(side, 0, last, 0, 3);
            Vec.cross(out, d, side);
            float t = along(i), r = sleeve(t) * (1 + (width - 1) * (1 - Vec.smooth(0.70f, 0.9f, t))) * (inside ? TIGHT[i - (RINGS - INNER)] : 1);
            float oval = Vec.smooth(0.72f, 0.96f, t);
            for (int k = 0; k <= SIDES; k++) {
                float cw = COS[k], sw = SIN[k];
                float flat = 0, into = 0;
                for (int c = 0; c < 3; c++) {
                    float dir = side[c] * cw + out[c] * sw;
                    flat += dir * palm[c];
                    // Where the elbow folds, the cloth has nowhere to go.
                    into += dir * (fore[c] - first[c]);
                }
                float w = r * (1 + oval * ((WIDE + FLAT) * flat * flat - FLAT)) + (inside ? 0 : folds(t, cw, sw, into, closed));
                for (int c = 0; c < 3; c++) {
                    ring[(i * (SIDES + 1) + k) * 3 + c] = path[i * 3 + c] + (side[c] * cw + out[c] * sw) * w;
                }
            }
        }
        // Real normals, so that every fold catches the light.
        float[] u = new float[3], v = new float[3], n = new float[3], q = new float[4];
        for (int i = 0; i < RINGS; i++) {
            int i0 = Math.max(0, i - 1), i1 = Math.min(RINGS - 1, i + 1);
            for (int k = 0; k <= SIDES; k++) {
                int k0 = k == 0 ? SIDES - 1 : k - 1, k1 = k == SIDES ? 1 : k + 1;
                int row = i * (SIDES + 1);
                Vec.sub(u, ring, row + k1, row + k0);
                Vec.sub(v, ring, i1 * (SIDES + 1) + k, i0 * (SIDES + 1) + k);
                Vec.cross(n, u, v);
                Vec.normalize(n);
                Vec.normalize(v);
                for (int c = 0; c < 3; c++) {
                    pos.putFloat(ring[(row + k) * 3 + c]);
                }
                frame(q, n, v);
                for (float x : q) {
                    tan.putShort((short) Math.round(x * 32767));
                }
            }
        }
        pos.flip();
        tan.flip();
        vertices.setBufferAt(e, 0, pos);
        // They are read in order, so the end of the second one is the end of both.
        vertices.setBufferAt(e, 1, tan, 0, 0, MAIN, () -> free.add(pair));
    }

    /**
     * Folds of the cloth.
     *
     * @param into   from the outside of the elbow (negative) to the inside (positive)
     * @param closed how much the elbow is bent
     */
    private static float folds(float t, float cw, float sw, float into, float closed) {
        float elbow = (float) Math.exp(-sq((t - 0.5f) / 0.11f)), inside = Vec.smooth(-0.2f, 1.1f, into);
        // Deep and close together inside the elbow, almost nothing outside.
        float f = elbow * (0.0030f + 0.0120f * closed * inside) * (float) Math.sin(t * 118 + 1.6f * cw + 0.7f * sw);
        // Long ones that turn around the arm, and the cloth that gathers over the cuff.
        f += 0.0042f * Vec.smooth(0.10f, 0.25f, t) * (1 - Vec.smooth(0.72f, 0.86f, t))
                * (float) Math.sin(t * 31 + 2.1f * cw - 1.3f * sw) * (0.6f + 0.4f * (float) Math.sin(t * 13 + 3 * sw));
        f += 0.0050f * Vec.smooth(0.70f, 0.86f, t) * (1 - Vec.smooth(0.900f, 0.918f, t))
                * (float) Math.sin(t * 160 + 2.4f * cw + 1.1f * sw);
        return f;
    }

    /** Quaternion of the frame with this normal, with w positive as Filament expects. */
    static void frame(float[] q, float[] n, float[] along) {
        float[] t = new float[3], b = new float[3];
        Vec.cross(b, n, along);
        Vec.normalize(b);
        Vec.cross(t, b, n);
        float m00 = t[0], m10 = t[1], m20 = t[2], m01 = b[0], m11 = b[1], m21 = b[2];
        float m02 = n[0], m12 = n[1], m22 = n[2];
        float tr = m00 + m11 + m22;
        float s;
        if (tr > 0) {
            s = (float) Math.sqrt(tr + 1) * 2;
            set(q, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, s / 4);
        } else if (m00 > m11 && m00 > m22) {
            s = (float) Math.sqrt(1 + m00 - m11 - m22) * 2;
            set(q, s / 4, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s);
        } else if (m11 > m22) {
            s = (float) Math.sqrt(1 + m11 - m00 - m22) * 2;
            set(q, (m01 + m10) / s, s / 4, (m12 + m21) / s, (m02 - m20) / s);
        } else {
            s = (float) Math.sqrt(1 + m22 - m00 - m11) * 2;
            set(q, (m02 + m20) / s, (m12 + m21) / s, s / 4, (m10 - m01) / s);
        }
    }

    private static void set(float[] q, float x, float y, float z, float w) {
        float s = w < 0 ? -1 : 1;
        q[0] = x * s;
        q[1] = y * s;
        q[2] = z * s;
        q[3] = Math.max(w * s, 1 / 32767f);
    }

    private static float sq(float x) {
        return x * x;
    }

    void destroy(Engine e) {
        e.destroyVertexBuffer(vertices);
        e.destroyIndexBuffer(indices);
    }
}
