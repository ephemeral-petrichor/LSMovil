package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import com.example.lsmovil.R;
import com.example.lsmovil.TestAssets;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.PoseLibrary;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;
import java.util.List;

/**
 * Draws a contact sheet to check signs by eye without a phone:
 * SHEET=W_mama,W_mama/close,W_mama/moments,L_A/turn SHEET_OUT=sheet.png ./gradlew :app:testDebugUnitTest --tests '*SheetTest*'
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "xxhdpi")
public class SheetTest {
    @Test
    public void sheet() throws Exception {
        String spec = System.getenv("SHEET");
        Assume.assumeTrue("no sheet requested", spec != null);
        String[] rows = spec.split(",");
        boolean review = System.getenv("SHEET_REVIEW") != null;
        int n = review ? 8 : 5, s = review ? 300 : 420;
        Context c = RuntimeEnvironment.getApplication();
        c.setTheme(R.style.Theme_LSMovil);
        PoseLibrary lib = TestAssets.poses();
        Bitmap out = Bitmap.createBitmap(n * s, rows.length * s, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(c.getColor(R.color.stage));
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE);
        text.setTextSize(28);
        PoseScene scene = new PoseScene(c);
        for (int r = 0; r < rows.length; r++) {
            String[] row = rows[r].split("/");
            String mode = row.length > 1 ? row[1] : "";
            PoseClip clip = lib.clip(row[0]);
            List<Integer> moments = clip.moments();
            int last = clip.frames.length - 1;
            for (int k = 0; review && !mode.equals("dense") && k < moments.size(); k++) {
                for (int side = 0; side < 2; side++) {
                    int x = (k + side * 4) * s;
                    scene.set(clip, side == 0 ? PoseScene.Framing.BODY : PoseScene.Framing.CLOSE, moments.get(k));
                    scene.setArea(x + 3, r * s + 3, x + s - 3, r * s + s - 3);
                    scene.draw(canvas, moments.get(k), 0, false,
                            side == 0 && k + 1 < moments.size() ? moments.get(k + 1) : -1);
                }
            }
            for (int k = 0; (!review || mode.equals("dense")) && k < (mode.equals("moments") ? moments.size() : n); k++) {
                boolean m = mode.equals("moments");
                float at = m ? moments.get(k) : mode.equals("turn") ? clip.posterIndex() : last * k / (n - 1f);
                scene.set(clip, !row[0].startsWith("W_") || mode.startsWith("close") ? PoseScene.Framing.CLOSE
                        : PoseScene.Framing.BODY, m ? moments.get(k) : -1);
                scene.setArea(k * s + 4, r * s + 4, k * s + s - 4, r * s + s - 4);
                float yaw = mode.equals("turn") ? (k - 2) * 0.5f : mode.equals("own") ? k * (float) Math.PI / 4
                        : mode.equals("closeturn") ? (k - 2) * 0.6f : 0;
                scene.draw(canvas, at, yaw, false, m && k + 1 < moments.size() ? moments.get(k + 1) : -1);
            }
            canvas.drawText(rows[r], 8, r * s + 32, text);
        }
        try (FileOutputStream o = new FileOutputStream(System.getenv("SHEET_OUT"))) {
            out.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    /** The covers of all the signs: SHEET_COVERS=covers.png */
    @Test
    public void covers() throws Exception {
        String to = System.getenv("SHEET_COVERS");
        Assume.assumeTrue("no covers requested", to != null);
        int n = 11, s = 200;
        Context c = RuntimeEnvironment.getApplication();
        c.setTheme(R.style.Theme_LSMovil);
        PoseLibrary lib = TestAssets.poses();
        Bitmap out = Bitmap.createBitmap(n * s, n * s, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(c.getColor(R.color.stage));
        PoseScene scene = new PoseScene(c);
        int k = 0;
        for (com.example.lsmovil.catalog.Sign sign : TestAssets.catalog().all()) {
            PoseClip clip = lib.clip(sign.id);
            int x = k % n * s, y = k++ / n * s;
            scene.set(clip, sign.id.startsWith("W_") ? PoseScene.Framing.BODY : PoseScene.Framing.CLOSE, clip.posterIndex());
            scene.setArea(x + 2, y + 2, x + s - 2, y + s - 2);
            scene.draw(canvas, clip.posterIndex(), 0, false, -1);
        }
        try (FileOutputStream o = new FileOutputStream(to)) {
            out.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
