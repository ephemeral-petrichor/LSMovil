package com.example.lsmovil.ui.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.three.Portraits;

/**
 * Performs a sign: a single hand for letters and numbers, the signer for words. When it is
 * turnable, dragging walks around the sign, and words get a second picture of the hands.
 */
public class PoseView extends View implements SignStage {
    public static final long REST_MS = 650;
    /** Without system animations, the movement is shown as a few still poses. */
    public static final int STEPS = 6;
    public static final long STEP_MS = 800;
    private static final int FILM_FPS = 12;
    /** Farther than this, the body hides what the hands do. */
    private static final float MAX_BODY_YAW = 1.0f;
    private static final float INSET = 0.36f;

    private final PoseScene main;
    private PoseScene inset;
    private final Paint card = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final int slop;

    private PoseClip clip;
    private boolean closeUp;
    private boolean animated = true;
    private boolean playing = true;
    private boolean mirror;
    private boolean turnable;
    private boolean insetWanted;
    private float speed = 1f;
    private float seconds;
    private long lastDraw;
    private int still = -1;
    private int arrowTo = -1;
    private float yaw, yawGoal;
    private float downX, downY, downYaw;
    private boolean dragging;
    private Listener listener;
    /** Photographs of the signer in 3D, or null when this view draws by itself. */
    private Portraits portraits;
    /** One photograph for still signs, or the whole movement as a flip book. */
    private Bitmap[] photos;
    private float[] trail, arrowRight, arrowLeft;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF spot = new RectF();

    public PoseView(Context context) {
        this(context, null);
    }

    public PoseView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        main = new PoseScene(context);
        dp = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    /** Shows a sign by id, mirrored when the learner is left-handed. */
    public boolean setSign(String id, boolean animate) {
        setVisibility(VISIBLE);
        LsmApp app = LsmApp.from(getContext());
        PoseClip c = app.poses().clip(id);
        // Numbers were recorded with the whole body, but what matters is the hand.
        show(c, id.startsWith("N_"), animate);
        setMirror(app.settings().leftHanded());
        return c != null;
    }

    public void show(@Nullable PoseClip clip, boolean handOnly, boolean animate) {
        this.clip = clip;
        this.animated = animate && clip != null && clip.frames.length > 1;
        closeUp = handOnly || clip != null && !clip.hasBody;
        still = clip == null || animated ? -1 : clip.posterIndex();
        arrowTo = -1;
        seconds = 0;
        lastDraw = 0;
        playing = true;
        yaw = yawGoal = 0;
        refresh();
    }

    /** One still moment of the sign, with an arrow toward the next one. */
    public void showMoment(PoseClip clip, int frame, int next, boolean mirror) {
        this.clip = clip;
        animated = false;
        closeUp = false;
        still = frame;
        arrowTo = next;
        this.mirror = mirror;
        yaw = yawGoal = 0;
        refresh();
    }

    private PoseScene.Framing framing(boolean close) {
        return close ? PoseScene.Framing.CLOSE : PoseScene.Framing.BODY;
    }

    private void refresh() {
        if (clip != null) {
            main.set(clip, framing(closeUp), still);
            boolean two = insetWanted && clip.hasBody && animated;
            if (two && inset == null) {
                inset = new PoseScene(getContext());
                inset.setBackground(ContextCompat.getColor(getContext(), R.color.stage_high));
            }
            if (two) {
                inset.set(clip, framing(!closeUp), still);
            } else {
                inset = null;
            }
            place();
            photograph();
        }
        invalidate();
    }

    // Photographs

