package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.example.lsmovil.R;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.PoseFrame;
import com.example.lsmovil.vision.Finger;

/** One camera on a sign: what it frames, from which side, and everything it draws. */
final class PoseScene {
    enum Framing {
        /** The signer from the waist up. */
        BODY,
        /** The hands that take part, as large as possible, with the signer behind them. */
        CLOSE
    }

    /** Point that stands for the whole hand: the knuckle of the middle finger. */
    static final int KNUCKLE = 9;
    private static final float WAKE_SECONDS = 0.4f;
    /** A camera that follows the hands reacts to this many frames on each side. */
    private static final int FOLLOW = 5;
    /** Cosine of the turn from which the viewer is behind the signer. */
    private static final float BEHIND = -0.1f;

    final RectF area = new RectF();
    private final HandPainter painter;
    private final BodyPainter bodyPainter;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF bounds = new RectF();
    private final RectF box = new RectF();
    private final float[] right = new float[63], left = new float[63];
    private final float[] body = new float[PoseFrame.BODY_POINTS * 3];
    private final int trailColor;

    private PoseClip clip;
    private Framing framing = Framing.CLOSE;
    /** Single frame to show, or -1 for the whole performance. */
    private int only = -1;
    private int trailPoint = -1;
    private float scale = 1, offsetX, offsetY;
    /** Center of the camera for every frame when it follows the hands, or null. */
    private float[] followX, followY;
    private float cos = 1, sin, pivotX, pivotZ;

