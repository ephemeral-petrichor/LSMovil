package com.example.lsmovil.vision;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.components.containers.Detection;
import com.google.mediapipe.tasks.components.containers.NormalizedKeypoint;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector;
import com.google.mediapipe.tasks.vision.facedetector.FaceDetectorResult;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Finds the hands in camera images, and the face when the sign needs to know where the body is. Everything happens on
 * the phone, away from the main thread.
 */
public final class HandTracker implements ImageAnalysis.Analyzer {
    private static final String TAG = "HandTracker";
    private static final String MODEL = "modelo/hand_landmarker.task";
    private static final String FACE_MODEL = "modelo/blaze_face_short_range.tflite";
    /** Size of the face of the signer of the app, in shoulder widths: between the eyes, and from the eyes to the mouth. */
    private static final float EYES = 0.209f, EYES_TO_MOUTH = 0.211f;

    public interface Listener {
        /** Called on a background thread for every image, also when nothing was found in it. */
        void onScene(Scene scene);

        /** Called on a background thread when tracking cannot continue. */
        void onTrackerError();
    }

    private final Context context;
    private final Listener listener;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final boolean body;
    private HandLandmarker landmarker;
    private FaceDetector faces;
    private int images;
    private long faceTime;
    /** Where the last face was. Written by the analyzer and read by the tracker. */
    private volatile float[] face;
    private long lastTime;
    private boolean failed;
    private volatile boolean closed;

    /** @param body whether both hands and the face are needed */
    public HandTracker(Context context, boolean body, Listener listener) {
        this.body = body;
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    public ExecutorService executor() {
        return executor;
    }

    /** Detection settings shared with the recognition test. */
    public static HandLandmarker.HandLandmarkerOptions.Builder options() {
        return HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f);
    }

    /** Hands are smaller when the whole signer is in the picture, so they are searched with less demand. */
    public static HandLandmarker.HandLandmarkerOptions.Builder bodyOptions() {
        return options().setNumHands(2).setMinHandDetectionConfidence(0.25f).setMinHandPresenceConfidence(0.35f)
                .setMinTrackingConfidence(0.35f);
    }

    public static FaceDetector.FaceDetectorOptions.Builder faceOptions() {
        return FaceDetector.FaceDetectorOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(FACE_MODEL).build())
                .setMinDetectionConfidence(0.5f);
    }

    /** Middle of the eyes and width of the shoulders of the largest face, in pixels, or null. */
    public static float[] toFace(FaceDetectorResult result, int w, int h) {
        float[] out = null;
        for (Detection d : result.detections()) {
            List<NormalizedKeypoint> k = d.keypoints().orElse(Collections.emptyList());
            if (k.size() < 4) {
                continue;
            }
            // Eye, eye, nose and mouth.
            float ax = k.get(0).x() * w, ay = k.get(0).y() * h, bx = k.get(1).x() * w, by = k.get(1).y() * h;
            float x = (ax + bx) / 2, y = (ay + by) / 2;
            // A face that turns or nods shortens one of the two measures, never both.
            float size = (float) Math.max(Math.hypot(ax - bx, ay - by) / EYES,
                    Math.hypot(k.get(3).x() * w - x, k.get(3).y() * h - y) / EYES_TO_MOUTH);
            if (out == null || size > out[2]) {
                out = new float[]{x, y, size};
            }
        }
        return out;
    }

    private void findFace(MPImage image, long now) {
        if (face != null && images++ % VisionConfig.FACE_EVERY != 0) {
            return;
        }
        float[] found = toFace(faces.detectForVideo(image, now), image.getWidth(), image.getHeight());
        if (found != null) {
            face = found;
            faceTime = now;
        } else if (now - faceTime > VisionConfig.FACE_KEEP_MS) {
            face = null;
        }
    }

    private void open() {
        if (body) {
            faces = FaceDetector.createFromOptions(context, faceOptions().setRunningMode(RunningMode.VIDEO).build());
        }
        landmarker = HandLandmarker.createFromOptions(context, (body ? bodyOptions() : options())
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setResultListener(this::deliver)
                .setErrorListener(this::fail)
                .build());
    }

    /** First hand of a result, in pixels, or null when there is none. */
    public static HandFrame toFrame(HandLandmarkerResult result, int w, int h, long time) {
        return result.landmarks().isEmpty() ? null : toFrame(result, 0, w, h, time);
    }

    /** Everything that was found in an image. */
    public static Scene toScene(HandLandmarkerResult result, float[] face, int w, int h, long time) {
        List<HandFrame> hands = new ArrayList<>();
        for (int i = 0; i < result.landmarks().size(); i++) {
            hands.add(toFrame(result, i, w, h, time));
        }
        return new Scene(hands, face, w, h, time);
    }

    private static HandFrame toFrame(HandLandmarkerResult result, int hand, int w, int h, long time) {
        List<NormalizedLandmark> marks = result.landmarks().get(hand);
        float[] p = new float[VisionConfig.LANDMARKS * 3];
        for (int i = 0; i < VisionConfig.LANDMARKS; i++) {
            p[i * 3] = marks.get(i).x() * w;
            p[i * 3 + 1] = marks.get(i).y() * h;
            p[i * 3 + 2] = marks.get(i).z() * w;
        }
        boolean left = Handedness.isLeft(result.handedness().get(hand).get(0).categoryName());
        return new HandFrame(p, left, w, h, time);
    }

    @Override
    public void analyze(@NonNull ImageProxy image) {
        try {
            if (closed || failed) {
                return;
            }
            if (landmarker == null) {
                open();
            }
            // CameraX already rotated the image. It is not mirrored, not even with the front camera.
            Bitmap bitmap = image.toBitmap();
            long now = Math.max(lastTime + 1, SystemClock.uptimeMillis());
            lastTime = now;
            MPImage picture = new BitmapImageBuilder(bitmap).build();
            if (body) {
                findFace(picture, now);
            }
            landmarker.detectAsync(picture, now);
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        } finally {
            image.close();
        }
    }

    private void deliver(HandLandmarkerResult result, MPImage input) {
        if (closed) {
            return;
        }
        listener.onScene(toScene(result, face, input.getWidth(), input.getHeight(), result.timestampMs()));
    }

    private void fail(Throwable e) {
        Log.e(TAG, "Hand tracking failed", e);
        failed = true;
        if (!closed) {
            listener.onTrackerError();
        }
    }

    public void close() {
        closed = true;
        executor.execute(() -> {
            if (landmarker != null) {
                landmarker.close();
                landmarker = null;
            }
            if (faces != null) {
                faces.close();
                faces = null;
            }
        });
        executor.shutdown();
    }
}
