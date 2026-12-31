package com.example.lsmovil;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.three.Portraits;
import com.example.lsmovil.ui.profile.AboutActivity;
import com.example.lsmovil.vision.HandFrame;
import com.example.lsmovil.vision.HandTracker;
import com.example.lsmovil.vision.Hint;
import com.example.lsmovil.vision.PracticeEngine;
import com.example.lsmovil.vision.Scene;
import com.example.lsmovil.vision.SignMatcher;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The practice of words from pixels to repetition: the signer of the app stands in front of the real detectors. It proves
 * that the whole path works, not how well it works with people. {@code -e part 0 -e parts 4} runs a quarter of the words.
 * {@code -e scenes true} also writes what the detectors saw to scenes_0.txt, for WordStudyTest.
 */
@RunWith(AndroidJUnit4.class)
@LargeTest
public class WordCameraTest {
    private static final String TAG = "WordCameraTest";
    private static final int W = 480, H = 640;
    private File scenes;
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test
    public void theSignerPassesThePractice() throws Exception {
        Bundle args = InstrumentationRegistry.getArguments();
        int parts = Integer.parseInt(args.getString("parts", "1")), part = Integer.parseInt(args.getString("part", "0"));
        if (Boolean.parseBoolean(args.getString("scenes"))) {
            scenes = new File(app.getExternalFilesDir(null), "scenes_" + part + ".txt");
            scenes.delete();
        }
        // Pictures are only taken while the app is on the screen.
        InstrumentationRegistry.getInstrumentation().startActivitySync(new Intent(app, AboutActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        List<Sign> words = LsmApp.from(app).catalog().ofKind(SignKind.WORD);
        // People do not have fingers of colors.
        LsmApp.from(app).settings().setFingerColors(false);
        int right = 0, total = 0;
        StringBuilder missed = new StringBuilder();
        for (int i = part; i < words.size(); i += parts) {
            String line = perform(words.get(i));
            Log.i(TAG, line);
            total++;
            right += line.startsWith("OK") ? 1 : 0;
            missed.append(line.startsWith("OK") ? "" : line + "\n");
        }
        LsmApp.from(app).settings().setFingerColors(true);
        Log.i(TAG, "WORDS " + right + "/" + total);
        assertTrue(right + "/" + total + "\n" + missed, right >= total * 0.8f);
    }

    private String perform(Sign sign) throws Exception {
        PoseClip clip = LsmApp.from(app).poses().clip(sign.id);
        PracticeEngine engine = new PracticeEngine(new SignMatcher(null));
        engine.startWord(sign, clip, 1, 0);
        int faces = 0, lead = 0, both = 0, images = 0;
        float near = 0;
        boolean ok = false;
        Hint hint = null;
        int count = clip.frames.length, step = 2;
        try (HandLandmarker hands = HandLandmarker.createFromOptions(app, HandTracker.bodyOptions().setRunningMode(RunningMode.VIDEO).build());
             FaceDetector face = FaceDetector.createFromOptions(app, HandTracker.faceOptions().setRunningMode(RunningMode.VIDEO).build())) {
            float[] last = null;
            // Somebody who waits a little before and after the sign.
            for (int k = -6; k * step < count + 6 * step && (!ok || scenes != null); k++) {
                int frame = Math.max(0, Math.min(count - 1, k * step));
                long time = Math.round((k + 6) * step * 1000 / clip.fps);
                MPImage image = new BitmapImageBuilder(picture(clip, frame)).build();
                float[] found = HandTracker.toFace(face.detectForVideo(image, time), W, H);
                last = found == null ? last : found;
                Scene s = HandTracker.toScene(hands.detectForVideo(image, time), last, W, H, time);
                images++;
                faces += found == null ? 0 : 1;
                lead += s.hands.isEmpty() ? 0 : 1;
                both += s.hands.size() > 1 ? 1 : 0;
                PracticeEngine.Result r = engine.update(s, time);
                ok |= r.completedRepetition;
                if (scenes != null) {
                    write(sign, s, last, time);
                }
                near = Math.max(near, r.hold);
                hint = r.hint == null ? hint : r.hint;
            }
        }
        return (ok ? "OK " : "MISS ") + sign.id + ": near " + near + ", face " + faces + ", a hand " + lead + ", both "
                + both + (clip.secondHand ? " needed" : "") + " of " + images + ", last hint " + (hint == null ? "-" : hint.kind + " " + hint.finger);
    }

    private void write(Sign sign, Scene scene, float[] face, long time) throws Exception {
        StringBuilder o = new StringBuilder(sign.id + " " + time);
        for (int i = 0; i < 3; i++) {
            o.append(' ').append(face == null ? 0 : face[i]);
        }
        for (HandFrame f : scene.hands) {
            o.append(" | ").append(f.leftHand);
            for (float v : f.points) {
                o.append(' ').append(Math.round(v * 10) / 10f);
            }
        }
        try (FileWriter w = new FileWriter(scenes, true)) {
            w.write(o.append('\n').toString());
        }
    }

    private final Bitmap[] cache = new Bitmap[400];
    private String cached = "";

    private Bitmap picture(PoseClip clip, int frame) throws Exception {
        if (!cached.equals(clip.id)) {
            java.util.Arrays.fill(cache, null);
            cached = clip.id;
        }
        if (cache[frame] == null) {
            CountDownLatch done = new CountDownLatch(1);
            Bitmap[] out = new Bitmap[1];
            Portraits.Shot shot = new Portraits.Shot(clip, frame / clip.fps + 1e-4f).inPlace(0).frame(0, -0.25f, 1.05f, 1.4f);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    Portraits.of(app).request(this, shot, W, H, false, b -> {
                        out[0] = b;
                        done.countDown();
                    }));
            assertTrue("no picture of " + clip.id, done.await(20, TimeUnit.SECONDS));
            Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            new Canvas(b).drawBitmap(out[0], null, new RectF(0, 0, W, H), null);
            cache[frame] = b;
            if (frame == clip.posterIndex() / 2 * 2) {
                File f = new File(app.getExternalFilesDir(null), "camera_" + clip.id + ".png");
                try (FileOutputStream o = new FileOutputStream(f)) {
                    b.compress(Bitmap.CompressFormat.PNG, 100, o);
                }
            }
        }
        return cache[frame];
    }
}
