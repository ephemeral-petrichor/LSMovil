package com.example.lsmovil.three;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.ImageView;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small pictures of the places, for lists. */
public final class Scenery {
    private static final int SHRINK = 8;
    private static final Map<String, Bitmap> READY = new HashMap<>();
    private static final ExecutorService DISK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Scenery() {
    }

    /** Call it from the main thread. The view may get the picture a moment later. */
    public static void show(ImageView view, String place) {
        view.setTag(place);
        Bitmap b = READY.get(place);
        view.setImageBitmap(b);
        if (b != null) {
            return;
        }
        Context app = view.getContext().getApplicationContext();
        DISK.execute(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = SHRINK;
            try {
                byte[] file = Studio.asset(app, place + ".webp");
                Bitmap all = BitmapFactory.decodeByteArray(file, 0, file.length, o);
                // The middle of the picture is what is seen behind the signer.
                int side = Math.round(all.getWidth() * 0.4f), h = Math.min(all.getHeight(), side);
                Bitmap middle = Bitmap.createBitmap(all, (all.getWidth() - side) / 2, (all.getHeight() - h) / 2, side, h);
                MAIN.post(() -> {
                    READY.put(place, middle);
                    if (place.equals(view.getTag())) {
                        view.setImageBitmap(middle);
                    }
                });
            } catch (IOException e) {
                Log.w("Scenery", "Picture not found", e);
            }
        });
    }
}
