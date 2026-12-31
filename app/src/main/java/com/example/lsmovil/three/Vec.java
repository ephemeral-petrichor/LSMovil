package com.example.lsmovil.three;

/** Small vector and matrix helpers. Matrices are 4x4, by columns, inside larger arrays. */
final class Vec {
    private Vec() {
    }

    static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static void cross(float[] out, float[] a, float[] b) {
        float x = a[1] * b[2] - a[2] * b[1], y = a[2] * b[0] - a[0] * b[2], z = a[0] * b[1] - a[1] * b[0];
        out[0] = x;
        out[1] = y;
        out[2] = z;
    }

    static void scale(float[] v, float k) {
        v[0] *= k;
        v[1] *= k;
        v[2] *= k;
    }

    static float normalize(float[] v) {
        float n = (float) Math.sqrt(dot(v, v));
        if (n > 1e-7f) {
            v[0] /= n;
            v[1] /= n;
            v[2] /= n;
        }
        return n;
    }

    static void sub(float[] out, float[] p, int a, int b) {
        for (int i = 0; i < 3; i++) {
            out[i] = p[a * 3 + i] - p[b * 3 + i];
        }
    }

    /** 3x3 product by columns: out = a * b. */
    static void mul3(float[] out, float[] a, float[] b) {
        float[] r = new float[9];
        for (int c = 0; c < 3; c++) {
            for (int k = 0; k < 3; k++) {
                r[c * 3 + k] = a[k] * b[c * 3] + a[3 + k] * b[c * 3 + 1] + a[6 + k] * b[c * 3 + 2];
            }
        }
        System.arraycopy(r, 0, out, 0, 9);
    }

    static void apply3(float[] out, float[] m, float[] v) {
        float x = v[0], y = v[1], z = v[2];
        for (int k = 0; k < 3; k++) {
            out[k] = m[k] * x + m[3 + k] * y + m[6 + k] * z;
        }
    }

    /** The shortest rotation that takes the unit vector a to b. */
    static void between(float[] out, float[] a, float[] b) {
        float[] v = new float[3];
        cross(v, a, b);
        float c = dot(a, b);
        if (c < -0.9999f) {
            // Opposite: any axis across works.
            float[] axis = Math.abs(a[0]) < 0.8f ? new float[]{1, 0, 0} : new float[]{0, 1, 0};
            cross(v, a, axis);
            normalize(v);
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) {
                    out[j * 3 + i] = 2 * v[i] * v[j] - (i == j ? 1 : 0);
                }
            }
            return;
        }
        float k = 1 / (1 + c);
        out[0] = c + k * v[0] * v[0];
        out[1] = k * v[0] * v[1] + v[2];
        out[2] = k * v[0] * v[2] - v[1];
        out[3] = k * v[0] * v[1] - v[2];
        out[4] = c + k * v[1] * v[1];
        out[5] = k * v[1] * v[2] + v[0];
        out[6] = k * v[0] * v[2] + v[1];
        out[7] = k * v[1] * v[2] - v[0];
        out[8] = c + k * v[2] * v[2];
    }

    /** Rotation around a unit vector. */
    static void around(float[] out, float[] axis, float angle) {
        float s = (float) Math.sin(angle), c = (float) Math.cos(angle), x = axis[0], y = axis[1], z = axis[2], k = 1 - c;
        out[0] = c + k * x * x;
        out[1] = k * x * y + s * z;
        out[2] = k * x * z - s * y;
        out[3] = k * x * y - s * z;
        out[4] = c + k * y * y;
        out[5] = k * y * z + s * x;
        out[6] = k * x * z + s * y;
        out[7] = k * y * z - s * x;
        out[8] = c + k * z * z;
    }

    /** Rotation as a quaternion: x, y, z, w. */
    static float[] quaternion(float[] m) {
        float xx = m[0], yy = m[4], zz = m[8];
        float[] q = xx + yy + zz > 0 ? new float[]{m[5] - m[7], m[6] - m[2], m[1] - m[3], 1 + xx + yy + zz}
                : xx > yy && xx > zz ? new float[]{1 + xx - yy - zz, m[1] + m[3], m[2] + m[6], m[5] - m[7]}
                : yy > zz ? new float[]{m[1] + m[3], 1 - xx + yy - zz, m[5] + m[7], m[6] - m[2]}
                : new float[]{m[2] + m[6], m[5] + m[7], 1 - xx - yy + zz, m[1] - m[3]};
        float n = (float) Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        for (int i = 0; i < 4; i++) {
            q[i] /= n;
        }
        return q;
    }

    /** Turns from a to b by the shortest way. All are 3x3 rotations by columns. */
    static void turn(float[] out, float[] a, float[] b, float t) {
        float[] p = quaternion(a), q = quaternion(b);
        float c = p[0] * q[0] + p[1] * q[1] + p[2] * q[2] + p[3] * q[3], s = c < 0 ? -1 : 1;
        double angle = Math.acos(Math.min(1, Math.abs(c)));
        float u = 1 - t, v = t;
        if (angle > 1e-3) {
            u = (float) (Math.sin(angle * (1 - t)) / Math.sin(angle));
            v = (float) (Math.sin(angle * t) / Math.sin(angle));
        }
        float x = p[0] * u + q[0] * v * s, y = p[1] * u + q[1] * v * s, z = p[2] * u + q[2] * v * s, w = p[3] * u + q[3] * v * s;
        out[0] = 1 - 2 * (y * y + z * z);
        out[1] = 2 * (x * y + z * w);
        out[2] = 2 * (x * z - y * w);
        out[3] = 2 * (x * y - z * w);
        out[4] = 1 - 2 * (x * x + z * z);
        out[5] = 2 * (y * z + x * w);
        out[6] = 2 * (x * z + y * w);
        out[7] = 2 * (y * z - x * w);
        out[8] = 1 - 2 * (x * x + y * y);
    }

    /** Rotation around y, then x, then z. */
    static void euler(float[] out, float yaw, float pitch, float roll) {
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        float cx = (float) Math.cos(pitch), sx = (float) Math.sin(pitch);
        float cz = (float) Math.cos(roll), sz = (float) Math.sin(roll);
        float[] y = {cy, 0, -sy, 0, 1, 0, sy, 0, cy};
        float[] x = {1, 0, 0, 0, cx, sx, 0, -sx, cx};
        float[] z = {cz, sz, 0, -sz, cz, 0, 0, 0, 1};
        mul3(out, y, x);
        mul3(out, out, z);
    }

    /** Writes a 4x4 matrix from a rotation and a place. */
    static void put(float[] out, int at, float[] r, float x, float y, float z) {
        for (int c = 0; c < 3; c++) {
            for (int k = 0; k < 3; k++) {
                out[at + c * 4 + k] = r[c * 3 + k];
            }
            out[at + c * 4 + 3] = 0;
        }
        out[at + 12] = x;
        out[at + 13] = y;
        out[at + 14] = z;
        out[at + 15] = 1;
    }

    static float smooth(float a, float b, float x) {
        float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }
}