    private void photograph() {
        if (portraits != null) {
            portraits.cancel(this);
        }
        photos = null;
        trail = arrowRight = arrowLeft = null;
        portraits = clip == null || isInEditMode() || turnable ? null : Portraits.of(getContext());
        int w = getWidth() - getPaddingLeft() - getPaddingRight(), h = getHeight() - getPaddingTop() - getPaddingBottom();
        if (portraits == null || w <= 0 || h <= 0) {
            return;
        }
        boolean near = closeUp;
        int end = clip.frames.length - 1;
        if (!animated) {
            int frame = Math.max(0, still);
            int last = arrowTo >= 0 ? arrowTo : frame;
            boolean draws = !clip.hasBody && clip.hasMotion;
            int from = draws ? 0 : frame, to = draws ? end : last;
            photos = new Bitmap[1];
            portraits.request(this, new Portraits.Shot(clip, frame / clip.fps).fit(from, to, near), w, h, true,
                    photo(photos, 0));
            if (draws) {
                trail = portraits.path(clip, from, to, near, w, h, false, PoseScene.mostTraveled(clip), 0, end);
            }
            if (arrowTo >= 0) {
                arrowRight = portraits.path(clip, from, to, near, w, h, false, PoseScene.KNUCKLE, frame, arrowTo);
                if (clip.secondHand) {
                    arrowLeft = portraits.path(clip, from, to, near, w, h, true, PoseScene.KNUCKLE, frame, arrowTo);
                }
            }
            return;
        }
        photos = new Bitmap[Math.max(2, Math.round(clip.durationSeconds() * FILM_FPS) + 1)];
        for (int i = 0; i < photos.length; i++) {
            float at = clip.durationSeconds() * i / (photos.length - 1);
            portraits.request(this, new Portraits.Shot(clip, at).fit(0, end, near), w, h, false, photo(photos, i));
        }
    }

    private Portraits.Ready photo(Bitmap[] into, int i) {
        return b -> {
            into[i] = b;
            if (into == photos) {
                invalidate();
            }
        };
    }

