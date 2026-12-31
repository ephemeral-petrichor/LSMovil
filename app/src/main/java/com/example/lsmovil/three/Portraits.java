package com.example.lsmovil.three;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.lsmovil.BuildConfig;
import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Face;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.data.Settings;
import com.example.lsmovil.domain.Look;
import com.example.lsmovil.domain.Piece;
import com.google.android.filament.Camera;
import com.google.android.filament.EntityManager;
import com.google.android.filament.LightManager;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.Renderer;
import com.google.android.filament.Scene;
import com.google.android.filament.SwapChain;
import com.google.android.filament.SwapChainFlags;
import com.google.android.filament.Texture;
import com.google.android.filament.View;
import com.google.android.filament.Viewport;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Photographs of the signer for lists and buttons, with the clothes that the learner chose. They
 * are taken once, one at a time, and kept in the cache of the app.
 */
public final class Portraits {
    public interface Ready {
        void onPhoto(Bitmap photo);
    }

    private static final String TAG = "Portraits";
    private static final int LARGEST = 720, ROOM = 960;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Portraits current;

    /** What to photograph. */
    public static final class Shot {
        final PoseClip clip;
        float seconds;
        int first, last;
        boolean near;
        /** Clothes for this picture only, or null to use the ones of the learner. */
        Look look;
        /** Expression of a portrait without a sign. */
        Face face;
        /** Shows the piece of the collection instead of the signer. */
        Piece piece;
        /** Fills the picture with the place of the look. Without it, the picture is transparent. */
        boolean scenery;
        float yaw;
        private String faceOf = "";
        float[] window;
        // Only for videos.
        boolean mirror, once;
        int top, bottom;
        PoseClip before;
        float beforeSeconds, mix = 1;

        /** @param clip the sign, or null for the signer with the arms down */
        public Shot(@Nullable PoseClip clip, float seconds) {
            this.clip = clip;
            this.seconds = seconds;
            first = last = clip == null ? 0 : Math.round(seconds * clip.fps);
        }

        /** The frames that have to fit in the picture. */
        public Shot fit(int first, int last, boolean near) {
            this.first = first;
            this.last = last;
            this.near = near;
            return this;
        }

        public Shot wearing(Look look) {
            this.look = look;
            return this;
        }

        /** The head alone, as large as possible, with the expression of a sign. */
        public Shot face(Face face, String sign) {
            this.face = face;
            faceOf = sign;
            return frame(0, 0.70f, 0.42f, 0.47f);
        }

        public Shot piece(Piece piece) {
            this.piece = piece;
            return this;
        }

        /** Frames a rectangle of the stage: its middle and half of its size. */
        public Shot frame(float x, float y, float halfWidth, float halfHeight) {
            window = new float[]{x, y, 0, halfWidth, halfHeight};
            return this;
        }

        public Shot inPlace(float yaw) {
            scenery = true;
            this.yaw = yaw;
            return this;
        }

        String key() {
            return (clip == null ? faceOf : clip.id) + (window == null ? "" : java.util.Arrays.hashCode(window)) + "_" + Math.round(seconds * 100) + "_" + first + "_" + last + (near ? "c" : "b")
                    + (piece == null ? "" : piece.name()) + (scenery ? "s" + Math.round(yaw * 100) : "")
                    + (look == null ? "" : Integer.toHexString(look.encode().hashCode()));
        }
    }

    private static final class Order {
        final Object owner;
        final Shot shot;
        final float[] frame;
        final int w, h;
        final boolean keep;
        final String key;
        final Ready ready;

        Order(Object owner, Shot shot, float[] frame, int w, int h, boolean keep, String key, Ready ready) {
            this.owner = owner;
            this.shot = shot;
            this.frame = frame;
            this.w = w;
            this.h = h;
            this.keep = keep;
            this.key = key;
            this.ready = ready;
        }
    }

