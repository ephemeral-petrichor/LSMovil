package com.example.lsmovil.three;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.SurfaceTexture;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.lsmovil.ui.widget.PoseView;
import com.google.android.filament.Box;
import com.google.android.filament.Camera;
import com.google.android.filament.EntityManager;
import com.google.android.filament.LightManager;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.RenderableManager;
import com.google.android.filament.Renderer;
import com.google.android.filament.Scene;
import com.google.android.filament.SwapChain;
import com.google.android.filament.TextureSampler;
import com.google.android.filament.Viewport;

/** A window to the 3D world: place, light, camera and touch. Subclasses put someone on it. */
public abstract class Stage extends TextureView implements Choreographer.FrameCallback,
        TextureView.SurfaceTextureListener {
    /** Hidden until the first picture is ready. With 0 the system would never ask for one. */
    private static final float HIDDEN = 0.01f;
    /** Screens of 90 or 120 Hz are drawn at half the pace, which is enough and saves battery. */
    private static final long FRAME_NS = 14_000_000L;

    private Studio studio;
    private Scene scene;
    private com.google.android.filament.View view;
    private Camera camera;
    private Renderer renderer;
    private Surface window;
    /** The engine of the scene that was just closed, until its window is gone too. */
    private Studio last;
    private SwapChain chain;
    private MaterialInstance wallPaint;
    private int cameraEntity, sun, wall;
    private String place = "estudio";
    private Air air;

    private int width, height;
    private boolean running, failed, seen;
    private long lastFrame;
    private double time;
    private int settle;

    private static final int WINDOW = 120;
    private static final float ENOUGH = 0.45f;
    /** From 2, everything, to 0. What one scene learns about the phone is good for the next ones. */
    private static int detail = 2;
    private static final int MANY = 4;
    private int shownDetail, turns, pictures, slow;
    private long opened;

    /** What the camera looks at: middle of the picture and half its size, now and wanted. */
    private final float[] frame = {0, 0.2f, 0, 0.8f, 1.1f}, frameGoal = frame.clone();
    private final Lens lens = new Lens();
    private float yaw, yawGoal, pitch, pitchGoal;
    private boolean jump = true;
    private boolean mirror;
    private float[] light = {0, 1, 1};

    private final int slop;
    private boolean turnable;
    private float middleYaw, maxYaw = Float.MAX_VALUE;
    private boolean inside;
    private float downX, downY, downYaw, downPitch;
    private boolean dragging;
    /** Speed that stays after the finger leaves. */
    private float spin;

    protected Stage(Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setAlpha(HIDDEN);
        setSurfaceTextureListener(this);
    }

    // Life of the scene

    protected abstract void onCreate(Studio studio, Scene scene);

    /** @param time seconds since the scene opened, or a negative number when nothing should move alone */
    protected abstract void onFrame(float dt, double time, float[] camera);

    protected abstract void onDestroy();

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (isInEditMode() || studio != null || failed) {
            return;
        }
        long start = SystemClock.uptimeMillis();
        opened = start;
        studio = Studio.open(getContext());
        if (studio == null) {
            failed = true;
            giveUp();
            return;
        }
        scene = studio.engine.createScene();
        view = studio.engine.createView();
        renderer = studio.renderer();
        Renderer.ClearOptions clear = new Renderer.ClearOptions();
        clear.clear = true;
        renderer.setClearOptions(clear);
        cameraEntity = EntityManager.get().create();
        camera = studio.engine.createCamera(cameraEntity);
        camera.setExposure(1f);
        view.setCamera(camera);
        view.setScene(scene);
        view.setVisibleLayers(0xFF, 0xFF);
        quality();
        buildPlace();
        air = new Air(studio, scene);
        onCreate(studio, scene);
        applyPlace();
        if (isAvailable()) {
            openWindow(getSurfaceTexture(), getWidth(), getHeight());
        }
        Log.d("Stage", "Scene ready in " + (SystemClock.uptimeMillis() - start) + " ms");
        resume();
    }

    /** The phone could not start the engine after all. The screen opens again, now with the drawing. */
    private void giveUp() {
        Context c = getContext();
        while (c instanceof ContextWrapper && !(c instanceof Activity)) {
            c = ((ContextWrapper) c).getBaseContext();
        }
        if (c instanceof Activity) {
            post(((Activity) c)::recreate);
        }
    }

    // Window. The driver may be busy for long, for example with new shaders. Waiting for it here
    // would freeze the app, so whatever it uses is let go later.

    private void openWindow(SurfaceTexture texture, int w, int h) {
        closeWindow();
        window = new Surface(texture);
        chain = studio.engine.createSwapChain(window);
        resize(w, h);
        resume();
    }

    private void resize(int w, int h) {
        width = w;
        height = h;
        view.setViewport(new Viewport(0, 0, w, h));
        jump = true;
        refresh();
    }

    private void closeWindow() {
        if (chain != null) {
            studio.engine.destroySwapChain(chain);
            chain = null;
            studio.later(window::release);
            window = null;
        }
    }

    @Override
    public void onSurfaceTextureAvailable(@NonNull SurfaceTexture texture, int w, int h) {
        if (studio != null) {
            openWindow(texture, w, h);
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture texture, int w, int h) {
        if (studio != null) {
            resize(w, h);
        }
    }

    @Override
    public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture texture) {
        // When the view leaves the screen, this comes after the scene is closed.
        Studio s = studio != null ? studio : last;
        last = null;
        if (s == null) {
            return true;
        }
        if (studio != null) {
            closeWindow();
        }
        s.later(texture::release);
        return false;
    }

    @Override
    public void onSurfaceTextureUpdated(@NonNull SurfaceTexture texture) {
    }

    @Override
    protected void onDetachedFromWindow() {
        pause();
        if (studio != null) {
            closeWindow();
            onDestroy();
            air.destroy();
            for (int e : new int[]{sun, wall}) {
                scene.removeEntity(e);
                studio.engine.destroyEntity(e);
                EntityManager.get().destroy(e);
            }
            studio.engine.destroyMaterialInstance(wallPaint);
            studio.recycle(renderer);
            studio.engine.destroyView(view);
            studio.engine.destroyScene(scene);
            studio.engine.destroyCameraComponent(cameraEntity);
            EntityManager.get().destroy(cameraEntity);
            studio.close();
            last = studio;
            studio = null;
            seen = false;
            animate().cancel();
            setAlpha(HIDDEN);
        }
        super.onDetachedFromWindow();
    }

    /** Whether the learner can see the scene already. */
    public boolean isSeen() {
        return seen;
    }

    /** Slow phones lose first what is least missed: glow and smooth edges, then sharpness and shadows. */
    private void measure(boolean drawn) {
        turns++;
        if (drawn) {
            pictures++;
        }
        if (turns < WINDOW) {
            return;
        }
        // A few slow seconds can be the phone preparing shaders or portraits. Many in a row are a slow phone.
        slow = pictures < WINDOW * ENOUGH ? slow + 1 : 0;
        if (slow >= MANY && detail > 0) {
            slow = 0;
            detail--;
            Log.i("Stage", pictures + " of " + turns + " pictures arrived, detail goes down to " + detail);
            quality();
        }
        turns = pictures = 0;
    }

    private void quality() {
        shownDetail = detail;
        com.google.android.filament.View.RenderQuality q = new com.google.android.filament.View.RenderQuality();
        q.hdrColorBuffer = com.google.android.filament.View.QualityLevel.MEDIUM;
        view.setRenderQuality(q);
        com.google.android.filament.View.MultiSampleAntiAliasingOptions m =
                new com.google.android.filament.View.MultiSampleAntiAliasingOptions();
        m.enabled = detail > 1;
        view.setMultiSampleAntiAliasingOptions(m);
        view.setAntiAliasing(com.google.android.filament.View.AntiAliasing.FXAA);
        com.google.android.filament.View.DynamicResolutionOptions d =
                new com.google.android.filament.View.DynamicResolutionOptions();
        d.enabled = true;
        d.homogeneousScaling = true;
        d.minScale = detail > 0 ? 0.6f : 0.4f;
        d.maxScale = detail > 0 ? 1f : 0.7f;
        d.quality = com.google.android.filament.View.QualityLevel.LOW;
        view.setDynamicResolutionOptions(d);
        com.google.android.filament.View.BloomOptions b = new com.google.android.filament.View.BloomOptions();
        b.enabled = detail > 1;
        b.strength = 0.09f;
        b.levels = 5;
        view.setBloomOptions(b);
        com.google.android.filament.View.VignetteOptions v = new com.google.android.filament.View.VignetteOptions();
        v.enabled = true;
        v.midPoint = 0.75f;
        v.roundness = 0.4f;
        v.feather = 0.9f;
        view.setVignetteOptions(v);
        view.setShadowType(com.google.android.filament.View.ShadowType.DPCF);
        com.google.android.filament.View.SoftShadowOptions s = new com.google.android.filament.View.SoftShadowOptions();
        s.penumbraScale = 1f;
        view.setSoftShadowOptions(s);
        view.setShadowingEnabled(detail > 0);
        view.setColorGrading(studio.grading);
    }

    // Place

    private void buildPlace() {
        sun = EntityManager.get().create();
        LightManager.ShadowOptions o = new LightManager.ShadowOptions();
        o.mapSize = 2048;
        o.shadowFar = 9f;
        o.constantBias = 0.004f;
        o.normalBias = 1.6f;
        o.shadowBulbRadius = 0.10f;
        new LightManager.Builder(LightManager.Type.DIRECTIONAL).castShadows(true).shadowOptions(o)
                .direction(0, -1, -1).intensity(2f).build(studio.engine, sun);
        scene.addEntity(sun);
        wallPaint = studio.material("backdrop").createInstance();
        wall = wall(studio, wallPaint);
        scene.addEntity(wall);
    }

    static int wall(Studio studio, MaterialInstance paint) {
        int e = EntityManager.get().create();
        // The buffers are made on first use, vertices first.
        com.google.android.filament.VertexBuffer v = studio.wall();
        new RenderableManager.Builder(1)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, v, studio.wallIndices())
                .material(0, paint).boundingBox(new Box(0, 0, 0, 6, 9, 6)).culling(false)
                .castShadows(false).receiveShadows(false).priority(7).build(studio.engine, e);
        return e;
    }

    /** Puts the picture of a place on the wall. */
    static void hang(MaterialInstance paint, Studio.Place p) {
        paint.setParameter("picture", p.picture, new TextureSampler(
                TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR,
                TextureSampler.WrapMode.CLAMP_TO_EDGE));
        paint.setParameter("light", 1f);
        paint.setParameter("calm", 1f);
    }

    private void applyPlace() {
        if (studio == null) {
            return;
        }
        Studio.Place p = studio.place(place);
        hang(wallPaint, p);
        scene.setIndirectLight(p.light);
        LightManager lights = studio.engine.getLightManager();
        int i = lights.getInstance(sun);
        light = p.direction;
        lights.setColor(i, p.color[0], p.color[1], p.color[2]);
        lights.setIntensity(i, 2.3f);
        air.setKind(p.air);
        onPlace(p);
        refresh();
    }

    protected abstract void onPlace(Studio.Place place);

    public void setPlace(String name) {
        if (!name.equals(place)) {
            place = name;
            applyPlace();
        }
    }

    /** Confetti. It does nothing when the phone has animations off. */
    public void celebrate() {
        if (air != null && !PoseView.animationsOff(getContext())) {
            air.party();
            refresh();
        }
    }

    // Camera

    /** Frames a rectangle of the world, at the depth where the subject is. */
    protected void look(float x, float y, float z, float halfWidth, float halfHeight, boolean now) {
        frameGoal[0] = x;
        frameGoal[1] = y;
        frameGoal[2] = z;
        frameGoal[3] = halfWidth;
        frameGoal[4] = halfHeight;
        jump |= now;
        refresh();
    }

    protected void turnTo(float yaw, float pitch) {
        yawGoal = yaw;
        pitchGoal = pitch;
        spin = 0;
        refresh();
    }

    protected float yaw() {
        return yaw;
    }

    /** How far the finger can turn the scene, at each side of a direction. */
    protected void limitYaw(float middle, float max) {
        middleYaw = middle;
        maxYaw = max;
    }

    /** Whether a turn to the back ends in the eyes of the signer. */
    protected void seeFromInside(boolean inside) {
        this.inside = inside;
    }

    public void setMirror(boolean mirror) {
        this.mirror = mirror;
        refresh();
    }

    protected boolean isMirrored() {
        return mirror;
    }

    protected void showLayer(int layer, boolean on) {
        if (view != null) {
            view.setVisibleLayers(layer, on ? layer : 0);
        }
    }

    private void moveCamera(float dt, boolean alive) {
        float k = jump || !alive ? 1 : 1 - (float) Math.exp(-dt * 7);
        for (int i = 0; i < frame.length; i++) {
            frame[i] += (frameGoal[i] - frame[i]) * k;
        }
        if (!dragging) {
            if (Math.abs(spin) > 0.05f && alive) {
                yawGoal = clampYaw(yawGoal + spin * dt);
                spin *= (float) Math.exp(-dt * 4);
            }
            yaw += (yawGoal - yaw) * k;
            pitch += (pitchGoal - pitch) * k;
        }
        jump = false;
        System.arraycopy(frame, 0, lens.frame, 0, 5);
        // A camera held by a person is never completely still.
        lens.yaw = yaw + (alive ? (float) Math.sin(time * 0.41) * 0.022f : 0);
        lens.pitch = pitch + 0.03f + (alive ? (float) Math.sin(time * 0.53 + 2) * 0.010f : 0);
        lens.mirror = mirror;
        lens.inside = inside ? Vec.smooth(1.4f, 2.7f, Math.abs(yaw)) : 0;
        lens.left = getPaddingLeft();
        lens.top = getPaddingTop();
        lens.right = getPaddingRight();
        lens.bottom = getPaddingBottom();
        lens.aim(width, height);
        lens.apply(camera, view);
        // Seen from behind, the light goes around too. Otherwise the hands would be in the shade.
        double l = yaw * Vec.smooth(1.1f, 2.4f, Math.abs(yaw)), cos = Math.cos(l), sin = Math.sin(l);
        LightManager lights = studio.engine.getLightManager();
        lights.setDirection(lights.getInstance(sun), (float) -(light[0] * cos + light[2] * sin), -light[1],
                (float) -(light[2] * cos - light[0] * sin));
        air.update(alive ? dt : 0, time, lens.across, lens.up);
    }

    // Loop

    /** Draws again soon. Needed only when the phone has animations off. */
    protected void refresh() {
        settle = 3;
        resume();
    }

    private void resume() {
        if (!running && studio != null && chain != null && isShown() && getWindowVisibility() == VISIBLE) {
            running = true;
            lastFrame = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    private void pause() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            resume();
        } else {
            pause();
        }
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE) {
            post(this::resume);
        }
    }

    @Override
    public void doFrame(long now) {
        if (!running) {
            return;
        }
        if (chain == null || !isShown()) {
            running = false;
            return;
        }
        boolean alive = !PoseView.animationsOff(getContext());
        if (!alive && !needsFrames() && seen && settle <= 0) {
            // A still picture does not need a loop.
            running = false;
            return;
        }
        Choreographer.getInstance().postFrameCallback(this);
        if (lastFrame != 0 && now - lastFrame < FRAME_NS) {
            return;
        }
        if (studio.isBehind(Studio.MOST_LIVE)) {
            if (seen) {
                measure(false);
            }
            return;
        }
        // Nothing moves for a frame that is not drawn. The sleeves and the trails would be ahead of the hands,
        // because their memory is used again after a few frames.
        boolean drawn = renderer.beginFrame(chain, now);
        if (seen) {
            measure(drawn);
        }
        if (drawn) {
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1e9f);
            lastFrame = now;
            time += dt;
            moveCamera(dt, alive);
            onFrame(dt, alive ? time : -1, lens.eye);
            if (shownDetail != detail) {
                quality();
            }
            renderer.render(view);
            renderer.endFrame();
            studio.sent();
            settle--;
            // The first time, the phone prepares the shaders before anything arrives.
            if (!seen && getSurfaceTexture() != null && getSurfaceTexture().getTimestamp() != 0) {
                seen = true;
                Log.d("Stage", "First picture after " + (SystemClock.uptimeMillis() - opened) + " ms");
                animate().alpha(1f).setDuration(alive ? 320 : 0).setStartDelay(30).start();
            }
        }
    }

    /** Whether something plays even with the animations of the phone off, such as still steps. */
    protected boolean needsFrames() {
        return false;
    }

    // Touch

    public void setTurnable(boolean turnable) {
        this.turnable = turnable;
    }

    protected void onTurned() {
    }

    protected void onTap(float x, float y) {
        performClick();
    }

    private float clampYaw(float v) {
        // While a button is still turning the scene it can be out of its limits, and it must not jump.
        return Math.max(Math.min(middleYaw - maxYaw, yaw), Math.min(Math.max(middleYaw + maxYaw, yaw), v));
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent e) {
        // Buttons do the same for people who cannot drag.
        if (!turnable) {
            return super.onTouchEvent(e);
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                downYaw = yaw;
                downPitch = pitch;
                spin = 0;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                    dragging = true;
                    downX = e.getX();
                    downY = e.getY();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    dx = dy = 0;
                }
                if (dragging) {
                    float before = yaw;
                    yaw = yawGoal = clampYaw(downYaw + (mirror ? 1 : -1) * dx / (getWidth() * 0.32f));
                    pitch = pitchGoal = Math.max(-0.25f, Math.min(0.6f, downPitch + dy / (getHeight() * 0.9f)));
                    float seconds = Math.max(0.008f, (SystemClock.uptimeMillis() - lastMove) / 1000f);
                    lastMove = SystemClock.uptimeMillis();
                    spin = spin * 0.6f + (yaw - before) / seconds * 0.4f;
                    refresh();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    if (SystemClock.uptimeMillis() - lastMove > 80) {
                        spin = 0;
                    }
                    onTurned();
                } else {
                    onTap(e.getX(), e.getY());
                }
                dragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                spin = 0;
                return true;
            default:
                return true;
        }
    }

    private long lastMove;
}
