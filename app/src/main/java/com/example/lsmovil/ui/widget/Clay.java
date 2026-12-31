package com.example.lsmovil.ui.widget;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.core.graphics.ColorUtils;

/**
 * Draws rounded bodies that look modeled in clay, lit from the upper left. Volume comes from
 * stacked strokes that get narrower and brighter, which works on every canvas and API level.
 */
final class Clay {
    private static final int MIN_LAYERS = 4;
    private static final int MAX_LAYERS = 11;
    /** How far the bright layers move toward the light, in radii. */
    private static final float LIGHT_X = -0.30f, LIGHT_Y = -0.36f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float flip = 1;

    Clay() {
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStyle(Paint.Style.STROKE);
    }

    /** The light stays on the left of the screen even when the canvas is mirrored. */
    void setMirrored(boolean mirrored) {
        flip = mirrored ? -1 : 1;
    }

    static int layers(float radius) {
        return Math.max(MIN_LAYERS, Math.min(MAX_LAYERS, Math.round(radius / 3.2f)));
    }

    /** Fraction of the radius that a layer covers, from 1 at the rim to a small highlight. */
    static float shrink(float k) {
        return 1 - 0.80f * k;
    }

    float shiftX(float k, float radius) {
        return LIGHT_X * flip * k * radius;
    }

    float shiftY(float k, float radius) {
        return LIGHT_Y * k * radius;
    }

    /** Color of a layer: shaded rim, the true color in the middle and a soft highlight. */
    static int tone(int base, float k) {
        if (k < 0.45f) {
            return ColorUtils.blendARGB(shade(base, 0.34f), base, k / 0.45f);
        }
        return ColorUtils.blendARGB(base, light(base), (k - 0.45f) / 0.55f);
    }

    /** Darker and a little more saturated, as in a real shadow. */
    static int shade(int color, float amount) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.min(1, hsv[1] * (1 + amount * 0.6f) + amount * 0.10f);
        hsv[2] *= 1 - amount;
        return Color.HSVToColor(hsv);
    }

    private static int light(int color) {
        return ColorUtils.blendARGB(color, Color.WHITE, 0.42f);
    }

    /**
     * A limb whose thickness and color change along the way.
     *
     * @param n     number of samples in the arrays
     * @param first first sample to draw
     */
    void tube(Canvas c, float[] x, float[] y, float[] r, int[] color, int first, int n) {
        float widest = 0;
        for (int i = first; i < n; i++) {
            widest = Math.max(widest, r[i]);
        }
        int layers = layers(widest);
        for (int l = 0; l < layers; l++) {
            float k = l / (layers - 1f), s = shrink(k);
            for (int i = first; i < n - 1; i++) {
                float radius = (r[i] + r[i + 1]) / 2;
                float dx = shiftX(k, radius), dy = shiftY(k, radius);
                paint.setStrokeWidth(radius * 2 * s);
                paint.setColor(tone(color[i], k));
                c.drawLine(x[i] + dx, y[i] + dy, x[i + 1] + dx, y[i + 1] + dy, paint);
            }
        }
    }

    /** The same limb in one flat color, a little wider: separates it from what is behind. */
    void rim(Canvas c, float[] x, float[] y, float[] r, int first, int n, float extra, int color) {
        paint.setColor(color);
        for (int i = first; i < n - 1; i++) {
            paint.setStrokeWidth(r[i] + r[i + 1] + extra * 2);
            c.drawLine(x[i], y[i], x[i + 1], y[i + 1], paint);
        }
    }

    /** A straight limb with round ends that gets thinner toward b. */
    void limb(Canvas c, float ax, float ay, float ra, float bx, float by, float rb, int color) {
        float dx = bx - ax, dy = by - ay;
        float l = Math.max(1e-3f, (float) Math.hypot(dx, dy));
        float nx = -dy / l, ny = dx / l;
        int layers = layers(Math.max(ra, rb)) + 1;
        fill.setStyle(Paint.Style.FILL);
        for (int i = 0; i < layers; i++) {
            float k = i / (layers - 1f), s = shrink(k), a = ra * s, b = rb * s;
            fill.setColor(tone(color, k));
            path.rewind();
            path.moveTo(ax + nx * a, ay + ny * a);
            path.lineTo(bx + nx * b, by + ny * b);
            path.lineTo(bx - nx * b, by - ny * b);
            path.lineTo(ax - nx * a, ay - ny * a);
            path.close();
            c.save();
            c.translate(shiftX(k, (ra + rb) / 2), shiftY(k, (ra + rb) / 2));
            c.drawPath(path, fill);
            c.drawCircle(ax, ay, a, fill);
            c.drawCircle(bx, by, b, fill);
            c.restore();
        }
    }
}
