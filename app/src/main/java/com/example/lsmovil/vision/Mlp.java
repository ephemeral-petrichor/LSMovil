package com.example.lsmovil.vision;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Small neural network evaluated in plain Java. It runs in well under a millisecond. */
public final class Mlp {
    static final int MAGIC = 0x4C534D31;

    public final String[] classes;
    private final float[] mean;
    private final float[] std;
    private final float[][] weights;
    private final float[][] bias;

    private Mlp(String[] classes, float[] mean, float[] std, float[][] weights, float[][] bias) {
        this.classes = classes;
        this.mean = mean;
        this.std = std;
        this.weights = weights;
        this.bias = bias;
    }

    public static Mlp parse(byte[] data) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        try {
            if (b.getInt() != MAGIC) {
                throw new IOException("Not a model file");
            }
            String[] classes = new String[b.getInt()];
            for (int i = 0; i < classes.length; i++) {
                byte[] name = new byte[b.getShort()];
                b.get(name);
                classes[i] = new String(name, StandardCharsets.UTF_8);
            }
            int in = b.getInt();
            float[] mean = floats(b, in);
            float[] std = floats(b, in);
            int layers = b.getInt();
            float[][] w = new float[layers][];
            float[][] bias = new float[layers][];
            int width = in;
            for (int l = 0; l < layers; l++) {
                int li = b.getInt(), lo = b.getInt();
                if (li != width) {
                    throw new IOException("Layer " + l + " expects " + li + " inputs, got " + width);
                }
                w[l] = floats(b, li * lo);
                bias[l] = floats(b, lo);
                width = lo;
            }
            if (width != classes.length) {
                throw new IOException("Output size does not match the classes");
            }
            return new Mlp(classes, mean, std, w, bias);
        } catch (BufferUnderflowException e) {
            throw new IOException("Truncated model file", e);
        }
    }

    private static float[] floats(ByteBuffer b, int n) {
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            out[i] = b.getFloat();
        }
        return out;
    }

    public int inputs() {
        return mean.length;
    }

    /** Probability of each class. */
    public float[] predict(float[] x) {
        float[] v = new float[x.length];
        for (int i = 0; i < v.length; i++) {
            v[i] = (x[i] - mean[i]) / std[i];
        }
        for (int l = 0; l < weights.length; l++) {
            float[] out = bias[l].clone();
            float[] w = weights[l];
            for (int i = 0; i < v.length; i++) {
                float vi = v[i];
                if (vi == 0) {
                    continue;
                }
                int row = i * out.length;
                for (int o = 0; o < out.length; o++) {
                    out[o] += vi * w[row + o];
                }
            }
            if (l < weights.length - 1) {
                for (int o = 0; o < out.length; o++) {
                    out[o] = Math.max(0, out[o]);
                }
            }
            v = out;
        }
        return softmax(v);
    }

    private static float[] softmax(float[] v) {
        float max = Float.NEGATIVE_INFINITY;
        for (float a : v) {
            max = Math.max(max, a);
        }
        float sum = 0;
        for (int i = 0; i < v.length; i++) {
            v[i] = (float) Math.exp(v[i] - max);
            sum += v[i];
        }
        for (int i = 0; i < v.length; i++) {
            v[i] /= sum;
        }
        return v;
    }
}
