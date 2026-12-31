package com.example.lsmovil.vision;

import java.util.Arrays;
import java.util.List;

/**
 * Turns landmarks into model input. The order and the constants must match the training code
 * described in docs/MODELO.md. The parity tests compare both.
 */
public final class Features {
    /** Angles: first point, vertex, last point. */
    private static final int[][] ANGLES = {
            {0, 1, 2}, {1, 2, 3}, {2, 3, 4}, {0, 5, 6}, {5, 6, 7}, {6, 7, 8}, {0, 9, 10}, {9, 10, 11},
            {10, 11, 12}, {0, 13, 14}, {13, 14, 15}, {14, 15, 16}, {0, 17, 18}, {17, 18, 19}, {18, 19, 20}};
    private static final int[][] DISTANCES = {
            {4, 5}, {4, 6}, {4, 9}, {4, 10}, {4, 13}, {4, 14}, {4, 17}, {4, 8}, {4, 12}, {4, 16}, {4, 20},
            {8, 12}, {12, 16}, {16, 20}, {7, 11}, {6, 10}, {8, 5}, {12, 9}, {16, 13}, {20, 17},
            {8, 0}, {12, 0}, {16, 0}, {20, 0}};
    /** Finger crossing, measured along the axis from index to pinky. */
    private static final int[][] SIDEWAYS = {{12, 8}, {11, 7}, {10, 6}, {9, 5}, {4, 5}, {4, 9}};
    private static final int[][] DEPTHS = {{12, 8}, {11, 7}, {4, 6}, {4, 10}};
    /** Steps of the movement whose full shape is given to the model. */
    private static final int[] SHAPES = {0, 3, 6, 9, 12, 15};
    private static final double EPS = 1e-6;
    private static final int COORDS = VisionConfig.LANDMARKS * 3;

    private Features() {
    }

    /** Right-hand landmarks relative to the wrist, in pixels. */
    private static double[] relative(HandFrame f) {
        double[] p = new double[COORDS];
        for (int i = 0; i < VisionConfig.LANDMARKS; i++) {
            p[i * 3] = f.x(i) - f.x(0);
            p[i * 3 + 1] = f.y(i) - f.y(0);
            p[i * 3 + 2] = f.z(i) - f.z(0);
        }
        return p;
    }

    private static double reach(double[] p) {
        double max = 0;
        for (int i = 0; i < p.length; i += 3) {
            max = Math.max(max, Math.hypot(p[i], p[i + 1]));
        }
        return max;
    }

    private static double cosine(double[] p, int[] t) {
        double dot = 0, a = 0, b = 0;
        for (int c = 0; c < 3; c++) {
            double u = p[t[0] * 3 + c] - p[t[1] * 3 + c], v = p[t[2] * 3 + c] - p[t[1] * 3 + c];
            dot += u * v;
            a += u * u;
            b += v * v;
        }
        return dot / (Math.sqrt(a) * Math.sqrt(b) + EPS);
    }