    private void drawPhoto(Canvas canvas) {
        int i = 0;
        if (animated) {
            i = Math.round(Math.min(1, step() / clip.durationSeconds()) * (photos.length - 1));
            while (i > 0 && photos[i] == null) {
                i--;
            }
        }
        if (photos[i] == null) {
            return;
        }
        spot.set(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(), getHeight() - getPaddingBottom());
        canvas.save();
        if (mirror) {
            canvas.scale(-1, 1, spot.centerX(), 0);
        }
        canvas.drawBitmap(photos[i], null, spot, ink);
        PoseScene.trail(canvas, trail, spot, ContextCompat.getColor(getContext(), R.color.on_stage));
        PoseScene.arrow(canvas, arrowRight, spot, ContextCompat.getColor(getContext(), R.color.on_stage));
        PoseScene.arrow(canvas, arrowLeft, spot, ContextCompat.getColor(getContext(), R.color.on_stage));
        canvas.restore();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // The learner may have changed clothes in the meantime.
        if (clip != null) {
            photograph();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (portraits != null) {
            portraits.cancel(this);
        }
        photos = null;
        super.onDetachedFromWindow();
    }

    private void place() {
        main.setArea(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(),
                getHeight() - getPaddingBottom());
        if (inset != null) {
            float side = Math.min(getWidth(), getHeight()) * INSET, gap = 12 * dp;
            // The main hand works on the left of the picture, or on the right when mirrored.
            float x = mirror ? gap : getWidth() - gap - side;
            inset.setArea(x, gap, x + side, gap + side);
        }
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Lets the learner walk around the sign with a drag. */
    public void setTurnable(boolean turnable) {
        if (this.turnable != turnable) {
            this.turnable = turnable;
            photograph();
        }
    }

    /** Words show the hands and the signer at the same time. */
    public void setInset(boolean wanted) {
        insetWanted = wanted;
        refresh();
    }

    public void setCloseUp(boolean closeUp) {
        if (clip != null && this.closeUp != closeUp) {
            this.closeUp = closeUp;
            yaw = yawGoal = 0;
            refresh();
        }
    }

    public boolean isCloseUp() {
        return closeUp;
    }

    /** Turns to the side the signer sees, or back to the front. */
    public void setOwnView(boolean own) {
        yawGoal = own ? (float) Math.PI : 0;
        if (animationsOff(getContext())) {
            yaw = yawGoal;
        }
        lastDraw = 0;
        invalidate();
    }

    public void setMirror(boolean mirror) {
        if (this.mirror != mirror) {
            this.mirror = mirror;
            place();
        }
        invalidate();
    }

    public boolean isMirrored() {
        return mirror;
    }

    public void setSpeed(float speed) {
        this.speed = speed;
        invalidate();
    }

    public void setPlaying(boolean playing) {
        this.playing = playing;
        lastDraw = 0;
        invalidate();
    }

    public boolean isPlaying() {
        return playing;
    }

    /** Jumps to a frame. */
    public void seek(int frame) {
        if (clip != null) {
            seconds = frame / clip.fps;
            lastDraw = 0;
            invalidate();
        }
    }

    /** The drawing disappears for a moment. */
    @Override
    public void pauseBetween() {
        setVisibility(INVISIBLE);
    }

    public boolean canAnimate() {
        return animated;
    }

    public static boolean animationsOff(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            return !ValueAnimator.areAnimatorsEnabled();
        }
        return Settings.Global.getFloat(c.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        place();
        if (clip != null) {
            photograph();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (clip == null) {
            return;
        }
        if (photos != null) {
            drawPhoto(canvas);
            return;
        }
        turn();
        float position = still >= 0 ? still : animated ? step() * clip.fps : 0;
        main.draw(canvas, position, yaw, mirror, arrowTo);
        if (inset != null) {
            float r = 14 * dp;
            card.setStyle(Paint.Style.FILL);
            card.setColor(ContextCompat.getColor(getContext(), R.color.stage_high));
            canvas.drawRoundRect(inset.area, r, r, card);
            inset.draw(canvas, position, 0, mirror, -1);
            card.setStyle(Paint.Style.STROKE);
            card.setStrokeWidth(2 * dp);
            card.setColor(0x40FFFFFF);
            canvas.drawRoundRect(inset.area, r, r, card);
        }
    }

    /** Eases toward the side that was asked for. */
    private void turn() {
        if (dragging || yaw == yawGoal) {
            return;
        }
        yaw += (yawGoal - yaw) * 0.16f;
        if (Math.abs(yawGoal - yaw) < 0.01f) {
            yaw = yawGoal;
        }
        postInvalidateOnAnimation();
    }

    private float step() {
        long now = SystemClock.uptimeMillis();
        boolean steps = animationsOff(getContext());
        float end = clip.durationSeconds();
        if (playing && isShown()) {
            if (lastDraw != 0) {
                float dt = Math.min(0.1f, (now - lastDraw) / 1000f);
                seconds += steps ? dt * end / (STEPS * STEP_MS / 1000f) * speed : dt * speed;
            }
            lastDraw = now;
            if (seconds > end + REST_MS / 1000f) {
                seconds = 0;
            }
            postInvalidateOnAnimation();
        }
        float at = Math.min(seconds, end);
        if (steps && playing) {
            at = Math.min(STEPS - 1, (int) (at / end * STEPS)) * end / (STEPS - 1);
        }
        return at;
    }

    @Override
    @SuppressWarnings("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent e) {
        // Buttons of the player do the same for people who cannot drag.
        if (!turnable || clip == null) {
            return super.onTouchEvent(e);
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                downYaw = yaw;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                    dragging = true;
                    downX = e.getX();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    dx = 0;
                }
                if (dragging) {
                    float turn = downYaw + (mirror ? 1 : -1) * dx / (getWidth() * 0.32f);
                    boolean whole = !closeUp;
                    yaw = yawGoal = whole ? Math.max(-MAX_BODY_YAW, Math.min(MAX_BODY_YAW, turn)) : turn;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    if (listener != null) {
                        listener.onTurned();
                    }
                } else if (inset != null && listener != null && inset.area.contains(e.getX(), e.getY())) {
                    listener.onSwap();
                }
                dragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                return true;
            default:
                return true;
        }
    }
}
