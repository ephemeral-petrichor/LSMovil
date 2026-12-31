package com.example.lsmovil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.vision.HandFrame;
import com.example.lsmovil.vision.HandHistory;
import com.example.lsmovil.vision.HandTracker;
import com.example.lsmovil.vision.LetterReader;
import com.example.lsmovil.vision.Reading;
import com.example.lsmovil.vision.SignMatcher;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.InputStream;

/**
 * The real pipeline, from pixels to letter, on real photos and clips with the thresholds of the app.
 * These signers are also in the training data, so this checks that the pipeline works on a device,
 * not the accuracy on new people: see ml/metrics.json for that. Every result goes to the log.
 */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 28)
public class RecognitionTest {
    private static final String TAG = "RecognitionTest";
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final Context test = InstrumentationRegistry.getInstrumentation().getContext();
    private final LetterReader reader = LsmApp.from(app).letterReader();

    private HandLandmarker landmarker(RunningMode mode) {
        return HandLandmarker.createFromOptions(app, HandTracker.options().setRunningMode(mode).build());
    }

    private Sign letter(String label) {
        for (Sign s : LsmApp.from(app).catalog().ofKind(SignKind.LETTER)) {
            if (s.label.equals(label)) {
                return s;
            }
        }
        throw new AssertionError(label);
    }

    @Test
    public void readsPhotos() throws Exception {
        int right = 0, total = 0;
        StringBuilder missed = new StringBuilder();
        try (HandLandmarker marker = landmarker(RunningMode.IMAGE)) {
            for (String name : test.getAssets().list("muestras")) {
                if (!name.startsWith("est_")) {
                    continue;
                }
                total++;
                String label = name.substring(4, name.length() - 4);
                Bitmap bitmap;
                try (InputStream in = test.getAssets().open("muestras/" + name)) {
                    bitmap = BitmapFactory.decodeStream(in);
                }
                HandLandmarkerResult r = marker.detect(new BitmapImageBuilder(bitmap).build());
                HandFrame hand = HandTracker.toFrame(r, bitmap.getWidth(), bitmap.getHeight(), 0);
                String line = label + ": no hand";
                boolean ok = false;
                if (hand != null) {
                    HandHistory history = new HandHistory();
                    history.add(hand);
                    Reading read = reader.read(hand, history);
                    ok = new SignMatcher(reader).matches(letter(label), hand, history);
                    line = label + ": read " + read.still + " " + read.stillConfidence
                            + ", hand label " + r.handedness().get(0).get(0).categoryName()
                            + ", thumb on the right " + (hand.x(2) > hand.x(17));
                }
                Log.i(TAG, (ok ? "OK " : "MISS ") + line);
                right += ok ? 1 : 0;
                missed.append(ok ? "" : line + "\n");
            }
        }
        Log.i(TAG, "PHOTOS " + right + "/" + total);
        assertEquals(21, total);
        assertTrue(right + "/" + total + "\n" + missed, right >= 18);
    }

    @Test
    public void readsClips() throws Exception {
        int right = 0, total = 0;
        StringBuilder missed = new StringBuilder();
        for (String name : test.getAssets().list("muestras")) {
            if (!name.startsWith("mov_")) {
                continue;
            }
            total++;
            String line = clip(name, name.substring(4, name.length() - 4).replace("NN", "Ñ"));
            Log.i(TAG, line);
            right += line.startsWith("OK") ? 1 : 0;
            missed.append(line.startsWith("OK") ? "" : line + "\n");
        }
        Log.i(TAG, "CLIPS " + right + "/" + total);
        assertEquals(6, total);
        assertTrue(right + "/" + total + "\n" + missed, right >= 5);
    }

    /** Plays the clip as the camera would and asks the question of the practice screen on every frame. */
    private String clip(String name, String label) throws Exception {
        SignMatcher matcher = new SignMatcher(reader);
        HandHistory history = new HandHistory();
        boolean ok = false;
        String said = "-", best = null;
        float confidence = 0;
        int hands = 0, frames;
        MediaMetadataRetriever video = new MediaMetadataRetriever();
        try (HandLandmarker marker = landmarker(RunningMode.VIDEO);
             AssetFileDescriptor fd = test.getAssets().openFd("muestras/" + name)) {
            video.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            frames = Integer.parseInt(video.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT));
            long length = Long.parseLong(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            for (int i = 0; i < frames; i++) {
                Bitmap b = video.getFrameAtIndex(i).copy(Bitmap.Config.ARGB_8888, false);
                long time = length * i / frames;
                HandLandmarkerResult r = marker.detectForVideo(new BitmapImageBuilder(b).build(), time);
                HandFrame hand = HandTracker.toFrame(r, b.getWidth(), b.getHeight(), time);
                if (hand == null) {
                    continue;
                }
                hands++;
                said = r.handedness().get(0).get(0).categoryName();
                history.add(hand);
                ok |= matcher.matches(letter(label), hand, history);
                Reading read = reader.read(hand, history);
                if (read.motionConfidence > confidence) {
                    confidence = read.motionConfidence;
                    best = read.motion;
                }
            }
        } finally {
            video.release();
        }
        return (ok ? "OK " : "MISS ") + label + ": best " + best + " " + confidence + ", hand label " + said
                + ", hand in " + hands + "/" + frames + " frames";
    }
}
