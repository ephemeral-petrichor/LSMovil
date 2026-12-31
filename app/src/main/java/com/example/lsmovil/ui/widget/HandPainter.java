package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.example.lsmovil.R;
import com.example.lsmovil.vision.Finger;

/**
 * Models a hand from 21 landmarks. Every finger keeps its color in the whole app, and parts are
 * painted from far to near so that folded and crossed fingers read correctly. Nails and creases
 * tell the back from the palm, which changes the meaning of several signs.
 */
public final class HandPainter {
    private static final int PALM = 5;
    private static final int STEPS = 4;
    private static final int SAMPLES = STEPS * 3 + 1;
    /** Radius at each joint, in palm widths. */
    private static final float[][] RADII = {
            {0.200f, 0.172f, 0.155f, 0.128f},
            {0.158f, 0.142f, 0.128f, 0.108f},
            {0.160f, 0.146f, 0.132f, 0.111f},
            {0.156f, 0.140f, 0.127f, 0.107f},
            {0.142f, 0.122f, 0.110f, 0.094f}};

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint solid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final Clay clay = new Clay();
    private final int[] fingerColors = new int[5];
    private static final float LARGE_DP = 60;
    private final int palmColor;
    private final float dp;
    private int gapColor;

    private final float[] depth = new float[6];
    private final int[] order = new int[6];
    private final float[] sx = new float[SAMPLES], sy = new float[SAMPLES], sr = new float[SAMPLES];
    private final int[] sc = new int[SAMPLES];
    /** Direction that the back of the hand faces, and the axis from the index to the pinky. */
    private final float[] back = new float[3], side = new float[3];
    private final float[] dir = new float[3], normal = new float[3];
    private float sign;
    private float plump = 1;