    PoseScene(Context c) {
        painter = new HandPainter(c);
        bodyPainter = new BodyPainter(c, painter);
        trailColor = ContextCompat.getColor(c, R.color.on_stage);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    void setBackground(int color) {
        painter.setGapColor(color);
    }

    void set(@Nullable PoseClip clip, Framing framing, int only) {
        this.clip = clip;
        this.framing = framing;
        this.only = only;
        trailPoint = clip != null && !clip.hasBody && clip.hasMotion ? mostTraveled(clip) : -1;
        fit();
    }

    Framing framing() {
        return framing;
    }

    void setArea(float l, float t, float r, float b) {
        area.set(l, t, r, b);
        fit();
    }

    // Framing

    private void fit() {
        if (clip == null || area.width() <= 0 || area.height() <= 0) {
            return;
        }
        followX = followY = null;
        PoseFrame[] frames = only >= 0 ? new PoseFrame[]{clip.frames[only]} : clip.frames;
        bounds.setEmpty();
        boolean started = false;
        float widest = 0, tallest = 0;
        for (PoseFrame f : frames) {
            boxOf(f, box);
            widest = Math.max(widest, box.width());
            tallest = Math.max(tallest, box.height());
            if (started) {
                bounds.left = Math.min(bounds.left, box.left);
                bounds.top = Math.min(bounds.top, box.top);
                bounds.right = Math.max(bounds.right, box.right);
                bounds.bottom = Math.max(bounds.bottom, box.bottom);
            } else {
                bounds.set(box);
                started = true;
            }
        }
        for (int i = 0; trailPoint >= 0 && i < clip.frames.length; i++) {
            if (clip.frames[i].right != null) {
                bounds.union(clip.frames[i].right[trailPoint * 3], clip.frames[i].right[trailPoint * 3 + 1]);
            }
        }
        float pad = 0.13f;
        if (framing == Framing.BODY) {
            float top = 0;
            for (PoseFrame f : frames) {
                top = Math.min(top, f.body[PoseFrame.NOSE * 3 + 1]);
            }
            bounds.union(-0.72f, top - 0.43f);
            bounds.union(0.72f, 0.62f);
            pad = 0.03f;
        } else if (only < 0) {
            pad = 0.15f;
        }
        float w = bounds.width(), h = bounds.height();
        if (framing == Framing.CLOSE && clip.hasBody && only < 0 && (w > widest * 1.3f || h > tallest * 1.3f)) {
            // The hands travel far. Following them keeps them large.
            follow(frames);
            w = Math.min(w, widest * 1.12f);
            h = Math.min(h, tallest * 1.12f);
        }
        float side = Math.max(Math.max(w, h), 0.05f) * pad;
        scale = Math.min(area.width() / (w + 2 * side), area.height() / (h + 2 * side));
        offsetX = area.centerX() - bounds.centerX() * scale;
        offsetY = area.centerY() - bounds.centerY() * scale;
    }

    private void boxOf(PoseFrame f, RectF out) {
        out.set(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE);
        grow(out, f.right);
        // The other hand may go down to rest before the sign ends.
        boolean both = clip.secondHand && f.left != null && f.left[1] < 0.95f;
        if (both) {
            grow(out, f.left);
        }
        if (framing != Framing.BODY) {
            // A bit of the forearm tells where the hand comes from.
            growWrist(out, f.right);
            if (both) {
                growWrist(out, f.left);
            }
        }
    }

    private static void grow(RectF out, float[] p) {
        for (int i = 0; p != null && i < p.length; i += 3) {
            out.left = Math.min(out.left, p[i]);
            out.right = Math.max(out.right, p[i]);
            out.top = Math.min(out.top, p[i + 1]);
            out.bottom = Math.max(out.bottom, p[i + 1]);
        }
    }

    private static void growWrist(RectF out, float[] p) {
        if (p != null) {
            float dx = p[0] - p[27], dy = p[1] - p[28];
            float x = p[0] + dx * 0.3f, y = p[1] + dy * 0.3f, r = (float) Math.hypot(dx, dy) * 0.25f;
            out.left = Math.min(out.left, x - r);
            out.right = Math.max(out.right, x + r);
            out.top = Math.min(out.top, y - r);
            out.bottom = Math.max(out.bottom, y + r);
        }
    }

    private void follow(PoseFrame[] frames) {
        int n = frames.length;
        float[] cx = new float[n], cy = new float[n];
        for (int i = 0; i < n; i++) {
            boxOf(frames[i], box);
            cx[i] = box.centerX();
            cy[i] = box.centerY();
        }
        followX = new float[n];
        followY = new float[n];
        for (int i = 0; i < n; i++) {
            float x = 0, y = 0;
            for (int k = -FOLLOW; k <= FOLLOW; k++) {
                int j = Math.max(0, Math.min(n - 1, i + k));
                x += cx[j];
                y += cy[j];
            }
            followX[i] = x / (2 * FOLLOW + 1);
            followY[i] = y / (2 * FOLLOW + 1);
        }
    }

    static int mostTraveled(PoseClip c) {
        int best = -1;
        double longest = 0;
        for (Finger f : Finger.values()) {
            int i = f.tip() * 3;
            double d = 0;
            for (int k = 1; k < c.frames.length; k++) {
                float[] a = c.frames[k - 1].right, b = c.frames[k].right;
                if (a != null && b != null) {
                    d += Math.hypot(a[i] - b[i], a[i + 1] - b[i + 1]);
                }
            }
            // The thumb swings with the hand, but it never draws the letter.
            if (f != Finger.THUMB && d > longest * 1.1) {
                longest = d;
                best = f.tip();
            }
        }
        return best;
    }

    // Drawing

    /**
     * @param position frame number, with decimals between frames
     * @param yaw      how far the viewer walked around the signer, in radians
     * @param next     frame that an arrow should lead to, or -1
     */
    void draw(Canvas canvas, float position, float yaw, boolean mirror, int next) {
        PoseFrame f = clip.at(position / clip.fps);
        canvas.save();
        canvas.clipRect(area);
        if (mirror) {
            canvas.scale(-1, 1, area.centerX(), 0);
        }
        painter.setMirrored(mirror);
        bodyPainter.setMirrored(mirror);
        bodyPainter.setFace(clip.face);
        if (followX != null) {
            int i = Math.min(followX.length - 1, (int) position), j = Math.min(followX.length - 1, i + 1);
            float t = position - i;
            offsetX = area.centerX() - (followX[i] + (followX[j] - followX[i]) * t) * scale;
            offsetY = area.centerY() - (followY[i] + (followY[j] - followY[i]) * t) * scale;
        }
        cos = (float) Math.cos(yaw);
        sin = (float) Math.sin(yaw);
        setPivot(f);
        float zoom = 1;
        if (framing == Framing.BODY && yaw != 0) {
            // From the side the arms need more room.
            zoom = 1 - 0.22f * Math.min(1, Math.abs(sin) * 1.3f);
            canvas.scale(zoom, zoom, area.centerX(), area.top);
        }
        boolean hasRight = project(f.right, right), hasLeft = project(f.left, left);
        project(f.body, body);
        Runnable stroke = trailPoint < 0 ? null
                : () -> drawTrail(canvas, only >= 0 ? clip.frames.length - 1 : (int) position);
        bodyPainter.draw(canvas, body, hasRight ? right : null, hasLeft ? left : null, scale,
                area.top + area.height() / zoom, cos < BEHIND, stroke);
        if (next >= 0) {
            arrow(canvas, Math.round(position), next, false);
            if (clip.secondHand) {
                arrow(canvas, Math.round(position), next, true);
            }
        } else if (only < 0 && framing == Framing.BODY && trailPoint < 0) {
            wake(canvas, position, false);
            if (clip.secondHand) {
                wake(canvas, position, true);
            }
        }
        canvas.restore();
    }

    /** The viewer walks around the signer, or around the hands when they are alone. */
    private void setPivot(PoseFrame f) {
        pivotX = pivotZ = 0;
        if (framing == Framing.BODY || f.right == null) {
            // Halfway between the chest and the hands, so that neither leaves the picture.
            pivotZ = framing == Framing.BODY ? -0.38f : 0;
            return;
        }
        int n = 0;
        for (int i = 0; i < 63; i += 3) {
            pivotX += f.right[i];
            pivotZ += f.right[i + 2];
            n++;
            if (clip.secondHand && f.left != null) {
                pivotX += f.left[i];
                pivotZ += f.left[i + 2];
                n++;
            }
        }
        pivotX /= n;
        pivotZ /= n;
    }

    private boolean project(@Nullable float[] p, float[] out) {
        if (p == null) {
            return false;
        }
        for (int i = 0; i < p.length; i += 3) {
            out[i] = px(p[i], p[i + 2]);
            out[i + 1] = offsetY + p[i + 1] * scale;
            out[i + 2] = ((p[i + 2] - pivotZ) * cos - (p[i] - pivotX) * sin) * scale;
        }
        return true;
    }

    private float px(float x, float z) {
        return offsetX + (pivotX + (x - pivotX) * cos + (z - pivotZ) * sin) * scale;
    }

    /** Letters that move leave their whole stroke behind. */
    private void drawTrail(Canvas canvas, int last) {
        path.rewind();
        boolean open = false;
        for (int k = 0; k <= Math.min(last, clip.frames.length - 1); k++) {
            float[] p = clip.frames[k].right;
            if (p == null) {
                continue;
            }
            float x = px(p[trailPoint * 3], p[trailPoint * 3 + 2]), y = offsetY + p[trailPoint * 3 + 1] * scale;
            if (open) {
                path.lineTo(x, y);
            } else {
                path.moveTo(x, y);
                open = true;
            }
        }
        line.setColor(ColorUtils.setAlphaComponent(
                painter.fingerColor(Finger.values()[(trailPoint - 1) / 4]), 120));
        line.setStrokeWidth(Math.min(area.width(), area.height()) * 0.022f);
        canvas.drawPath(path, line);
    }

    /** The path of the hand during the last instant. */
    private void wake(Canvas canvas, float position, boolean leftHand) {
        float from = Math.max(0, position - WAKE_SECONDS * clip.fps);
        path.rewind();
        for (int i = 0; i <= 12; i++) {
            PoseFrame f = clip.at((from + (position - from) * i / 12) / clip.fps);
            float[] p = leftHand ? f.left : f.right;
            if (p == null) {
                return;
            }
            float x = px(p[KNUCKLE * 3], p[KNUCKLE * 3 + 2]), y = offsetY + p[KNUCKLE * 3 + 1] * scale;
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        line.setColor(ColorUtils.setAlphaComponent(trailColor, 70));
        line.setStrokeWidth(scale * 0.05f);
        canvas.drawPath(path, line);
    }

    // The same marks over a photograph. Paths are pairs from 0 to 1.

    static void trail(Canvas canvas, @Nullable float[] p, RectF area, int color) {
        if (p != null) {
            Paint line = marker();
            line.setColor(ColorUtils.setAlphaComponent(color, 90));
            line.setStrokeWidth(Math.min(area.width(), area.height()) * 0.022f);
            canvas.drawPath(pathOf(p, area), line);
        }
    }

    static void arrow(Canvas canvas, @Nullable float[] p, RectF area, int color) {
        if (p == null || p.length < 4) {
            return;
        }
        float unit = Math.min(area.width(), area.height()) * 0.62f, length = 0;
        int n = p.length;
        float x = area.left + p[n - 2] * area.width(), y = area.top + p[n - 1] * area.height();
        float backX = x, backY = y;
        for (int i = n - 4; i >= 0; i -= 2) {
            float nx = area.left + p[i] * area.width(), ny = area.top + p[i + 1] * area.height();
            float fromX = area.left + p[i + 2] * area.width(), fromY = area.top + p[i + 3] * area.height();
            length += (float) Math.hypot(nx - fromX, ny - fromY);
            if (Math.hypot(backX - x, backY - y) < unit * 0.10f) {
                backX = nx;
                backY = ny;
            }
        }
        if (length < unit * 0.14f) {
            return;
        }
        Path path = pathOf(p, area);
        double a = Math.atan2(y - backY, x - backX);
        float head = unit * 0.13f;
        path.moveTo(x - (float) Math.cos(a - 0.6) * head, y - (float) Math.sin(a - 0.6) * head);
        path.lineTo(x, y);
        path.lineTo(x - (float) Math.cos(a + 0.6) * head, y - (float) Math.sin(a + 0.6) * head);
        Paint line = marker();
        line.setColor(0xB0051527);
        line.setStrokeWidth(unit * 0.085f);
        canvas.drawPath(path, line);
        line.setColor(color);
        line.setStrokeWidth(unit * 0.042f);
        canvas.drawPath(path, line);
    }

    private static Paint marker() {
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        return line;
    }

    private static Path pathOf(float[] p, RectF area) {
        Path path = new Path();
        for (int i = 0; i < p.length; i += 2) {
            float x = area.left + p[i] * area.width(), y = area.top + p[i + 1] * area.height();
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        return path;
    }

    /** Where the hand goes next, drawn along the path that it really follows. */
    private void arrow(Canvas canvas, int from, int to, boolean leftHand) {
        path.rewind();
        float length = 0, x = 0, y = 0, backX = 0, backY = 0;
        for (int k = from; k <= to; k++) {
            float[] p = leftHand ? clip.frames[k].left : clip.frames[k].right;
            if (p == null) {
                return;
            }
            float nx = px(p[KNUCKLE * 3], p[KNUCKLE * 3 + 2]), ny = offsetY + p[KNUCKLE * 3 + 1] * scale;
            if (k == from) {
                path.moveTo(nx, ny);
                backX = nx;
                backY = ny;
            } else {
                path.lineTo(nx, ny);
                length += (float) Math.hypot(nx - x, ny - y);
            }
            x = nx;
            y = ny;
            if (Math.hypot(x - backX, y - backY) > scale * 0.24f) {
                // Keep a point a little behind the head to know where the arrow aims.
                float[] q = leftHand ? clip.frames[Math.max(from, k - 1)].left : clip.frames[Math.max(from, k - 1)].right;
                backX = px(q[KNUCKLE * 3], q[KNUCKLE * 3 + 2]);
                backY = offsetY + q[KNUCKLE * 3 + 1] * scale;
            }
        }
        if (length < scale * 0.16f) {
            return;
        }
        double a = Math.atan2(y - backY, x - backX);
        float head = scale * 0.13f;
        path.moveTo(x - (float) Math.cos(a - 0.6) * head, y - (float) Math.sin(a - 0.6) * head);
        path.lineTo(x, y);
        path.lineTo(x - (float) Math.cos(a + 0.6) * head, y - (float) Math.sin(a + 0.6) * head);
        line.setColor(0xB0051527);
        line.setStrokeWidth(scale * 0.085f);
        canvas.drawPath(path, line);
        line.setColor(trailColor);
        line.setStrokeWidth(scale * 0.042f);
        canvas.drawPath(path, line);
    }
}
