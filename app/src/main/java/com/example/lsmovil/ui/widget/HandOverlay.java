package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.lsmovil.R;
import com.example.lsmovil.vision.Finger;
import com.example.lsmovil.vision.HandFrame;
import com.example.lsmovil.vision.Scene;

/** Traces the learner's hands over the camera image with the same finger colors as the model. */
public class HandOverlay extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final HandPainter colors;
    private Scene scene;
    private boolean mirror;
    private Finger highlight;
    private boolean success;

    public HandOverlay(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        colors = new HandPainter(context);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    /** @param mirror true when the preview is shown like a mirror (front camera) */
    public void show(@Nullable Scene scene, boolean mirror, @Nullable Finger highlight, boolean success) {
        this.scene = scene;
        this.mirror = mirror;
        this.highlight = highlight;
        this.success = success;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (scene == null) {
            return;
        }
        for (HandFrame hand : scene.hands) {
            draw(canvas, hand);
        }
    }

    private void draw(Canvas canvas, HandFrame hand) {
        // Same crop as the preview, which fills its view and is centered.
        float s = Math.max(getWidth() / (float) hand.width, getHeight() / (float) hand.height);
        float dx = (getWidth() - hand.width * s) / 2, dy = (getHeight() - hand.height * s) / 2;
        float line = getResources().getDisplayMetrics().density * 5;
        int white = ContextCompat.getColor(getContext(), R.color.on_stage);
        int green = ContextCompat.getColor(getContext(), R.color.finger_middle);
        int[] palm = {0, 1, 5, 9, 13, 17, 0};
        for (int pass = 0; pass < 2; pass++) {
            paint.setStrokeWidth(pass == 0 ? line * 1.9f : line);
            paint.setColor(pass == 0 ? 0x800E2A47 : success ? green : white);
            for (int i = 0; i < palm.length - 1; i++) {
                segment(canvas, hand, palm[i], palm[i + 1], s, dx, dy);
            }
            for (Finger f : Finger.values()) {
                boolean strong = f == highlight;
                paint.setStrokeWidth((pass == 0 ? line * 1.9f : line) * (strong ? 2f : 1f));
                paint.setColor(pass == 0 ? 0x800E2A47 : success ? green : colors.fingerColor(f));
                for (int i = 0; i < 3; i++) {
                    segment(canvas, hand, f.base + i, f.base + i + 1, s, dx, dy);
                }
            }
        }
    }

    private void segment(Canvas canvas, HandFrame hand, int a, int b, float s, float dx, float dy) {
        canvas.drawLine(px(hand, a, s, dx), hand.points[a * 3 + 1] * s + dy,
                px(hand, b, s, dx), hand.points[b * 3 + 1] * s + dy, paint);
    }

    private float px(HandFrame hand, int i, float s, float dx) {
        float x = hand.points[i * 3] * s + dx;
        return mirror ? getWidth() - x : x;
    }
}