    public HandPainter(Context c) {
        dp = c.getResources().getDisplayMetrics().density;
        int[] ids = {R.color.finger_thumb, R.color.finger_index, R.color.finger_middle,
                R.color.finger_ring, R.color.finger_pinky};
        for (int i = 0; i < 5; i++) {
            fingerColors[i] = ContextCompat.getColor(c, ids[i]);
        }
        palmColor = ContextCompat.getColor(c, R.color.hand);
        gapColor = ContextCompat.getColor(c, R.color.stage);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Color of the thin line that separates overlapping parts: the background. */
    public void setGapColor(int color) {
        gapColor = color;
    }

    public void setMirrored(boolean mirrored) {
        clay.setMirrored(mirrored);
    }

    /** Width of the hand in pixels, stable while it turns. */
    public static float palm(float[] p) {
        // Foreshortening hides the palm width when the hand is on its side, so use the larger clue.
        return Math.max(distance(p, 5, 17), 0.62f * distance(p, 0, 9));
    }

    /**
     * @param p     21 xyz points already in view pixels, smaller z is closer
     * @param right whether these points belong to a right hand, before any mirroring of the canvas
     * @param wrist draws a forearm that fades out so a lone hand does not float
     */
    public void draw(Canvas canvas, float[] p, boolean right, boolean wrist) {
        float palm = palm(p);
        float gap = Math.max(1f, palm * 0.028f);
        // Small hands get thicker fingers, or their colors would be hard to tell apart.
        plump = 1 + 0.22f * Math.max(0, Math.min(1, (LARGE_DP - palm / dp) / LARGE_DP));
        sign = right ? 1 : -1;
        minus(p, 17, 5, side);
        minus(p, 9, 0, dir);
        cross(side, dir, back);
        scale(back, sign);

        for (Finger f : Finger.values()) {
            int b = f.base;
            depth[f.ordinal()] = (p[(b + 1) * 3 + 2] + p[(b + 2) * 3 + 2] + p[(b + 3) * 3 + 2]) / 3;
        }
        depth[PALM] = (p[2] + p[5 * 3 + 2] + p[9 * 3 + 2] + p[13 * 3 + 2] + p[17 * 3 + 2]) / 5;
        sortParts(p, palm * 0.30f);

        if (wrist) {
            drawForearm(canvas, p, palm);
        }
        for (int part : order) {
            if (part == PALM) {
                drawPalm(canvas, p, palm, gap);
            } else {
                drawFinger(canvas, p, Finger.values()[part], palm, gap);
            }
        }
    }

    // Paint order

    /**
     * Paint order, far to near. The average depth of a finger is not enough: in S the thumb
     * crosses in front of the fist and in T it goes behind the index, and that is the whole
     * difference. So fingers that overlap are compared exactly where they overlap.
     */
    private void sortParts(float[] p, float width) {
        float[][] nearer = new float[5][5];
        for (int a = 0; a < 5; a++) {
            for (int b = a + 1; b < 5; b++) {
                nearer[a][b] = overlapDepth(p, Finger.values()[a].base, Finger.values()[b].base, width);
                nearer[b][a] = -nearer[a][b];
            }
        }
        boolean[] placed = new boolean[6];
        for (int n = 0; n < 6; n++) {
            int pick = -1, farthest = -1;
            for (int a = 0; a < 6; a++) {
                if (placed[a]) {
                    continue;
                }
                if (farthest < 0 || depth[a] > depth[farthest]) {
                    farthest = a;
                }
                boolean free = true;
                for (int b = 0; b < 6 && free; b++) {
                    boolean front = a == PALM || b == PALM ? depth[a] < depth[b] : nearer[a][b] > 0;
                    free = placed[b] || b == a || !front;
                }
                if (free && (pick < 0 || depth[a] > depth[pick])) {
                    pick = a;
                }
            }
            order[n] = pick < 0 ? farthest : pick;
            placed[order[n]] = true;
        }
    }

    /** Positive when finger a passes in front of finger b, zero when they do not touch. */
    private static float overlapDepth(float[] p, int a, int b, float width) {
        // The end of the thumb is the part that crosses. Its base runs beside the index.
        float sum = a == Finger.THUMB.base ? overlapDepth(p, a, b, width, 8) : 0;
        // The first part of each finger is next to its neighbors and says nothing.
        return sum != 0 ? sum : overlapDepth(p, a, b, width, 3);
    }

    private static float overlapDepth(float[] p, int a, int b, float width, int from) {
        float sum = 0;
        int samples = 12;
        for (int i = from; i <= samples; i++) {
            float u = i * 3f / samples;
            float ax = at(p, a, u, 0), ay = at(p, a, u, 1), az = at(p, a, u, 2);
            for (int j = 3; j <= samples; j++) {
                float v = j * 3f / samples;
                float d = (float) Math.hypot(ax - at(p, b, v, 0), ay - at(p, b, v, 1));
                if (d < width) {
                    sum += (1 - d / width) * (at(p, b, v, 2) - az);
                }
            }
        }
        return sum;
    }

    /** Point along a finger, with u from 0 at the knuckle to 3 at the tip. */
    private static float at(float[] p, int base, float u, int axis) {
        int i = Math.min(2, (int) u);
        float a = p[(base + i) * 3 + axis], b = p[(base + i + 1) * 3 + axis];
        return a + (b - a) * (u - i);
    }

    // Parts

    private void drawForearm(Canvas canvas, float[] p, float palm) {
        float dx = p[0] - p[27], dy = p[1] - p[28];
        float l = (float) Math.hypot(dx, dy);
        // A hand that points at the viewer hides its own arm.
        float reach = palm * 1.15f * Math.min(1, l / (palm * 0.9f));
        l = Math.max(1f, l);
        float ex = p[0] + dx / l * reach, ey = p[1] + dy / l * reach;
        clay.limb(canvas, p[0], p[1], palm * 0.31f, ex, ey, palm * 0.35f, palmColor);
        line.setShader(new LinearGradient(p[0], p[1], ex, ey,
                ColorUtils.setAlphaComponent(gapColor, 0), gapColor, Shader.TileMode.CLAMP));
        line.setStrokeWidth(palm * 1.0f);
        line.setColor(Color.BLACK);
        canvas.drawLine(p[0], p[1], ex + dx / l * palm * 0.2f, ey + dy / l * palm * 0.2f, line);
        line.setShader(null);
    }

    private void drawPalm(Canvas canvas, float[] p, float palm, float gap) {
        float bx = p[0], by = p[1], wx = side[0] * 0.24f, wy = side[1] * 0.24f;
        // Between the thumb and the index there is skin, not a corner.
        float webX = (p[3] * 0.45f + p[6] * 0.55f), webY = (p[4] * 0.45f + p[7] * 0.55f);
        float[] xs = {bx - wx, p[3], webX, p[15], p[27], p[39], p[51], bx + wx};
        float[] ys = {by - wy, p[4], webY, p[16], p[28], p[40], p[52], by + wy};
        float cx = 0, cy = 0;
        path.rewind();
        for (int i = 0; i < xs.length; i++) {
            cx += xs[i] / xs.length;
            cy += ys[i] / ys.length;
            if (i == 0) {
                path.moveTo(xs[i], ys[i]);
            } else {
                path.lineTo(xs[i], ys[i]);
            }
        }
        path.close();
        float r = palm * 0.155f;
        solid.setStyle(Paint.Style.FILL_AND_STROKE);
        solid.setStrokeJoin(Paint.Join.ROUND);
        solid.setColor(0x30051527);
        solid.setStrokeWidth(r * 2);
        canvas.save();
        canvas.translate(-clay.shiftX(1, palm * 0.18f), palm * 0.10f);
        canvas.drawPath(path, solid);
        canvas.restore();
        solid.setColor(gapColor);
        solid.setStrokeWidth((r + gap) * 2);
        canvas.drawPath(path, solid);
        int layers = Clay.layers(palm * 0.5f) + 4;
        for (int l = 0; l < layers; l++) {
            float k = l / (layers - 1f);
            float s = 1 - 0.72f * k;
            canvas.save();
            canvas.translate(clay.shiftX(k, palm * 0.34f), clay.shiftY(k, palm * 0.34f));
            canvas.scale(s, s, cx, cy);
            solid.setColor(Clay.tone(palmColor, 0.20f + 0.60f * k));
            solid.setStrokeWidth(r * 2);
            canvas.drawPath(path, solid);
            canvas.restore();
        }
        float toViewer = back[2] / Math.max(1e-6f, length(back));
        if (toViewer > 0.2f) {
            drawPalmLines(canvas, p, palm, Math.min(1, (toViewer - 0.2f) / 0.4f));
        } else if (toViewer < -0.2f) {
            drawTendons(canvas, p, palm, Math.min(1, (-toViewer - 0.2f) / 0.4f));
        }
    }

    /** The three lines that everyone has on the palm. */
    private void drawPalmLines(Canvas canvas, float[] p, float palm, float strength) {
        line.setColor(ColorUtils.setAlphaComponent(Clay.shade(palmColor, 0.42f), Math.round(110 * strength)));
        line.setStrokeWidth(palm * 0.026f);
        curve(canvas, p, 1.05f, 0.80f, 0.55f, 0.72f, 0.28f, 0.95f);
        curve(canvas, p, -0.06f, 0.76f, 0.40f, 0.70f, 0.92f, 0.50f);
        curve(canvas, p, -0.04f, 0.74f, 0.42f, 0.58f, 0.34f, 0.10f);
    }

    /** Soft valleys between the bones of the back. */
    private void drawTendons(Canvas canvas, float[] p, float palm, float strength) {
        line.setColor(ColorUtils.setAlphaComponent(Clay.shade(palmColor, 0.30f), Math.round(90 * strength)));
        line.setStrokeWidth(palm * 0.03f);
        for (float a = 1 / 6f; a < 1; a += 1 / 3f) {
            curve(canvas, p, a, 0.92f, a, 0.76f, 0.5f + (a - 0.5f) * 0.86f, 0.58f);
        }
    }

    /** Curve on the palm: a goes from the index to the pinky side, b from the wrist to the knuckles. */
    private void curve(Canvas canvas, float[] p, float a0, float b0, float a1, float b1, float a2, float b2) {
        path.rewind();
        path.moveTo(onPalm(p, a0, b0, 0), onPalm(p, a0, b0, 1));
        path.quadTo(onPalm(p, a1, b1, 0), onPalm(p, a1, b1, 1), onPalm(p, a2, b2, 0), onPalm(p, a2, b2, 1));
        canvas.drawPath(path, line);
    }

    private float onPalm(float[] p, float a, float b, int axis) {
        float low = p[axis] + side[axis] * (a - 0.5f) * 0.6f;
        float high = p[15 + axis] + side[axis] * a;
        return low + (high - low) * b;
    }

    private void drawFinger(Canvas canvas, float[] p, Finger f, float palm, float gap) {
        int b = f.base, index = f.ordinal();
        sample(p, b, palm, RADII[index]);
        int color = fingerColors[index];
        boolean folded = folded(p, b);
        for (int i = 0; i < SAMPLES; i++) {
            // The color grows out of the palm instead of being glued to it.
            float t = smooth(i / 3f);
            sc[i] = ColorUtils.blendARGB(palmColor, color, folded ? 0.45f + 0.55f * t : 0.25f + 0.75f * t);
        }
        shadow(canvas, palm);
        clay.rim(canvas, sx, sy, sr, folded ? 1 : 2, SAMPLES, gap, gapColor);
        if (folded) {
            // One half lies on the other, so each is finished before the next one starts.
            int half = STEPS + 1;
            boolean tipBehind = p[(b + 3) * 3 + 2] > p[b * 3 + 2];
            clay.tube(canvas, sx, sy, sr, sc, tipBehind ? half : 0, tipBehind ? SAMPLES : half + 1);
            clay.tube(canvas, sx, sy, sr, sc, tipBehind ? 0 : half, tipBehind ? half + 1 : SAMPLES);
        } else {
            clay.tube(canvas, sx, sy, sr, sc, 0, SAMPLES);
        }
        drawCreases(canvas, p, f, palm);
        drawNail(canvas, p, f, palm);
    }

    private static boolean folded(float[] p, int b) {
        float ax = p[(b + 1) * 3] - p[b * 3], ay = p[(b + 1) * 3 + 1] - p[b * 3 + 1];
        float cx = p[(b + 3) * 3] - p[(b + 1) * 3], cy = p[(b + 3) * 3 + 1] - p[(b + 1) * 3 + 1];
        return ax * cx + ay * cy < 0.1f * Math.hypot(ax, ay) * Math.hypot(cx, cy);
    }

    /** Smooth curve through the four joints: fingers bend like flesh, not like a folded ruler. */
    private void sample(float[] p, int b, float palm, float[] radii) {
        for (int s = 0; s < 3; s++) {
            int i0 = Math.max(0, s - 1), i3 = Math.min(3, s + 2);
            for (int k = 0; k < STEPS; k++) {
                int i = s * STEPS + k;
                float t = k / (float) STEPS;
                sx[i] = spline(p[(b + i0) * 3], p[(b + s) * 3], p[(b + s + 1) * 3], p[(b + i3) * 3], t);
                sy[i] = spline(p[(b + i0) * 3 + 1], p[(b + s) * 3 + 1], p[(b + s + 1) * 3 + 1],
                        p[(b + i3) * 3 + 1], t);
                sr[i] = palm * plump * (radii[s] + (radii[s + 1] - radii[s]) * t);
            }
        }
        sx[SAMPLES - 1] = p[(b + 3) * 3];
        sy[SAMPLES - 1] = p[(b + 3) * 3 + 1];
        sr[SAMPLES - 1] = palm * plump * radii[3];
    }

    /** A gentler Catmull-Rom, so that tight folds do not overshoot. */
    private static float spline(float a, float b, float c, float d, float t) {
        float m1 = (c - a) * 0.36f, m2 = (d - b) * 0.36f, t2 = t * t, t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * b + (t3 - 2 * t2 + t) * m1 + (3 * t2 - 2 * t3) * c + (t3 - t2) * m2;
    }

    private static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private void shadow(Canvas canvas, float palm) {
        path.rewind();
        path.moveTo(sx[3], sy[3]);
        for (int i = 4; i < SAMPLES; i++) {
            path.lineTo(sx[i], sy[i]);
        }
        line.setColor(0x30051527);
        line.setStrokeWidth(sr[SAMPLES / 2] * 2.3f);
        canvas.save();
        canvas.translate(-clay.shiftX(1, palm * 0.13f), palm * 0.07f);
        canvas.drawPath(path, line);
        canvas.restore();
    }

    /** Direction the back of a phalanx faces, unit length. The thumb is turned to the side. */
    private void faceOf(float[] p, Finger f, int joint) {
        minus(p, f.base + joint + 1, f.base + joint, dir);
        cross(side, dir, normal);
        scale(normal, sign);
        if (f == Finger.THUMB) {
            float nb = Math.max(1e-6f, length(back)), ns = Math.max(1e-6f, length(side));
            for (int i = 0; i < 3; i++) {
                normal[i] = back[i] / nb * 0.75f - side[i] / ns * 0.65f;
            }
            float d2 = Math.max(1e-6f, dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]);
            float along = (normal[0] * dir[0] + normal[1] * dir[1] + normal[2] * dir[2]) / d2;
            for (int i = 0; i < 3; i++) {
                normal[i] -= dir[i] * along;
            }
        }
        scale(normal, 1 / Math.max(1e-6f, length(normal)));
    }

