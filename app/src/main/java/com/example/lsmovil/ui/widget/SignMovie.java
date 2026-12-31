package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.text.TextPaint;
import android.text.TextUtils;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.example.lsmovil.R;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.three.Film;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Draws a sign, or a fingerspelled message, frame by frame for a video. */
public final class SignMovie {
    /** Multiples of 16, which every encoder accepts. */
    public static final int WIDTH = 720, HEIGHT = 912, FPS = 30;
    private static final int TOP = 104, BOTTOM = 72, SIDE = 36;
    private static final float REST = 0.6f, LETTER = 1.0f, SPACE = 0.6f, BREAK = 0.16f, STILL = 4f;

    /** A piece of the movie: one clip at one speed, or an empty stage when the clip is null. */
    private static final class Shot {
        final PoseClip clip;
        final float speed, seconds, turn;
        /** The last sign before this one, where the hands are coming from. */
        Shot before;
        boolean again;

        Shot(PoseClip clip, float speed, float seconds, float turn) {
            this.clip = clip;
            this.speed = speed;
            this.seconds = seconds;
            this.turn = turn;
        }
    }

    private static final float MOVE = 0.26f;

    private final PoseScene scene;
    /** The signer in 3D, or null when the phone shows the drawing. */
    private Film film;
    private final Paint shade = new Paint();
    private final boolean near;
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final int stage;
    private final boolean mirror;
    private final String heading, credit;
    private final List<Shot> shots = new ArrayList<>();
    private Shot current;
    private int frames;

    private SignMovie(Context c, String heading, String credit, boolean mirror, boolean near) {
        this.near = near;
        scene = new PoseScene(c);
        scene.setArea(SIDE, TOP, WIDTH - SIDE, HEIGHT - BOTTOM);
        stage = ContextCompat.getColor(c, R.color.stage);
        title.setTypeface(ResourcesCompat.getFont(c, R.font.lexend_600));
        title.setTextSize(48);
        title.setTextAlign(Paint.Align.CENTER);
        title.setColor(ContextCompat.getColor(c, R.color.on_stage));
        small.setTypeface(ResourcesCompat.getFont(c, R.font.lexend_400));
        small.setTextSize(21);
        small.setTextAlign(Paint.Align.CENTER);
        small.setColor(ContextCompat.getColor(c, R.color.on_stage_muted));
        this.heading = heading;
        this.credit = credit;
        // The license asks for the whole credit, so it is never cut.
        small.setTextSize(small.getTextSize() * Math.min(1, (WIDTH - 40) / small.measureText(credit)));
        this.mirror = mirror;
    }

    /** The sign at its own speed and then slowly. A still hand is shown from both sides instead. */
    public static SignMovie sign(Context c, PoseClip clip, String name, String credit, boolean mirror) {
        SignMovie m = new SignMovie(c, name, credit, mirror, !clip.hasBody || clip.id.startsWith("N_"));
        if (clip.hasMotion) {
            m.add(clip, 1f, clip.durationSeconds() + REST, 0);
            m.add(clip, 0.5f, clip.durationSeconds() * 2 + REST, 0);
        } else {
            m.add(clip, 0f, STILL, 0.6f);
        }
        return m.staged(c);
    }

    /** Letters one after the other. A null stands for a space. */
    public static SignMovie message(Context c, List<PoseClip> letters, String heading, String credit, boolean mirror) {
        SignMovie m = new SignMovie(c, heading, credit, mirror, true);
        m.add(null, 0, SPACE, 0);
        PoseClip last = null;
        for (PoseClip clip : letters) {
            if (clip == null) {
                m.add(null, 0, SPACE, 0);
            } else {
                if (clip == last) {
                    m.add(null, 0, BREAK, 0).again = true;
                }
                m.add(clip, 1f, Math.max(LETTER, clip.hasMotion ? clip.durationSeconds() + 0.3f : 0), 0);
            }
            last = clip;
        }
        m.add(null, 0, SPACE, 0);
        return m.staged(c);
    }

    private Shot add(@Nullable PoseClip clip, float speed, float seconds, float turn) {
        Shot s = new Shot(clip, speed, seconds, turn);
        if (!shots.isEmpty()) {
            Shot last = shots.get(shots.size() - 1);
            s.before = last.again ? last.before : last;
        }
        shots.add(s);
        frames += Math.round(seconds * FPS);
        return s;
    }

    private SignMovie staged(Context c) {
        List<PoseClip> clips = new ArrayList<>();
        for (Shot s : shots) {
            clips.add(s.clip);
        }
        film = Film.of(c, clips, near, WIDTH, HEIGHT, TOP, BOTTOM, mirror);
        return this;
    }

    private void picture(Canvas canvas, Shot s, int at) throws IOException {
        float t = at / (float) FPS;
        Shot b = s.before;
        float end = b == null || b.clip == null ? 0 : Math.min(b.seconds * b.speed, b.clip.durationSeconds());
        float mix = b == null ? 1 : Math.min(1, t / MOVE);
        mix = mix * mix * (3 - 2 * mix);
        if (s.again) {
            // The same letter twice: the hand leaves a little and comes back.
            mix = 0.16f * (float) Math.sin(Math.PI * Math.min(1, t / s.seconds));
        }
        float seconds = s.clip == null ? 0 : Math.min(t * s.speed, s.clip.durationSeconds());
        float yaw = s.turn * (float) Math.sin(2 * Math.PI * at / (s.seconds * FPS));
        canvas.drawBitmap(film.picture(s.clip, seconds, yaw, b == null ? null : b.clip, end, mix), 0, 0, null);
        shade.setShader(new LinearGradient(0, 0, 0, TOP * 1.5f, stage, stage & 0xFFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, WIDTH, TOP * 1.5f, shade);
        shade.setShader(new LinearGradient(0, HEIGHT, 0, HEIGHT - BOTTOM * 2, stage, stage & 0xFFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRect(0, HEIGHT - BOTTOM * 2, WIDTH, HEIGHT, shade);
    }

    public int frames() {
        return frames;
    }

    public void draw(Canvas canvas, int frame) throws IOException {
        int at = frame;
        Shot shot = shots.get(shots.size() - 1);
        for (Shot s : shots) {
            int n = Math.round(s.seconds * FPS);
            if (at < n) {
                shot = s;
                break;
            }
            at -= n;
        }
        canvas.drawColor(stage);
        if (film != null) {
            picture(canvas, shot, at);
        }
        canvas.drawText(TextUtils.ellipsize(heading, title, WIDTH - 2 * SIDE, TextUtils.TruncateAt.END).toString(),
                WIDTH / 2f, 72, title);
        canvas.drawText(credit, WIDTH / 2f, HEIGHT - 28, small);
        if (shot.clip == null || film != null) {
            return;
        }
        if (shot != current) {
            current = shot;
            // Letters and numbers are about the hand, words about the whole signer.
            boolean word = shot.clip.hasBody && !shot.clip.id.startsWith("N_");
            scene.set(shot.clip, word ? PoseScene.Framing.BODY : PoseScene.Framing.CLOSE, -1);
        }
        float seconds = Math.min(at / (float) FPS * shot.speed, shot.clip.durationSeconds());
        float yaw = shot.turn * (float) Math.sin(2 * Math.PI * at / (shot.seconds * FPS));
        scene.draw(canvas, seconds * shot.clip.fps, yaw, mirror, -1);
    }
}
