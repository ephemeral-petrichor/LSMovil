package com.example.lsmovil.three;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import com.google.android.filament.ColorGrading;
import com.google.android.filament.Engine;
import com.google.android.filament.Fence;
import com.google.android.filament.Filament;
import com.google.android.filament.IndexBuffer;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.Material;
import com.google.android.filament.Renderer;
import com.google.android.filament.Texture;
import com.google.android.filament.ToneMapper;
import com.google.android.filament.VertexBuffer;
import com.google.android.filament.VertexBuffer.AttributeType;
import com.google.android.filament.VertexBuffer.VertexAttribute;
import com.google.android.filament.android.TextureHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * The 3D engine and everything that the stages share. It exists only while some stage is on
 * screen, and all of it lives on the main thread.
 */
public final class Studio {
    private static final String TAG = "Studio";
    private static final String FOLDER = "tres/";
    private static Boolean supported;
    private static Studio current;

    /** A place where signs are performed, with its own light. */
    static final class Place {
        Texture picture;
        Texture reflections;
        IndirectLight light;
        float[] direction, color, fill;
        String air;
    }

    private final Context context;
    final Engine engine;
    final Skeleton skeleton;
    final ColorGrading grading;
    private final Map<String, PartData> data;
    private final Map<String, Mesh> meshes = new HashMap<>();
    private final Map<String, Material> materials = new HashMap<>();
    private final Map<String, Place> places = new HashMap<>();
    private final JSONObject placeInfo;
    private VertexBuffer wallVertices;
    private IndexBuffer wallIndices;
    private int users;
    /** Going from one screen to the next should not start everything again. */
    private static final long LINGER_MS = 30_000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static FutureTask<Map<String, PartData>> warm;
    private final Runnable leave = this::leave;
    private static final long CHECK_MS = 40;
    private final ArrayDeque<Renderer> renderers = new ArrayDeque<>();
    private final ArrayDeque<Fence> fences = new ArrayDeque<>();
    private final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
    /** Pictures that the driver has not started yet. */
    private final ArrayDeque<Fence> pictures = new ArrayDeque<>();
    /** Photographs may wait longer than the stage, which sends pictures all the time and would leave no place. */
    static final int MOST_LIVE = 3, MOST_PHOTOS = 6;
    private final Runnable check = this::check;

    /** Whether this phone can show the stage in 3D. The answer does not change while the app runs. */
    public static boolean supported(Context c) {
        if (supported == null) {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            boolean able = am.getDeviceConfigurationInfo().reqGlEsVersion >= 0x30000 && !am.isLowRamDevice();
            if (able) {
                try {
                    Filament.init();
                } catch (LinkageError e) {
                    Log.w(TAG, "3D is not available", e);
                    able = false;
                }
            }
            supported = able;
        }
        return supported;
    }

    /** @return null when the engine cannot start, and then the flat drawing takes its place */
    static Studio open(Context c) {
        if (!supported(c)) {
            return null;
        }
        if (current == null) {
            try {
                current = new Studio(c.getApplicationContext());
            } catch (IOException | JSONException | RuntimeException | LinkageError e) {
                Log.e(TAG, "The 3D stage could not start", e);
                supported = false;
                return null;
            }
        }
        MAIN.removeCallbacks(current.leave);
        current.users++;
        return current;
    }

    void close() {
        if (--users == 0) {
            MAIN.postDelayed(leave, LINGER_MS);
        }
    }

    private void leave() {
        if (users == 0 && current == this) {
            if (!fences.isEmpty()) {
                MAIN.postDelayed(leave, 1000);
                return;
            }
            current = null;
            destroy();
        }
    }

    /** Reads the meshes in the background, so that the first stage opens faster. */
    public static void warmUp(Context c) {
        Context app = c.getApplicationContext();
        if (warm == null) {
            warm = new FutureTask<>(() -> {
                Map<String, PartData> out = new HashMap<>();
                for (String file : new String[]{"cuerpo.bin", "manos.bin", "peinados.bin"}) {
                    out.putAll(PartData.parse(asset(app, file)));
                }
                return out;
            });
            Thread t = new Thread(warm, "meshes");
            t.setPriority(Thread.NORM_PRIORITY - 1);
            t.start();
        }
    }

    private Studio(Context c) throws IOException, JSONException {
        context = c;
        warmUp(c);
        try {
            data = warm.get();
        } catch (ExecutionException | InterruptedException e) {
            throw new IOException("Meshes are damaged", e);
        }
        skeleton = new Skeleton(asset("huesos.bin"));
        placeInfo = new JSONObject(new String(asset("lugares.json"), StandardCharsets.UTF_8));
        long start = SystemClock.uptimeMillis();
        engine = Engine.create();
        Log.d(TAG, "Engine ready in " + (SystemClock.uptimeMillis() - start) + " ms");
        grading = new ColorGrading.Builder().toneMapper(new ToneMapper.Filmic())
                .contrast(1.02f).vibrance(1.05f).build(engine);
    }