    public static float[] still(HandFrame f) {
        double[] p = relative(f);
        double s = Math.max(EPS, reach(p));
        for (int i = 0; i < p.length; i++) {
            p[i] /= s;
        }
        float[] out = new float[VisionConfig.STATIC_FEATURES];
        int n = 0;
        for (double v : p) {
            out[n++] = (float) v;
        }
        for (int[] t : ANGLES) {
            out[n++] = (float) cosine(p, t);
        }
        for (int axes = 3; axes >= 2; axes--) {
            for (int[] d : DISTANCES) {
                double sum = 0;
                for (int c = 0; c < axes; c++) {
                    double v = p[d[0] * 3 + c] - p[d[1] * 3 + c];
                    sum += v * v;
                }
                out[n++] = (float) Math.sqrt(sum);
            }
        }
        double ex = p[17 * 3] - p[5 * 3], ey = p[17 * 3 + 1] - p[5 * 3 + 1];
        double width = Math.hypot(ex, ey) + EPS;
        for (int[] d : SIDEWAYS) {
            out[n++] = (float) (((p[d[0] * 3] - p[d[1] * 3]) * ex
                    + (p[d[0] * 3 + 1] - p[d[1] * 3 + 1]) * ey) / width);
        }
        for (int[] d : DEPTHS) {
            out[n++] = (float) (p[d[0] * 3 + 2] - p[d[1] * 3 + 2]);
        }
        int a = 5 * 3, b = 17 * 3;
        double nx = p[a + 1] * p[b + 2] - p[a + 2] * p[b + 1];
        double ny = p[a + 2] * p[b] - p[a] * p[b + 2];
        double nz = p[a] * p[b + 1] - p[a + 1] * p[b];
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz) + EPS;
        out[n++] = (float) (nx / length);
        out[n++] = (float) (ny / length);
        out[n] = (float) (nz / length);
        return out;
    }

    /** Absolute right-hand landmarks at evenly spaced times, first and last frame included. */
    private static double[][] resample(List<HandFrame> frames) {
        int n = frames.size(), steps = VisionConfig.MOTION_STEPS;
        double t0 = frames.get(0).timeMs, t1 = frames.get(n - 1).timeMs;
        double[][] out = new double[steps][COORDS];
        int j = 0;
        for (int t = 0; t < steps; t++) {
            // Double: phone uptimes do not fit in a float without losing milliseconds.
            double when = t0 + (t1 - t0) * t / (steps - 1);
            while (j < n - 2 && frames.get(j + 1).timeMs < when) {
                j++;
            }
            HandFrame a = frames.get(j), b = frames.get(Math.min(j + 1, n - 1));
            double span = b.timeMs - a.timeMs;
            double w = span <= 0 ? 0 : Math.max(0, Math.min(1, (when - a.timeMs) / span));
            for (int i = 0; i < VisionConfig.LANDMARKS; i++) {
                out[t][i * 3] = a.x(i) + (b.x(i) - a.x(i)) * w;
                out[t][i * 3 + 1] = a.y(i) + (b.y(i) - a.y(i)) * w;
                out[t][i * 3 + 2] = a.z(i) + (b.z(i) - a.z(i)) * w;
            }
        }
        return out;
    }

    /** @param frames a window of the hand history, oldest first */
    public static float[] motion(List<HandFrame> frames) {
        int steps = VisionConfig.MOTION_STEPS;
        double[][] s = resample(frames);
        double[][] h = new double[steps][COORDS];
        double[][] angles = new double[steps][ANGLES.length];
        double[] reach = new double[steps];
        for (int t = 0; t < steps; t++) {
            for (int i = 0; i < COORDS; i++) {
                h[t][i] = s[t][i] - s[t][i % 3];
            }
            reach[t] = reach(h[t]);
            for (int k = 0; k < ANGLES.length; k++) {
                angles[t][k] = cosine(s[t], ANGLES[k]);
            }
        }
        Arrays.sort(reach);
        double size = Math.max(EPS, (reach[steps / 2 - 1] + reach[steps / 2]) / 2);
        for (double[] row : h) {
            for (int i = 0; i < COORDS; i++) {
                row[i] /= size;
            }
        }
        float[] out = new float[VisionConfig.MOTION_FEATURES];
        double[] meanShape = mean(h);
        int n = put(out, 0, meanShape, 1);
        n = put(out, n, deviation(h, meanShape), 3);
        double[] change = new double[COORDS];
        for (int t = 0; t < steps - 1; t++) {
            for (int i = 0; i < COORDS; i++) {
                change[i] += Math.abs(h[t + 1][i] - h[t][i]) / (steps - 1);
            }
        }
        n = put(out, n, change, 8);
        double[] meanAngles = mean(angles);
        n = put(out, n, meanAngles, 1);
        n = put(out, n, deviation(angles, meanAngles), 3);
        double[] center = mean(s);
        for (int t = 0; t < steps; t++) {
            out[n++] = (float) ((s[t][0] - center[0]) / size * 2);
            out[n++] = (float) ((s[t][1] - center[1]) / size * 2);
        }
        for (int t : SHAPES) {
            for (int i = 0; i < COORDS; i++) {
                out[n++] = (float) (h[t][i] - meanShape[i]);
            }
        }
        return out;
    }

    private static int put(float[] out, int at, double[] values, double scale) {
        for (double v : values) {
            out[at++] = (float) (v * scale);
        }
        return at;
    }

    private static double[] mean(double[][] rows) {
        double[] out = new double[rows[0].length];
        for (double[] row : rows) {
            for (int i = 0; i < out.length; i++) {
                out[i] += row[i] / rows.length;
            }
        }
        return out;
    }

    private static double[] deviation(double[][] rows, double[] mean) {
        double[] out = new double[mean.length];
        for (double[] row : rows) {
            for (int i = 0; i < out.length; i++) {
                out[i] += (row[i] - mean[i]) * (row[i] - mean[i]) / rows.length;
            }
        }
        for (int i = 0; i < out.length; i++) {
            out[i] = Math.sqrt(out[i]);
        }
        return out;
    }
}
