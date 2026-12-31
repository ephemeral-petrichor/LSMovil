package com.example.lsmovil.three;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.data.Settings;
import com.example.lsmovil.domain.Look;
import com.example.lsmovil.ui.widget.PoseView;
import com.example.lsmovil.ui.widget.SignStage;
import com.google.android.filament.Scene;

/** The signer in 3D, who performs the same recordings as {@link PoseView}. */
public class SignerStage extends Stage implements SignStage {
    /** Farther than this the camera is in the place of the head, so the body is left out. */
    /** How far from the middle of the picture a letter can be before the camera follows it. */
    private static final float NEAR_MIDDLE = 0.10f;
    private static final float BEHIND = 1.75f;
    /** A finger never turns the signer that far: a body that vanishes looks broken. */
    private static final float MAX_BODY_YAW = 1.0f, MAX_HAND_YAW = 1.4f;
    private static final float BLEND = 0.30f, RIM = 0.20f;
    static final float TINT = 0.9f;

    private Signer signer;
    private Skeleton bones;
    private Look look;
    private PoseClip clip;
    private Trail trail;
    /** The last picture of a sign that was asked for: its middle, half its width and half its height. */
    @Nullable
    private float[] shot;
    private Tips tips;
    private boolean animated, playing = true, closeUp, own, fixedLook, portrait;
    private boolean cheering, resting = true;
    private boolean smiling;
    private float speed = 1f, seconds;
    private Pose shown, from;
    private float blend = 1f;
    private Listener listener;
    private float[] rim = {0.3f, 0.4f, 0.6f};

    public SignerStage(Context c) {
        this(c, null);
    }

    public SignerStage(Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        Settings s = LsmApp.from(c).settings();
        look = s.look();
        setPlace(look.get(Look.Slot.PLACE));
        // Turning far would also turn away from the face, so whole signers stay in front.
        limit();
    }

    @Override
    protected void onCreate(Studio studio, Scene scene) {
        bones = studio.skeleton;
        int[] ids = {R.color.finger_thumb, R.color.finger_index, R.color.finger_middle,
                R.color.finger_ring, R.color.finger_pinky};
        int[] colors = new int[5];
        for (int i = 0; i < 5; i++) {
            colors[i] = ContextCompat.getColor(getContext(), ids[i]);
        }
        signer = new Signer(studio, scene, colors);
        if (!fixedLook) {
            look = LsmApp.from(getContext()).settings().look();
            setPlace(look.get(Look.Slot.PLACE));
        }
        signer.wear(look);
        boolean tinted = LsmApp.from(getContext()).settings().fingerColors();
        signer.setTint(tinted ? TINT : 0f);
        trail = new Trail(studio, scene, tinted ? colors : new int[]{-1, -1, -1, -1, -1});
        tips = tips(clip);
        shown = null;
        reframe(true);
    }

    @Override
    protected void onDestroy() {
        trail.destroy();
        signer.destroy();
        signer = null;
    }

    @Override
    protected void onPlace(Studio.Place place) {
        rim = place.fill;
        if (signer != null) {
            signer.setRim(rim, RIM);
        }
    }

    /** Wears this instead of what was chosen in the wardrobe. */
    public void setLook(Look next) {
        fixedLook = true;
        look = new Look(next);
        setPlace(look.get(Look.Slot.PLACE));
        if (signer != null) {
            signer.wear(look);
            signer.setRim(rim, RIM);
        }
        refresh();
    }

    // Signs

    @Override
    public boolean setSign(String id, boolean animate) {
        LsmApp app = LsmApp.from(getContext());
        PoseClip c = app.poses().clip(id);
        cheering = false;
        resting = c == null;
        change();
        // The hand is what matters in letters and numbers.
        boolean near = c != null && (!c.hasBody || id.startsWith("N_"));
        boolean sameShot = clip != null && c != null && !c.hasBody && !clip.hasBody && closeUp == near;
        clip = c;
        animated = animate && c != null && c.frames.length > 1;
        tips = tips(animated ? c : null);
        seconds = c == null || animated ? 0 : c.posterIndex() / c.fps;
        playing = true;
        own = false;
        closeUp = near;
        smiling = false;
        limit();
        turnTo(0, 0);
        setMirror(app.settings().leftHanded());
        // Between letters the camera only moves when the hand would leave the picture.
        if (!sameShot || !fits()) {
            reframe(false);
        }
        return c != null;
    }

    /** Stands and looks at the learner. */
    public void idle(boolean smile) {
        change();
        clip = null;
        resting = true;
        cheering = false;
        smiling = smile;
        reframe(false);
    }

    /** Brings the camera to the face, or back to the whole signer. */
    public void setPortrait(boolean face) {
        portrait = face;
        if (clip == null) {
            reframe(false);
        }
    }

    /** Applause of the Deaf community: both hands up, turning. */
    public void cheer() {
        change();
        clip = null;
        resting = false;
        cheering = true;
        celebrate();
        reframe(false);
    }

    @Override
    public void pauseBetween() {
        change();
        resting = true;
    }