    private byte[] asset(String name) throws IOException {
        return asset(context, name);
    }

    static byte[] asset(Context context, String name) throws IOException {
        try (InputStream in = context.getAssets().open(FOLDER + name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, in.available()));
            byte[] buffer = new byte[65536];
            for (int n = in.read(buffer); n > 0; n = in.read(buffer)) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    Mesh mesh(String name) {
        Mesh m = meshes.get(name);
        if (m == null) {
            PartData d = data.get(name);
            if (d == null) {
                throw new IllegalArgumentException("There is no mesh " + name);
            }
            m = new Mesh(engine, d);
            meshes.put(name, m);
        }
        return m;
    }

    Material material(String name) {
        Material m = materials.get(name);
        if (m == null) {
            try {
                ByteBuffer b = direct(asset(name + ".filamat"));
                m = new Material.Builder().payload(b, b.remaining()).build(engine);
            } catch (IOException e) {
                throw new IllegalStateException("App content is damaged", e);
            }
            materials.put(name, m);
        }
        return m;
    }

    private static ByteBuffer direct(byte[] a) {
        ByteBuffer b = ByteBuffer.allocateDirect(a.length).order(ByteOrder.nativeOrder());
        b.put(a).flip();
        return b;
    }

    // Places

    Place place(String name) {
        Place p = places.get(name);
        if (p == null) {
            try {
                p = load(name);
            } catch (IOException | JSONException e) {
                throw new IllegalStateException("App content is damaged", e);
            }
            places.put(name, p);
        }
        return p;
    }

    private Place load(String name) throws IOException, JSONException {
        Place p = new Place();
        JSONObject info = placeInfo.getJSONObject(name);
        p.direction = floats(info.getJSONArray("light"));
        p.color = floats(info.getJSONArray("color"));
        p.fill = floats(info.getJSONArray("fill"));
        p.air = info.getString("particles");
        byte[] webp = asset(name + ".webp");
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPremultiplied = false;
        Bitmap b = BitmapFactory.decodeByteArray(webp, 0, webp.length, o);
        int levels = 32 - Integer.numberOfLeadingZeros(Math.max(b.getWidth(), b.getHeight()));
        p.picture = new Texture.Builder().width(b.getWidth()).height(b.getHeight()).levels(levels)
                .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.SRGB8_A8)
                .usage(Texture.Usage.DEFAULT | Texture.Usage.GEN_MIPMAPPABLE).build(engine);
        TextureHelper.setBitmap(engine, p.picture, 0, b);
        p.picture.generateMipmaps(engine);
        p.reflections = cube(asset(name + ".ktx"));
        p.light = new IndirectLight.Builder().reflections(p.reflections)
                .irradiance(3, floats(info.getJSONArray("sh"))).intensity(1.6f).build(engine);
        return p;
    }

    private static float[] floats(JSONArray a) throws JSONException {
        float[] out = new float[a.length()];
        for (int i = 0; i < out.length; i++) {
            out[i] = (float) a.getDouble(i);
        }
        return out;
    }

    /** Reads the cube that cmgen writes: a KTX 1 file with packed floats and one blur per level. */
    private Texture cube(byte[] file) throws IOException {
        ByteBuffer b = direct(file);
        int width = b.getInt(36), faces = b.getInt(52), levels = b.getInt(56), at = 64 + b.getInt(60);
        if (faces != 6 || b.getInt(12) != 0x04030201) {
            throw new IOException("Not a cube map");
        }
        Texture t = new Texture.Builder().width(width).height(width).levels(levels)
                .sampler(Texture.Sampler.SAMPLER_CUBEMAP).format(Texture.InternalFormat.R11F_G11F_B10F).build(engine);
        for (int level = 0; level < levels; level++) {
            int face = b.getInt(at), side = Math.max(1, width >> level);
            at += 4;
            // Filament for Android measures smaller levels wrong unless they go row by row.
            int rows = level == 0 ? side : 1, bytes = face / side * rows;
            for (int f = 0; f < 6; f++) {
                for (int y = 0; y < side; y += rows) {
                    int from = at + f * face + face / side * y;
                    b.position(from).limit(from + bytes);
                    ByteBuffer pixels = b.slice().order(ByteOrder.nativeOrder());
                    b.clear();
                    t.setImage(engine, level, 0, y, f, side, rows, 1, new Texture.PixelBufferDescriptor(pixels,
                            Texture.Format.RGB, Texture.Type.UINT_10F_11F_11F_REV));
                }
            }
            at += face * 6;
        }
        return t;
    }

