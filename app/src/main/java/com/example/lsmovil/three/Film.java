package com.example.lsmovil.three;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import com.example.lsmovil.catalog.PoseClip;

import java.io.InterruptedIOException;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Pictures of the signer for a video, asked one after the other from a background thread. */
public final class Film {
    private static final int PATIENCE_S = 12;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Portraits portraits;
    private final int w, h, top, bottom;
    private final boolean mirror;
    private float[] frame;
    private String lastKey;
    private Bitmap last;

    private Film(Portraits portraits, int w, int h, int top, int bottom, boolean mirror) {
        this.portraits = portraits;
        this.w = w;
        this.h = h;
        this.top = top;
        this.bottom = bottom;
        this.mirror = mirror;
    }

    /**
     * Call it from the main thread.
     *
     * @param near whether the hands matter more than the whole signer
     * @return null when signs are shown with the drawing
     */
    @Nullable
    public static Film of(Context c, List<PoseClip> clips, boolean near, int w, int h, int top, int bottom,
                          boolean mirror) {
        Portraits p = Portraits.of(c);
        if (p == null) {
            return null;
        }
        Film f = new Film(p, w, h, top, bottom, mirror);
        // One camera for the whole video, wide enough for every sign.
        float[] box = {9, 9, -9, -9};
        float z = 0;
        for (PoseClip clip : clips) {
            if (clip != null) {
                float[] a = p.around(clip, near);
                box[0] = Math.min(box[0], a[0] - a[3]);
                box[1] = Math.min(box[1], a[1] - a[4]);
                box[2] = Math.max(box[2], a[0] + a[3]);
                box[3] = Math.max(box[3], a[1] + a[4]);
                z = a[2];
            }
        }
        if (near) {
            // The face speaks too, so it stays in the picture.
            box[2] = Math.max(box[2], 0.24f);
            box[3] = Math.max(box[3], 0.98f);
        }
        float air = 0.08f;
        f.frame = new float[]{(box[0] + box[2]) / 2, (box[1] + box[3]) / 2, z,
                Math.max((box[2] - box[0]) / 2 + air, near ? 0.40f : 0), (box[3] - box[1]) / 2 + air};
        return f;
    }

    /**
     * Waits for a picture. Not for the main thread. The next call may reuse the bitmap.
     *
     * @param clip   the sign, or null for the arms down
     * @param before the sign that the hands are coming from
     * @param mix    how much of the way is done, from 0 to 1
     */
    public Bitmap picture(@Nullable PoseClip clip, float seconds, float yaw, @Nullable PoseClip before,
                          float beforeSeconds, float mix) throws InterruptedIOException {
        Portraits.Shot shot = new Portraits.Shot(clip, seconds).inPlace(yaw);
        shot.window = frame;
        shot.mirror = mirror;
        shot.top = top;
        shot.bottom = bottom;
        shot.before = before;
        shot.beforeSeconds = beforeSeconds;
        shot.mix = mix;
        shot.once = true;
        String key = shot.key() + (mix < 1 ? mix + (before == null ? "" : before.id) : "");
        if (key.equals(lastKey)) {
            return last;
        }
        ArrayBlockingQueue<Bitmap> answer = new ArrayBlockingQueue<>(1);
        MAIN.post(() -> portraits.request(this, shot, w, h, false, answer::offer));
        try {
            Bitmap b = answer.poll(PATIENCE_S, TimeUnit.SECONDS);
            if (b == null) {
                throw new InterruptedIOException("No picture");
            }
            if (last != null) {
                last.recycle();
            }
            last = b;
            lastKey = key;
            return b;
        } catch (InterruptedException e) {
            throw new InterruptedIOException("Stopped");
        }
    }
}