    /** Folds on the inner side of the joints and wrinkles on the knuckles. */
    private void drawCreases(Canvas canvas, float[] p, Finger f, float palm) {
        if (palm < 60) {
            return;
        }
        int color = fingerColors[f.ordinal()];
        for (int j = 1; j < 3; j++) {
            faceOf(p, f, j);
            float flat = (float) Math.hypot(dir[0], dir[1]);
            float visible = Math.min(1, flat / Math.max(1e-6f, length(dir)) * 1.2f) * Math.abs(normal[2]);
            if (visible < 0.45f || flat < 1) {
                continue;
            }
            boolean inner = normal[2] > 0;
            int i = j * STEPS;
            float ux = dir[0] / flat, uy = dir[1] / flat, w = sr[i] * (inner ? 0.62f : 0.42f);
            line.setStrokeWidth(palm * 0.018f);
            line.setColor(ColorUtils.setAlphaComponent(Clay.shade(color, 0.45f),
                    Math.round((inner ? 150 : 85) * visible)));
            for (int n = 0; n < (inner ? 1 : 2); n++) {
                float o = inner ? 0 : (n - 0.5f) * sr[i] * 0.42f;
                float x = sx[i] + ux * o, y = sy[i] + uy * o, bow = sr[i] * 0.16f * (inner ? 1 : 1 - 2 * n);
                path.rewind();
                path.moveTo(x - uy * w, y + ux * w);
                path.quadTo(x + ux * bow, y + uy * bow, x + uy * w, y - ux * w);
                canvas.drawPath(path, line);
            }
        }
    }

