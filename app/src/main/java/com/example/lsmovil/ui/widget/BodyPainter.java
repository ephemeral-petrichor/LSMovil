package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Face;
import com.example.lsmovil.catalog.Face.Mark;

import static com.example.lsmovil.catalog.PoseFrame.*;

/**
 * Models the signer from the waist up. It is calmer than the hands on purpose: it is there to
 * show where each hand is. The face says only what the sources about LSM describe.
 */
final class BodyPainter {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();
    private final Clay clay = new Clay();
    private final HandPainter hands;
    private final int stage, shirt, skin, hair, ink;
    private Face face = Face.UNKNOWN;

    BodyPainter(Context c, HandPainter hands) {
        this.hands = hands;
        stage = ContextCompat.getColor(c, R.color.stage);
        shirt = ContextCompat.getColor(c, R.color.signer_shirt);
        hair = ContextCompat.getColor(c, R.color.signer_hair);
        skin = ColorUtils.blendARGB(ContextCompat.getColor(c, R.color.hand), stage, 0.10f);
        ink = ColorUtils.blendARGB(stage, hair, 0.25f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void setMirrored(boolean mirrored) {
        clay.setMirrored(mirrored);
    }

    void setFace(Face face) {
        this.face = face;
    }

    /**
     * @param b      body points in view pixels
     * @param unit   shoulder width in pixels
     * @param bottom where the picture ends
     * @param behind whether the viewer has the eyes of the signer, who sees only the own arms
     * @param marks  drawn between the body and the arms, or null
     */
    void draw(Canvas canvas, float[] b, @Nullable float[] right, @Nullable float[] left, float unit, float bottom,
              boolean behind, @Nullable Runnable marks) {
        if (!behind) {
            drawTorso(canvas, b, unit, bottom);
            drawNeck(canvas, b, unit);
            drawHead(canvas, b, unit);
        }
        if (marks != null) {
            marks.run();
        }
        // The far arm goes first when the signer turns.
        boolean leftFirst = b[SHOULDER_L * 3 + 2] >= b[SHOULDER_R * 3 + 2] - unit * 0.3f;
        for (int i = 0; i < 2; i++) {
            if ((i == 0) == leftFirst) {
                drawArm(canvas, b, left, SHOULDER_L, ELBOW_L, WRIST_L, unit);
                if (left != null) {
                    hands.draw(canvas, left, false, false);
                }
            } else {
                drawArm(canvas, b, right, SHOULDER_R, ELBOW_R, WRIST_R, unit);
                if (right != null) {
                    hands.draw(canvas, right, true, false);
                }
            }
        }
    }

    private static float x(float[] b, int i) {
        return b[i * 3];
    }

    private static float y(float[] b, int i) {
        return b[i * 3 + 1];
    }

    private void drawTorso(Canvas canvas, float[] b, float u, float bottom) {
        float midX = (x(b, SHOULDER_L) + x(b, SHOULDER_R)) / 2, midY = (y(b, SHOULDER_L) + y(b, SHOULDER_R)) / 2;
        // Seen from the side, a chest is still about half as deep as it is wide.
        float half = Math.max(Math.abs(x(b, SHOULDER_L) - x(b, SHOULDER_R)) / 2, u * 0.26f) + u * 0.10f;
        float hipHalf = Math.max(Math.abs(x(b, HIP_L) - x(b, HIP_R)) / 2, u * 0.24f) + u * 0.12f;
        float hipX = (x(b, HIP_L) + x(b, HIP_R)) / 2, hipY = Math.max((y(b, HIP_L) + y(b, HIP_R)) / 2, midY + u);
        // The shoulder that is on the left of the picture may be higher than the other one.
        boolean swap = x(b, SHOULDER_L) < x(b, SHOULDER_R);
        float yl = swap ? y(b, SHOULDER_L) : y(b, SHOULDER_R), yr = swap ? y(b, SHOULDER_R) : y(b, SHOULDER_L);
        path.rewind();
        path.moveTo(midX - u * 0.15f, midY - u * 0.13f);
        path.cubicTo(midX - half * 0.6f, midY - u * 0.09f, midX - half, yl - u * 0.10f, midX - half - u * 0.01f, yl + u * 0.12f);
        path.cubicTo(midX - half, yl + u * 0.5f, hipX - hipHalf, hipY - u * 0.4f, hipX - hipHalf, hipY);
        path.lineTo(hipX - hipHalf, bottom + u);
        path.lineTo(hipX + hipHalf, bottom + u);
        path.lineTo(hipX + hipHalf, hipY);
        path.cubicTo(hipX + hipHalf, hipY - u * 0.4f, midX + half, yr + u * 0.5f, midX + half + u * 0.01f, yr + u * 0.12f);
        path.cubicTo(midX + half, yr - u * 0.10f, midX + half * 0.6f, midY - u * 0.09f, midX + u * 0.15f, midY - u * 0.13f);
        path.close();
        int dark = Clay.shade(shirt, 0.36f), bright = ColorUtils.blendARGB(shirt, 0xFFFFFFFF, 0.10f);
        boolean lit = clay.shiftX(1, 1) < 0;
        paint.setStyle(Paint.Style.FILL);
        // The shader takes its opacity from the paint.
        paint.setColor(shirt);
        paint.setShader(new LinearGradient(midX - half, midY, midX + half, midY + u * 0.5f,
                lit ? new int[]{shirt, bright, shirt, dark} : new int[]{dark, shirt, bright, shirt},
                lit ? new float[]{0, 0.28f, 0.6f, 1} : new float[]{0, 0.4f, 0.72f, 1}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
        // Collar
        paint.setColor(Clay.shade(skin, 0.22f));
        oval.set(midX - u * 0.19f, midY - u * 0.22f, midX + u * 0.19f, midY + u * 0.02f);
        canvas.drawOval(oval, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(u * 0.035f);
        paint.setColor(ColorUtils.blendARGB(shirt, 0xFFFFFFFF, 0.18f));
        canvas.drawArc(oval, 5, 170, false, paint);
    }

    private void drawNeck(Canvas canvas, float[] b, float u) {
        float midX = (x(b, SHOULDER_L) + x(b, SHOULDER_R)) / 2, midY = (y(b, SHOULDER_L) + y(b, SHOULDER_R)) / 2;
        float headX = (x(b, EAR_L) + x(b, EAR_R)) / 2, headY = (y(b, EAR_L) + y(b, EAR_R)) / 2;
        clay.limb(canvas, midX, midY - u * 0.12f, u * 0.15f, headX, headY + u * 0.18f, u * 0.125f, Clay.shade(skin, 0.20f));
    }

    private void drawHead(Canvas canvas, float[] b, float u) {
        float cx = (x(b, EAR_L) + x(b, EAR_R)) / 2, cy = (y(b, EAR_L) + y(b, EAR_R)) / 2;
        // From 0, facing the viewer, to 1 in profile.
        float turn = Math.min(1, Math.abs(x(b, NOSE) - cx) / (u * 0.22f));
        float side = Math.signum(x(b, NOSE) - cx);
        float rx = u * (0.245f + 0.025f * turn), ry = u * 0.33f;
        cy -= u * 0.02f;
        cx += side * turn * u * 0.03f;
        float dx = x(b, EAR_L) - x(b, EAR_R), dy = y(b, EAR_L) - y(b, EAR_R);
        float tilt = Math.abs(dx) < u * 0.12f ? 0 : (float) Math.toDegrees(Math.atan(dy / dx));
        canvas.save();
        canvas.rotate(tilt, cx, cy);
        paint.setStyle(Paint.Style.FILL);
        for (int s = -1; s <= 1; s += 2) {
            // The ear on the side the head turns to is hidden.
            if (turn > 0.45f && s == side) {
                continue;
            }
            float ex = cx + s * rx * (1 - turn * 0.9f);
            paint.setColor(Clay.shade(skin, 0.20f));
            oval.set(ex - u * 0.045f, cy - u * 0.06f, ex + u * 0.045f, cy + u * 0.075f);
            canvas.drawOval(oval, paint);
        }
        path.rewind();
        path.moveTo(cx, cy - ry);
        path.cubicTo(cx + rx * 1.12f, cy - ry, cx + rx * 1.10f, cy + ry * 0.12f, cx + rx * 0.90f, cy + ry * 0.42f);
        path.cubicTo(cx + rx * 0.72f, cy + ry * 0.82f, cx + rx * 0.36f, cy + ry, cx, cy + ry);
        path.cubicTo(cx - rx * 0.36f, cy + ry, cx - rx * 0.72f, cy + ry * 0.82f, cx - rx * 0.90f, cy + ry * 0.42f);
        path.cubicTo(cx - rx * 1.10f, cy + ry * 0.12f, cx - rx * 1.12f, cy - ry, cx, cy - ry);
        path.close();
        int layers = Clay.layers(rx) + 3;
        for (int l = 0; l < layers; l++) {
            float k = l / (layers - 1f), s = 1 - 0.75f * k;
            canvas.save();
            canvas.translate(clay.shiftX(k, rx * 0.8f), clay.shiftY(k, rx * 0.6f));
            canvas.scale(s, s, cx, cy);
            paint.setColor(Clay.tone(skin, 0.16f + 0.52f * k));
            canvas.drawPath(path, paint);
            canvas.restore();
        }
        drawHair(canvas, cx, cy, rx, ry, turn * side);
        canvas.restore();
        drawFace(canvas, b, u, turn, tilt);
    }

    private void drawHair(Canvas canvas, float cx, float cy, float rx, float ry, float turn) {
        float s = turn * rx * 0.35f;
        path.rewind();
        path.moveTo(cx - rx * 1.06f, cy - ry * 0.02f);
        path.cubicTo(cx - rx * 1.30f, cy - ry * 1.30f, cx + rx * 1.30f, cy - ry * 1.30f, cx + rx * 1.06f, cy - ry * 0.02f);
        path.cubicTo(cx + rx * 1.02f, cy - ry * 0.30f, cx + rx * 0.86f, cy - ry * 0.46f, cx + rx * 0.62f + s, cy - ry * 0.56f);
        path.cubicTo(cx + rx * 0.20f + s, cy - ry * 0.70f, cx - rx * 0.30f + s, cy - ry * 0.66f, cx - rx * 0.62f + s, cy - ry * 0.52f);
        path.cubicTo(cx - rx * 0.86f, cy - ry * 0.42f, cx - rx * 1.00f, cy - ry * 0.28f, cx - rx * 1.06f, cy - ry * 0.02f);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(hair);
        canvas.drawPath(path, paint);
        // One soft shine, on the lit side.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(ry * 0.09f);
        paint.setColor(ColorUtils.setAlphaComponent(0xFFFFFF, 34));
        oval.set(cx - rx * 0.86f, cy - ry * 0.94f, cx + rx * 0.86f, cy + ry * 0.5f);
        canvas.drawArc(oval, clay.shiftX(1, 1) < 0 ? 205 : 285, 50, false, paint);
    }

    private void drawFace(Canvas canvas, float[] b, float u, float turn, float tilt) {
        float nx = x(b, NOSE), ny = y(b, NOSE);
        float brow = u * 0.075f, up = face.of(Mark.BROWS_UP), frown = face.of(Mark.FROWN);
        for (int e = EYE_L; e <= EYE_R; e++) {
            float ex = x(b, e), ey = y(b, e);
            // In profile, the far eye is behind the nose.
            boolean far = turn > 0.75f && Math.signum(ex - nx) == Math.signum(nx - (x(b, EAR_L) + x(b, EAR_R)) / 2);
            if (far) {
                continue;
            }
            canvas.save();
            canvas.rotate(tilt, ex, ey);
            canvas.save();
            canvas.scale(1, 1 - 0.65f * face.of(Mark.SQUINT), ex, ey);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFF7FAFD);
            oval.set(ex - u * 0.044f, ey - u * 0.026f, ex + u * 0.044f, ey + u * 0.028f);
            canvas.drawOval(oval, paint);
            paint.setColor(ink);
            canvas.drawCircle(ex, ey, u * 0.024f, paint);
            paint.setColor(0xCCFFFFFF);
            canvas.drawCircle(ex + clay.shiftX(1, u * 0.024f), ey - u * 0.009f, u * 0.007f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(ink);
            paint.setStrokeWidth(u * 0.013f);
            oval.set(ex - u * 0.046f, ey - u * 0.032f, ex + u * 0.046f, ey + u * 0.034f);
            canvas.drawArc(oval, 195, 150, false, paint);
            canvas.restore();
            paint.setColor(hair);
            paint.setStrokeWidth(u * 0.018f);
            // The inner end is the one that a frown brings down.
            float in = (e == EYE_L ? x(b, EYE_R) : x(b, EYE_L)) > ex ? brow * 0.6f : -brow * 0.6f;
            path.rewind();
            path.moveTo(ex - in, ey - brow * (1.01f + 0.30f * up + 0.10f * frown));
            path.quadTo(ex, ey - brow * (1.30f + 0.62f * up - 0.05f * frown),
                    ex + in * (1 + 0.15f * frown), ey - brow * (1.01f + 0.45f * up - 0.42f * frown));
            canvas.drawPath(path, paint);
            canvas.restore();
        }
        int soft = Clay.shade(skin, 0.30f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(ColorUtils.setAlphaComponent(soft, 190));
        paint.setStrokeWidth(u * 0.016f);
        oval.set(nx - u * 0.032f, ny - u * 0.022f, nx + u * 0.032f, ny + u * 0.026f);
        canvas.drawArc(oval, 25, 130, false, paint);
        float mx = (x(b, MOUTH_L) + x(b, MOUTH_R)) / 2, my = (y(b, MOUTH_L) + y(b, MOUTH_R)) / 2;
        float half = Math.max(u * 0.03f, Math.abs(x(b, MOUTH_L) - x(b, MOUTH_R)) / 2 * 0.8f);
        canvas.save();
        canvas.rotate(tilt, mx, my);
        float puff = face.of(Mark.PUFFED_CHEEKS), open = face.of(Mark.OPEN_MOUTH), round = face.of(Mark.ROUND_LIPS);
        if (puff > 0) {
            for (int s = -1; s <= 1; s += 2) {
                // Two round cheeks that grow over the outline of the face, and the fold beside the mouth.
                float r = u * 0.074f * puff, cx = mx + s * u * 0.135f, cy = my - u * 0.030f;
                paint.setStyle(Paint.Style.FILL);
                for (int l = 0; l < 6; l++) {
                    paint.setColor(Clay.tone(skin, 0.36f + 0.06f * l));
                    canvas.drawCircle(cx + clay.shiftX(l / 5f, r * 0.5f), cy + clay.shiftY(l / 5f, r * 0.5f),
                            r * (1 - 0.14f * l), paint);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(ColorUtils.setAlphaComponent(soft, 150));
                oval.set(cx - r, cy - r, cx + r, cy + r);
                canvas.drawArc(oval, s < 0 ? -20 : 110, 90, false, paint);
            }
        }
        paint.setColor(Clay.shade(skin, 0.48f));
        if (open > 0 || round > 0) {
            float w = half * (0.80f - 0.38f * round), h = u * (0.052f * open + 0.026f * round);
            oval.set(mx - w, my + u * 0.010f - h, mx + w, my + u * 0.010f + h);
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            canvas.drawOval(oval, paint);
            paint.setStyle(Paint.Style.STROKE);
        } else {
            float bend = face.of(Mark.SMILE) - face.of(Mark.CORNERS_DOWN) - 0.6f * frownOnly();
            path.rewind();
            path.moveTo(mx - half, my - u * 0.014f * bend);
            path.quadTo(mx, my + u * (0.024f + 0.040f * bend), mx + half, my - u * 0.014f * bend);
            canvas.drawPath(path, paint);
        }
        paint.setColor(ColorUtils.setAlphaComponent(soft, 120));
        path.rewind();
        path.moveTo(mx - half * 0.45f, my + u * 0.036f);
        path.quadTo(mx, my + u * 0.046f, mx + half * 0.45f, my + u * 0.036f);
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    /** A frown over a mouth that curves up would look like mischief. */
    private float frownOnly() {
        return face.of(Mark.CORNERS_DOWN) > 0 ? 0 : face.of(Mark.FROWN) * (1 - face.of(Mark.BROWS_UP));
    }

    private void drawArm(Canvas canvas, float[] b, @Nullable float[] hand, int shoulder, int elbow, int wrist, float u) {
        float sx = x(b, shoulder), sy = y(b, shoulder) + u * 0.06f;
        float ex = x(b, elbow), ey = y(b, elbow);
        float wx = hand != null ? hand[0] : x(b, wrist), wy = hand != null ? hand[1] : y(b, wrist);
        // The sleeve ends above the elbow.
        float cx = sx + (ex - sx) * 0.74f, cy = sy + (ey - sy) * 0.74f;
        edge(canvas, sx, sy, ex, ey, u * 0.125f, u);
        clay.limb(canvas, cx, cy, u * 0.094f, ex, ey, u * 0.088f, skin);
        clay.limb(canvas, sx, sy, u * 0.132f, cx, cy, u * 0.122f, shirt);
        edge(canvas, ex, ey, wx, wy, u * 0.080f, u);
        clay.limb(canvas, ex, ey, u * 0.090f, wx, wy, u * 0.064f, skin);
    }

    /** Soft shadow on whatever is behind, so that the arm comes forward. */
    private void edge(Canvas canvas, float ax, float ay, float bx, float by, float radius, float u) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0x38051527);
        paint.setStrokeWidth(radius * 2.2f);
        float dx = -clay.shiftX(1, u * 0.05f), dy = u * 0.025f;
        canvas.drawLine(ax + dx, ay + dy, bx + dx, by + dy, paint);
    }
}
