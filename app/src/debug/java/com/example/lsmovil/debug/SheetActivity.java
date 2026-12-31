package com.example.lsmovil.debug;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.Log;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.PoseLibrary;
import com.example.lsmovil.three.Portraits;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Development tool: many moments of many signs in one picture, to review them side by side.
 *
 * <pre>adb shell am start -n com.example.lsmovil/.debug.SheetActivity -e signs W_gato:4,W_gato:10 --ef yaw 0.8
 * adb pull /sdcard/Android/data/com.example.lsmovil/files/sheet.png</pre>
 *
 * A poses.bin in that folder is used instead of the one of the app. Without a frame, it shows the cover of the sign.
 */
public class SheetActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        show(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        show(intent);
    }

    private void show(Intent i) {
        String[] cells = i.getStringExtra("signs").split(",");
        int w = i.getIntExtra("w", 200), h = i.getIntExtra("h", 240), per = i.getIntExtra("per", 10);
        float yaw = i.getFloatExtra("yaw", 0);
        boolean near = i.getBooleanExtra("near", false), place = i.getBooleanExtra("place", true);
        File folder = getExternalFilesDir(null), out = new File(folder, "sheet.png");
        out.delete();
        LsmApp app = LsmApp.from(this);
        PoseLibrary poses = app.poses();
        File mine = new File(folder, "poses.bin");
        if (mine.exists()) {
            try (RandomAccessFile f = new RandomAccessFile(mine, "r")) {
                byte[] all = new byte[(int) f.length()];
                f.readFully(all);
                poses = PoseLibrary.parse(all, app.catalog());
            } catch (IOException e) {
                Log.e("Sheet", "Poses not read", e);
            }
        }
        Bitmap sheet = Bitmap.createBitmap(w * per, h * ((cells.length + per - 1) / per), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        canvas.drawColor(0xFF10304B);
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        ink.setColor(0xFFFFFFFF);
        ink.setTextSize(h * 0.06f);
        int[] left = {cells.length};
        for (int n = 0; n < cells.length; n++) {
            String[] part = cells[n].split(":");
            PoseClip clip = poses.clip(part[0]);
            int frame = part.length > 1 ? Math.min(Integer.parseInt(part[1]), clip.frames.length - 1) : clip.posterIndex();
            // Pictures are kept in memory by name, so the time tells apart the poses of every run.
            Portraits.Shot shot = new Portraits.Shot(clip, frame / clip.fps + 1e-4f).fit(0, clip.frames.length - 1, near);
            if (place) {
                shot.inPlace(yaw);
            }
            if (part.length == 1) {
                boolean draws = !clip.hasBody && clip.hasMotion;
                shot.fit(draws ? 0 : frame, draws ? clip.frames.length - 1 : frame, near || !clip.hasBody);
            }
            float x = n % per * w, y = n / per * h;
            String name = cells[n];
            Portraits.of(this).request(sheet, shot, w * 2, h * 2, false, b -> {
                canvas.drawBitmap(b, null, new RectF(x, y, x + w, y + h), ink);
                canvas.drawText(name, x + 4, y + h * 0.07f, ink);
                if (--left[0] == 0) {
                    try (FileOutputStream f = new FileOutputStream(out)) {
                        sheet.compress(Bitmap.CompressFormat.PNG, 100, f);
                        Log.i("Sheet", "ready");
                    } catch (IOException e) {
                        Log.e("Sheet", "Not saved", e);
                    }
                }
            });
        }
    }
}
