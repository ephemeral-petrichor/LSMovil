package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.databinding.ViewSignPlayerBinding;
import com.example.lsmovil.three.SignerStage;
import com.example.lsmovil.three.Studio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The stage where signs perform, with its controls. Plays one sign or a fingerspelled word. */
public class SignPlayer extends FrameLayout {
    private static final long BLANK_MS = 180;
    private static final String SPACE = " ";
    private static final long SPACE_MS = 650;

    private final ViewSignPlayerBinding ui;
    private final Runnable advance = this::showNext;
    /** The signer in 3D, or the drawing. */
    private final SignStage stage;
    private final View stageView;
    private List<String> sequence = Collections.emptyList();
    private int index;
    /** Whether a letter of the word is on the stage. */
    private boolean visible;
    private boolean paused;
    private boolean slow;
    private boolean zoomBefore;
    private long holdMs;

    public SignPlayer(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setBackgroundResource(R.drawable.bg_stage);
        ui = ViewSignPlayerBinding.inflate(LayoutInflater.from(context), this);
        boolean three = LsmApp.from(context).settings().threeD() && Studio.supported(context);
        if (three) {
            SignerStage signer = new SignerStage(context);
            signer.setPadding(ui.pose.getPaddingLeft(), ui.pose.getPaddingTop(), ui.pose.getPaddingRight(),
                    ui.pose.getPaddingBottom());
            LayoutParams all = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
            addView(SignWindow.waiting(context), 0, all);
            addView(signer, 1, new LayoutParams(all));
            ui.pose.setVisibility(GONE);
            stage = signer;
            stageView = signer;
            setClipToOutline(true);
        } else {
            ui.pose.setInset(true);
            stage = ui.pose;
            stageView = ui.pose;
        }
        stageView.setContentDescription(context.getString(R.string.player_description));
        ui.pause.setOnClickListener(v -> {
            if (sequence.isEmpty()) {
                setPaused(!paused);
            } else {
                replay();
            }
        });
        ui.slow.addOnCheckedChangeListener((b, on) -> {
            slow = on;
            stage.setSpeed(on ? 0.5f : 1f);
        });
        ui.mirror.addOnCheckedChangeListener((b, on) -> applyMirror());
        ui.zoom.addOnCheckedChangeListener((b, on) -> {
            if (!on) {
                ui.own.setChecked(false);
            }
            stage.setCloseUp(on);
        });
        ui.own.addOnCheckedChangeListener((b, on) -> {
            // From behind, the body would hide the hands.
            if (on) {
                zoomBefore = ui.zoom.isChecked();
                if (ui.zoom.getVisibility() == VISIBLE) {
                    ui.zoom.setChecked(true);
                }
            }
            stage.setOwnView(on);
            if (!on && ui.zoom.getVisibility() == VISIBLE) {
                ui.zoom.setChecked(zoomBefore && ui.zoom.isChecked());
            }
        });
        stage.setListener(new SignStage.Listener() {
            @Override
            public void onSwap() {
                ui.zoom.toggle();
            }

            @Override
            public void onTurned() {
                LsmApp.from(getContext()).settings().setTurnKnown();
                ui.turnHint.setVisibility(GONE);
            }
        });
    }

    private void applyMirror() {
        stage.setMirror(LsmApp.from(getContext()).settings().leftHanded() != ui.mirror.isChecked());
    }

    public void setSign(String id) {
        sequence = Collections.emptyList();
        removeCallbacks(advance);
        ui.own.setChecked(false);
        LsmApp app = LsmApp.from(getContext());
        boolean found = stage.setSign(id, true);
        stage.setTurnable(found);
        applyMirror();
        PoseClip clip = app.poses().clip(id);
        ui.zoom.setChecked(stage.isCloseUp());
        ui.zoom.setVisibility(found ? VISIBLE : GONE);
        ui.own.setVisibility(found ? VISIBLE : GONE);
        ui.turnHint.setVisibility(found && !app.settings().turnKnown() ? VISIBLE : GONE);
        ui.missing.setVisibility(found ? GONE : VISIBLE);
        ui.controls.setVisibility(found ? VISIBLE : GONE);
        ui.steps.setVisibility(GONE);
        // A still hand has nothing to pause.
        int motion = stage.canAnimate() ? VISIBLE : GONE;
        ui.pause.setVisibility(motion);
        ui.slow.setVisibility(motion);
        setPaused(false);
    }