    private final Context app;
    private final ExecutorService disk = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(28 << 20) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };
    private final ArrayDeque<Order> orders = new ArrayDeque<>();
    private final Skeleton bones;
    private String wearing;
    private File folder;

    // The dark room. It exists only while there are photographs to take.
    private Studio studio;
    private Scene scene;
    private View view;
    private Camera camera;
    private Renderer renderer;
    private SwapChain chain;
    private Signer signer;
    private Trail trail;
    private Tips tips;
    private PoseClip tipsOf;
    private Statue statue;
    private MaterialInstance wallPaint;
    private int wall;
    private Studio.Place lit;
    private int cameraEntity, sun;
    private boolean working;
    /** Photographs that the driver has not given back yet. */
    private int developing;
    private final Runnable work = this::work, leave = this::closeRoom;

    /** @return null when signs are shown with the drawing */
    @Nullable
    public static Portraits of(Context c) {
        Settings s = LsmApp.from(c).settings();
        if (!s.threeD() || !Studio.supported(c)) {
            return null;
        }
        if (current == null) {
            try {
                current = new Portraits(c.getApplicationContext());
            } catch (IOException e) {
                Log.e(TAG, "Photographs are not available", e);
                return null;
            }
        }
        current.dress(s.look(), s.fingerColors());
        return current;
    }

    private Portraits(Context app) throws IOException {
        this.app = app;
        bones = new Skeleton(Studio.asset(app, "huesos.bin"));
    }

    /** The clothes are part of every photograph, so new ones start another album. */
    private void dress(Look look, boolean colors) {
        Look worn = new Look(look);
        // Photographs have no backdrop.
        worn.wear(Look.Slot.PLACE, "estudio");
        String now = worn.encode() + colors + BuildConfig.VERSION_CODE;
        if (now.equals(wearing)) {
            return;
        }
        wearing = now;
        memory.evictAll();
        orders.clear();
        closeRoom();
        File all = new File(app.getCacheDir(), "retratos");
        File mine = folder = new File(all, Integer.toHexString(now.hashCode()));
        disk.execute(() -> {
            File[] old = all.listFiles();
            for (File f : old == null ? new File[0] : old) {
                if (!f.equals(mine)) {
                    File[] photos = f.listFiles();
                    for (File p : photos == null ? new File[0] : photos) {
                        p.delete();
                    }
                    f.delete();
                }
            }
            mine.mkdirs();
        });
    }

    /** What a whole sign needs: middle of the picture and half its size. */
    float[] around(PoseClip clip, boolean near) {
        return Lens.around(clip, 0, clip.frames.length - 1, near, bones);
    }

    /** Where the camera stands for a sign, to draw paths over the photograph. */
    Lens lens(PoseClip clip, int first, int last, boolean near, int w, int h) {
        Lens l = new Lens();
        float[] f = Lens.around(clip, first, last, near, bones);
        float air = near ? 0.10f : 0.04f;
        f[3] += air;
        f[4] += air;
        System.arraycopy(f, 0, l.frame, 0, 5);
        l.pitch = 0.02f;
        l.hold(clip, first, last, bones, w, h);
        return l;
    }

    /**
     * Path of a point of the hands, as pairs from 0 to 1 inside the photograph.
     *
     * @param point one of the 21 points of the hand
     */
    public float[] path(PoseClip clip, int first, int last, boolean near, int w, int h, boolean leftHand, int point,
                        int from, int to) {
        Lens l = lens(clip, first, last, near, w, h);
        float[] out = new float[(to - from + 1) * 2];
        int at = (leftHand ? Pose.LEFT : Pose.RIGHT) + point * 3;
        for (int i = from; i <= to; i++) {
            float[] p = Pose.of(clip, i / clip.fps, bones).p;
            l.project(p[at], p[at + 1], p[at + 2], out, (i - from) * 2);
        }
        return out;
    }

    /**
     * Asks for a photograph. The answer comes on the main thread, at once when it is in memory.
     *
     * @param keep whether it is worth saving for the next time
     */
    public void request(Object owner, Shot shot, int w, int h, boolean keep, Ready ready) {
        float k = Math.min(1, (shot.once ? ROOM : LARGEST) / (float) Math.max(w, h));
        int pw = Math.max(16, Math.round(w * k)), ph = Math.max(16, Math.round(h * k));
        String key = shot.key() + "_" + pw + "x" + ph;
        Bitmap b = memory.get(key);
        if (b != null) {
            ready.onPhoto(b);
            return;
        }
        float[] frame = shot.piece != null ? Statue.FRAME : shot.window != null ? shot.window
                : lens(shot.clip, shot.first, shot.last, shot.near, pw, ph).frame;
        Order o = new Order(owner, shot, frame, pw, ph, keep, key, ready);
        if (!keep) {
            enqueue(o);
            return;
        }
        File f = new File(folder, key + ".webp");
        disk.execute(() -> {
            Bitmap saved = f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null;
            MAIN.post(() -> {
                if (saved != null) {
                    memory.put(key, saved);
                    ready.onPhoto(saved);
                } else {
                    enqueue(o);
                }
            });
        });
    }

    public void cancel(Object owner) {
        for (Iterator<Order> it = orders.iterator(); it.hasNext(); ) {
            if (it.next().owner == owner) {
                it.remove();
            }
        }
    }

    private void enqueue(Order o) {
        orders.add(o);
        if (!working) {
            working = true;
            MAIN.removeCallbacks(leave);
            MAIN.post(work);
        }
    }

    // The dark room

    private boolean openRoom() {
        if (studio != null) {
            return true;
        }
        studio = Studio.open(app);
        if (studio == null) {
            return false;
        }
        scene = studio.engine.createScene();
        view = studio.engine.createView();
        renderer = studio.renderer();
        cameraEntity = EntityManager.get().create();
        camera = studio.engine.createCamera(cameraEntity);
        camera.setExposure(1f);
        view.setCamera(camera);
        view.setScene(scene);
        view.setBlendMode(View.BlendMode.TRANSLUCENT);
        view.setColorGrading(studio.grading);
        view.setAntiAliasing(View.AntiAliasing.NONE);
        View.MultiSampleAntiAliasingOptions m = new View.MultiSampleAntiAliasingOptions();
        m.enabled = true;
        view.setMultiSampleAntiAliasingOptions(m);
        Renderer.ClearOptions clear = new Renderer.ClearOptions();
        clear.clear = true;
        clear.clearColor = new double[]{0, 0, 0, 0};
        renderer.setClearOptions(clear);
        chain = studio.engine.createSwapChain(ROOM, ROOM, SwapChainFlags.CONFIG_TRANSPARENT);
        sun = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.DIRECTIONAL).castShadows(true)
                .direction(0, -1, -1).intensity(2.5f).build(studio.engine, sun);
        scene.addEntity(sun);
        int[] ids = {R.color.finger_thumb, R.color.finger_index, R.color.finger_middle, R.color.finger_ring,
                R.color.finger_pinky}, colors = new int[5];
        for (int i = 0; i < 5; i++) {
            colors[i] = ContextCompat.getColor(app, ids[i]);
        }
        Settings s = LsmApp.from(app).settings();
        signer = new Signer(studio, scene, colors);
        signer.setTint(s.fingerColors() ? SignerStage.TINT : 0f);
        trail = new Trail(studio, scene, s.fingerColors() ? colors : new int[]{-1, -1, -1, -1, -1});
        statue = new Statue(studio, scene);
        wallPaint = studio.material("backdrop").createInstance();
        wall = Stage.wall(studio, wallPaint);
        lit = null;
        return true;
    }

    private void closeRoom() {
        MAIN.removeCallbacks(leave);
        if (studio == null) {
            return;
        }
        trail.destroy();
        signer.destroy();
        statue.destroy();
        scene.removeEntity(wall);
        studio.engine.destroyEntity(wall);
        EntityManager.get().destroy(wall);
        studio.engine.destroyMaterialInstance(wallPaint);
        scene.removeEntity(sun);
        studio.engine.destroyEntity(sun);
        EntityManager.get().destroy(sun);
        studio.engine.destroySwapChain(chain);
        studio.recycle(renderer);
        studio.engine.destroyView(view);
        studio.engine.destroyScene(scene);
        studio.engine.destroyCameraComponent(cameraEntity);
        EntityManager.get().destroy(cameraEntity);
        studio.close();
        studio = null;
        developing = 0;
    }

    private void work() {
        Order o = orders.peek();
        if (o == null && developing > 0 && studio != null) {
            // The driver gives a photograph back during a later frame, so the last one needs some more.
            if (renderer.beginFrame(chain, System.nanoTime())) {
                renderer.endFrame();
            }
            MAIN.postDelayed(work, 16);
            return;
        }
        if (o == null || !openRoom()) {
            working = false;
            orders.clear();
            MAIN.postDelayed(leave, 4000);
            return;
        }
        if (studio.isBehind(Studio.MOST_PHOTOS)) {
            MAIN.postDelayed(work, 16);
            return;
        }
        // Filament sends colors and patterns when the frame begins, so everything has to be ready before.
        prepare(o);
        if (renderer.beginFrame(chain, System.nanoTime())) {
            orders.poll();
            take(o);
            renderer.endFrame();
            studio.sent();
        }
        // One per turn, so that scrolling stays smooth.
        MAIN.postDelayed(work, 6);
    }

    private void light(String name, boolean scenery) {
        Studio.Place p = studio.place(name);
        if (p != lit) {
            lit = p;
            scene.setIndirectLight(p.light);
            LightManager lights = studio.engine.getLightManager();
            int i = lights.getInstance(sun);
            lights.setDirection(i, -p.direction[0], -p.direction[1], -p.direction[2]);
            lights.setColor(i, p.color[0], p.color[1], p.color[2]);
            Stage.hang(wallPaint, p);
        }
        scene.removeEntity(wall);
        if (scenery) {
            scene.addEntity(wall);
        }
    }

    private void prepare(Order o) {
        Shot shot = o.shot;
        Look look = shot.look != null ? shot.look : LsmApp.from(app).settings().look();
        Lens l = new Lens();
        System.arraycopy(o.frame, 0, l.frame, 0, 5);
        l.pitch = 0.02f;
        l.yaw = shot.yaw;
        l.mirror = shot.mirror;
        l.top = shot.top;
        l.bottom = shot.bottom;
        l.aim(o.w, o.h);
        l.apply(camera, view);
        view.setViewport(new Viewport(0, 0, o.w, o.h));
        view.setBlendMode(shot.scenery ? View.BlendMode.OPAQUE : View.BlendMode.TRANSLUCENT);
        // Metal shows what is around it, and gold needs something warm.
        light(shot.scenery ? look.get(Look.Slot.PLACE) : shot.piece != null ? "plaza" : "estudio", shot.scenery);
        signer.setVisible(shot.piece == null);
        statue.setVisible(shot.piece != null);
        // Videos show the way of the fingers. Photographs have arrows for that.
        if (shot.once && shot.clip != null && shot.mix >= 1 && shot.clip.frames.length > 1) {
            if (tipsOf != shot.clip) {
                tipsOf = shot.clip;
                tips = new Tips(tipsOf, bones);
            }
            trail.show(tips, shot.seconds, l.eye);
        } else {
            trail.hide();
        }
        if (shot.piece != null) {
            statue.show(shot.clip, shot.piece);
            statue.turn(0.35f, 0);
            statue.setRim(lit.fill, 0.35f);
        } else {
            signer.wear(look);
            signer.setRim(lit.fill, 0.35f);
            Pose p = pose(shot.clip, shot.seconds);
            if (shot.face != null) {
                p.show(shot.face, 1);
            }
            if (shot.mix < 1) {
                p.blend(pose(shot.before, shot.beforeSeconds), shot.mix);
            }
            signer.pose(p, -1, l.eye);
        }
        view.setVisibleLayers(0xFF, 0xFF);
    }

    private Pose pose(@Nullable PoseClip clip, float seconds) {
        return clip == null ? Pose.rest(bones) : Pose.of(clip, seconds, bones);
    }

    private void take(Order o) {
        renderer.render(view);
        ByteBuffer pixels = ByteBuffer.allocateDirect(o.w * o.h * 4).order(ByteOrder.nativeOrder());
        String album = wearing;
        developing++;
        renderer.readPixels(0, 0, o.w, o.h, new Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA,
                Texture.Type.UBYTE, 1, 0, 0, 0, MAIN, () -> {
            developing = Math.max(0, developing - 1);
            if (!album.equals(wearing)) {
                return;
            }
            Bitmap b = Bitmap.createBitmap(o.w, o.h, Bitmap.Config.ARGB_8888);
            pixels.rewind();
            b.copyPixelsFromBuffer(pixels);
            if (!o.shot.once) {
                memory.put(o.key, b);
            }
            o.ready.onPhoto(b);
            if (o.keep) {
                save(b, new File(folder, o.key + ".webp"));
            }
        }));
    }

    private void save(Bitmap b, File f) {
        disk.execute(() -> {
            File part = new File(f.getPath() + ".part");
            try (OutputStream out = new FileOutputStream(part)) {
                b.compress(Bitmap.CompressFormat.WEBP, 92, out);
            } catch (IOException e) {
                Log.w(TAG, "Photograph not saved", e);
                return;
            }
            part.renameTo(f);
        });
    }
}