    /** The backdrop: half a cylinder with the picture, and its mirror image behind the viewer. */
    VertexBuffer wall() {
        if (wallVertices == null) {
            // Above and below the picture its edge continues, for very wide shots.
            float[] heights = {-9f, -3.4f, 4.6f, 9f}, vs = {0, 0, 1, 1};
            int cols = 96, n = heights.length;
            ByteBuffer pos = ByteBuffer.allocateDirect((cols + 1) * n * 12).order(ByteOrder.nativeOrder());
            ByteBuffer uv = ByteBuffer.allocateDirect((cols + 1) * n * 8).order(ByteOrder.nativeOrder());
            ByteBuffer tri = ByteBuffer.allocateDirect(cols * (n - 1) * 12).order(ByteOrder.nativeOrder());
            for (int i = 0; i <= cols; i++) {
                double a = 2 * Math.PI * i / cols - Math.PI;
                float u = (float) (a / Math.PI + 0.5);
                u = u < 0 ? -u : u > 1 ? 2 - u : u;
                for (int k = 0; k < n; k++) {
                    pos.putFloat((float) Math.sin(a) * 6f).putFloat(heights[k])
                            .putFloat(-(float) Math.cos(a) * 6f);
                    uv.putFloat(u).putFloat(vs[k]);
                }
                for (int k = 0; i < cols && k < n - 1; k++) {
                    int v = i * n + k;
                    for (int c : new int[]{v, v + 1, v + n + 1, v, v + n + 1, v + n}) {
                        tri.putShort((short) c);
                    }
                }
            }
            pos.flip();
            uv.flip();
            tri.flip();
            wallVertices = new VertexBuffer.Builder().vertexCount((cols + 1) * n).bufferCount(2)
                    .attribute(VertexAttribute.POSITION, 0, AttributeType.FLOAT3)
                    .attribute(VertexAttribute.UV0, 1, AttributeType.FLOAT2).build(engine);
            wallVertices.setBufferAt(engine, 0, pos);
            wallVertices.setBufferAt(engine, 1, uv);
            wallIndices = new IndexBuffer.Builder().indexCount(cols * (n - 1) * 6)
                    .bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine);
            wallIndices.setBuffer(engine, tri);
        }
        return wallVertices;
    }

    IndexBuffer wallIndices() {
        return wallIndices;
    }

    // Closing without waiting

    /** Destroying one waits for the driver, so they are lent again and again. */
    Renderer renderer() {
        Renderer r = renderers.poll();
        return r != null ? r : engine.createRenderer();
    }

    void recycle(Renderer r) {
        renderers.push(r);
    }

    /** Does something when the driver has finished everything that was asked until now. */
    void later(Runnable task) {
        fences.add(engine.createFence());
        tasks.add(task);
        engine.flush();
        MAIN.removeCallbacks(check);
        MAIN.postDelayed(check, CHECK_MS);
    }

    /** Call it after every picture. */
    void sent() {
        pictures.add(engine.createFence());
    }

    /**
     * Whether the driver is busy, for example with new shaders, which can take seconds. Its queue is small: a picture
     * sent when it is full stops the main thread, and Android says that the app does not respond.
     *
     * @param most how many pictures may wait
     */
    boolean isBehind(int most) {
        while (!pictures.isEmpty()
                && pictures.peek().wait(Fence.Mode.DONT_FLUSH, 0) != Fence.FenceStatus.TIMEOUT_EXPIRED) {
            engine.destroyFence(pictures.poll());
        }
        return pictures.size() >= most;
    }

    private void check() {
        while (!fences.isEmpty()
                && fences.peek().wait(Fence.Mode.FLUSH, 0) != Fence.FenceStatus.TIMEOUT_EXPIRED) {
            engine.destroyFence(fences.poll());
            tasks.poll().run();
        }
        if (!fences.isEmpty()) {
            MAIN.postDelayed(check, CHECK_MS);
        }
    }

    private void destroy() {
        MAIN.removeCallbacks(check);
        for (Renderer r : renderers) {
            engine.destroyRenderer(r);
        }
        for (Fence f : fences) {
            engine.destroyFence(f);
        }
        for (Fence f : pictures) {
            engine.destroyFence(f);
        }
        for (Mesh m : meshes.values()) {
            m.destroy(engine);
        }
        for (Place p : places.values()) {
            engine.destroyIndirectLight(p.light);
            engine.destroyTexture(p.picture);
            engine.destroyTexture(p.reflections);
        }
        if (wallVertices != null) {
            engine.destroyVertexBuffer(wallVertices);
            engine.destroyIndexBuffer(wallIndices);
        }
        for (Material m : materials.values()) {
            engine.destroyMaterial(m);
        }
        engine.destroyColorGrading(grading);
        engine.destroy();
        for (Runnable task : tasks) {
            task.run();
        }
    }
}