    /**
     * Fingerspells a word once. Every letter is held, because learners read the holds and not
     * the transitions between them. See docs/APRENDIZAJE.md.
     *
     * @param holdMs how long each letter stays still
     */
    public void setWord(List<String> letters, long holdMs) {
        sequence = letters;
        this.holdMs = holdMs;
        stage.setTurnable(false);
        ui.own.setVisibility(GONE);
        ui.zoom.setVisibility(GONE);
        ui.turnHint.setVisibility(GONE);
        ui.missing.setVisibility(GONE);
        ui.steps.setVisibility(VISIBLE);
        ui.pause.setIconResource(R.drawable.ic_replay);
        ui.pause.setContentDescription(getContext().getString(R.string.player_replay));
        replay();
    }

    /** Fingerspells several words, with an empty stage between them. */
    public void setMessage(String text, long holdMs) {
        List<String> letters = new ArrayList<>();
        for (char c : text.toCharArray()) {
            String id = Catalog.letterId(c);
            letters.add(id == null ? SPACE : id);
        }
        setWord(letters, holdMs);
    }

    private void replay() {
        index = 0;
        stage.pauseBetween();
        visible = false;
        removeCallbacks(advance);
        postDelayed(advance, 400);
    }

    public void setDescription(CharSequence text) {
        stageView.setContentDescription(text);
    }

    /** Stops at one frame of the sign so that it can be studied. */
    public void showMoment(int frame) {
        setPaused(true);
        stage.seek(frame);
    }

    private void setPaused(boolean value) {
        paused = value;
        ui.pause.setIconResource(value ? R.drawable.ic_play : R.drawable.ic_pause);
        ui.pause.setContentDescription(getContext().getString(value
                ? R.string.player_play : R.string.player_pause));
        stage.setPlaying(!value);
    }

    private void showNext() {
        removeCallbacks(advance);
        if (index >= sequence.size()) {
            // The last letter stays until the learner plays the word again.
            return;
        }
        boolean repeated = index > 0 && sequence.get(index).equals(sequence.get(index - 1));
        if (repeated && visible) {
            // Two equal letters need a break between them or they look like one.
            stage.pauseBetween();
            visible = false;
            postDelayed(advance, BLANK_MS);
            return;
        }
        String id = sequence.get(index);
        if (id.equals(SPACE)) {
            stage.pauseBetween();
            visible = false;
            index++;
            postDelayed(advance, SPACE_MS);
            return;
        }
        stage.setSign(id, true);
        applyMirror();
        visible = true;
        int spaces = Collections.frequency(sequence, SPACE);
        int before = Collections.frequency(sequence.subList(0, index), SPACE);
        ui.steps.setText(getContext().getString(R.string.count_of, index + 1 - before, sequence.size() - spaces));
        index++;
        PoseClip clip = LsmApp.from(getContext()).poses().clip(id);
        long ms = holdMs;
        if (clip != null && clip.hasMotion) {
            boolean still = PoseView.animationsOff(getContext());
            ms = Math.max(ms, still ? PoseView.STEPS * PoseView.STEP_MS
                    : Math.round(clip.durationSeconds() * 1000) + PoseView.REST_MS / 2);
        }
        postDelayed(advance, slow ? ms * 2 : ms);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (index < sequence.size()) {
            postDelayed(advance, 300);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(advance);
        super.onDetachedFromWindow();
    }

}