    private void drawNail(Canvas canvas, float[] p, Finger f, float palm) {
        faceOf(p, f, 2);
        float visible = -normal[2];
        float flat = (float) Math.hypot(dir[0], dir[1]);
        if (visible < 0.15f) {
            return;
        }
        float r = sr[SAMPLES - 1], total = Math.max(1e-6f, length(dir));
        // The nail sits on the surface, so it slides to the rim as the finger turns.
        float x = sx[SAMPLES - 1] + normal[0] * r * 0.62f + dir[0] / total * r * 0.10f;
        float y = sy[SAMPLES - 1] + normal[1] * r * 0.62f + dir[1] / total * r * 0.10f;
        float half = r * 0.66f * Math.max(0.35f, flat / total), wide = r * 0.62f * Math.min(1, visible * 1.15f);
        float angle = (float) Math.toDegrees(Math.atan2(dir[1], dir[0])) + 90;
        int color = fingerColors[f.ordinal()];
        canvas.save();
        canvas.rotate(angle, x, y);
        box.set(x - wide, y - half, x + wide, y + half);
        solid.setStyle(Paint.Style.FILL);
        solid.setColor(ColorUtils.setAlphaComponent(Clay.shade(color, 0.38f), 170));
        canvas.drawRoundRect(box, wide, wide, solid);
        box.inset(palm * 0.012f, palm * 0.012f);
        solid.setColor(ColorUtils.blendARGB(color, Color.WHITE, 0.62f));
        canvas.drawRoundRect(box, wide, wide, solid);
        box.set(x - wide * 0.55f, y - half * 0.66f, x - wide * 0.15f, y + half * 0.2f);
        solid.setColor(0x80FFFFFF);
        canvas.drawRoundRect(box, wide, wide, solid);
        canvas.restore();
    }

    // Small vector helpers

    private static void minus(float[] p, int a, int b, float[] out) {
        for (int i = 0; i < 3; i++) {
            out[i] = p[a * 3 + i] - p[b * 3 + i];
        }
    }

    private static void cross(float[] a, float[] b, float[] out) {
        float x = a[1] * b[2] - a[2] * b[1], y = a[2] * b[0] - a[0] * b[2], z = a[0] * b[1] - a[1] * b[0];
        out[0] = x;
        out[1] = y;
        out[2] = z;
    }

    private static void scale(float[] v, float s) {
        for (int i = 0; i < 3; i++) {
            v[i] *= s;
        }
    }

    private static float length(float[] v) {
        return (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private static float distance(float[] p, int a, int b) {
        float x = p[a * 3] - p[b * 3], y = p[a * 3 + 1] - p[b * 3 + 1], z = p[a * 3 + 2] - p[b * 3 + 2];
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    public int fingerColor(Finger f) {
        return fingerColors[f.ordinal()];
    }
}