    /** The next pose starts from the one on screen. */
    private void change() {
        from = shown;
        blend = from == null || PoseView.animationsOff(getContext()) ? 1f : 0f;
        refresh();
    }

    @Override
    public boolean canAnimate() {
        return animated;
    }

    @Override
    public void setSpeed(float speed) {
        this.speed = speed;
    }

    @Override
    public void setPlaying(boolean playing) {
        this.playing = playing;
        refresh();
    }

    @Override
    public void seek(int frame) {
        if (clip != null) {
            change();
            seconds = frame / clip.fps;
        }
    }

    @Override
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    protected void onTurned() {
        if (listener != null) {
            listener.onTurned();
        }
    }

    // Camera

    @Override
    public void setCloseUp(boolean closeUp) {
        if (this.closeUp != closeUp) {
            this.closeUp = closeUp;
            limit();
            turnTo(0, 0);
            reframe(false);
        }
    }

    @Override
    public boolean isCloseUp() {
        return closeUp;
    }

    @Override
    public void setOwnView(boolean own) {
        this.own = own;
        limit();
        seeFromInside(own);
        // From the eyes of the signer, hands are seen from behind and a little from above.
        turnTo(own ? (float) Math.PI : 0, own ? 0.30f : 0);
        reframe(false);
    }

    private void limit() {
        limitYaw(own ? (float) Math.PI : 0, closeUp || own ? MAX_HAND_YAW - (own ? 0.3f : 0) : MAX_BODY_YAW);
    }

    /** Whether the whole sign can be seen from where the camera is going, with the hand near the middle. */
    private boolean fits() {
        if (bones == null || shot == null) {
            return false;
        }
        float[] f = Lens.around(clip, 0, clip.frames.length - 1, closeUp || own, bones);
        return Math.abs(f[0] - shot[0]) + f[3] < shot[3] && Math.abs(f[1] - shot[1]) + f[4] < shot[4]
                && Math.abs(f[0] - shot[0]) < NEAR_MIDDLE && Math.abs(f[1] - shot[1]) < NEAR_MIDDLE;
    }

    private void reframe(boolean now) {
        if (bones == null) {
            return;
        }
        shot = null;
        if (clip == null && portrait && !cheering) {
            look(0, 0.74f, 0, 0.50f, 0.56f, now);
            return;
        }
        if (clip == null) {
            look(0, cheering ? 0.42f : 0.40f, 0, cheering ? 0.95f : 0.62f, cheering ? 0.98f : 0.97f, now);
            return;
        }
        boolean near = closeUp || own;
        float[] f = Lens.around(clip, 0, clip.frames.length - 1, near, bones);
        float margin = near ? 0.16f : 0.12f;
        // Very small signs keep some air, so that the hand is not a wall.
        shot = new float[]{f[0], f[1], f[2], Math.max(f[3] + margin, near ? 0.42f : 0), Math.max(f[4] + margin, near ? 0.46f : 0)};
        look(shot[0], shot[1], shot[2], shot[3], shot[4], now);
    }

    // Movement

    @Override
    protected boolean needsFrames() {
        return clip != null && animated && playing;
    }

    @Override
    protected void onFrame(float dt, double time, float[] camera) {
        Pose p = resting || clip == null && !cheering ? smiling ? Pose.rest(bones, 1) : Pose.rest(bones)
                : cheering ? Pose.applause(bones, (float) Math.max(0, time)) : Pose.of(clip, step(dt), bones);
        if (clip != null && !resting && !cheering && playing && animated) {
            // The expression ends with the sign, before the hands go back to the beginning.
            p.show(clip.face, 1 - Vec.smooth(0.10f, 0.45f, seconds - clip.durationSeconds()));
        }
        if (blend < 1) {
            blend = Math.min(1, blend + dt / BLEND * Math.max(0.6f, speed));
            p.blend(from, Vec.smooth(0, 1, blend));
        }
        shown = p;
        showLayer(Signer.BODY, Math.abs(yaw()) < BEHIND);
        signer.pose(p, time, camera);
        // The colors of the fingers stay for a moment in the air, so that the way of the hand is seen.
        if (tips != null && clip != null && animated && !resting && !cheering && blend >= 1 && time >= 0) {
            trail.show(tips, seconds, camera);
        } else {
            trail.hide();
        }
    }

    private Tips tips(@Nullable PoseClip c) {
        return c == null || bones == null || c.frames.length < 2 ? null : new Tips(c, bones);
    }

    private float step(float dt) {
        float end = clip.durationSeconds();
        if (!animated) {
            return seconds;
        }
        boolean steps = PoseView.animationsOff(getContext());
        if (playing) {
            // The movement waits for the hands to arrive at the first pose.
            if (blend >= 1 || steps) {
                seconds += steps ? dt * end / (PoseView.STEPS * PoseView.STEP_MS / 1000f) * speed : dt * speed;
            }
            if (seconds > end + PoseView.REST_MS / 1000f) {
                seconds = 0;
                change();
            }
        }
        float at = Math.min(seconds, end);
        return steps && playing
                ? Math.min(PoseView.STEPS - 1, (int) (at / end * PoseView.STEPS)) * end / (PoseView.STEPS - 1) : at;
    }
}
