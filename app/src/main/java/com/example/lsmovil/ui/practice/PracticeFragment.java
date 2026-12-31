package com.example.lsmovil.ui.practice;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.databinding.FragmentPracticeBinding;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.camera.CameraFragment;
import com.example.lsmovil.ui.widget.Labels;
import com.example.lsmovil.vision.HandFrame;
import com.example.lsmovil.vision.PracticeEngine;
import com.example.lsmovil.vision.Scene;
import com.example.lsmovil.vision.SignJudge;
import com.example.lsmovil.vision.SignMatcher;
import com.example.lsmovil.vision.VisionConfig;

import java.util.concurrent.atomic.AtomicBoolean;

/** The learner makes one sign in front of the camera, with a model and live corrections. */
public class PracticeFragment extends Fragment implements CameraFragment.Host {
    private static final String ARG_SIGN = "sign";
    private static final String ARG_LESSON = "lesson";
    private static final String STATE_REPS = "reps";

    /** Implemented by the activity. */
    public interface Host {
        void onPracticeDone(String sign);

        /** @param all true when the learner cannot use the camera now */
        void onPracticeSkipped(boolean all);
    }

    private FragmentPracticeBinding ui;
    private PracticeEngine engine;
    private Sign sign;
    private int reps;
    private boolean finished;
    private final AtomicBoolean drawing = new AtomicBoolean();

    public static PracticeFragment of(String sign, boolean inLesson) {
        PracticeFragment f = new PracticeFragment();
        Bundle b = new Bundle();
        b.putString(ARG_SIGN, sign);
        b.putBoolean(ARG_LESSON, inLesson);
        f.setArguments(b);
        return f;
    }

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        LsmApp app = LsmApp.from(requireContext());
        sign = app.catalog().sign(requireArguments().getString(ARG_SIGN));
        reps = state == null ? 0 : state.getInt(STATE_REPS);
        finished = reps >= VisionConfig.REPETITIONS;
        engine = new PracticeEngine(new SignMatcher(app.letterReader()));
        restart();
    }

    private boolean word() {
        return sign.kind == SignKind.WORD;
    }

    private void restart() {
        if (word()) {
            engine.startWord(sign, LsmApp.from(requireContext()).poses().clip(sign.id), VisionConfig.REPETITIONS, reps);
            return;
        }
        PoseClip clip = LsmApp.from(requireContext()).recordings().clip(sign.id);
        engine.start(sign, clip == null || clip.poster().right == null ? null : HandFrame.ofPose(clip.poster()),
                VisionConfig.REPETITIONS, reps);
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        ui = FragmentPracticeBinding.inflate(inflater, parent, false);
        return ui.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        if (getChildFragmentManager().findFragmentById(R.id.camera) == null) {
            getChildFragmentManager().beginTransaction().add(R.id.camera, CameraFragment.of(word())).commitNow();
        }
        boolean lesson = requireArguments().getBoolean(ARG_LESSON);
        ui.title.setText(getString(R.string.practice_title, Labels.inSentence(requireContext(), sign)));
        boolean hasModel = ui.model.setSign(sign.id, true);
        ui.model.setContentDescription(sign.howTo);
        ui.modelCard.setVisibility(hasModel ? View.VISIBLE : View.GONE);
        ui.skip.setVisibility(lesson ? View.VISIBLE : View.GONE);
        ui.skipOne.setVisibility(lesson ? View.VISIBLE : View.GONE);
        ui.skip.setOnClickListener(v -> ((Host) requireActivity()).onPracticeSkipped(true));
        ui.skipOne.setOnClickListener(v -> ((Host) requireActivity()).onPracticeSkipped(false));
        showReps();
        ui.hint.setText(finished ? getString(R.string.practice_done) : getString(word() ? R.string.hint_show_face : R.string.hint_no_hand));
    }

    private void showReps() {
        ui.reps.setText(getString(R.string.practice_reps, reps, VisionConfig.REPETITIONS));
    }

    @Override
    public void onCameraScene(@NonNull Scene scene) {
        PracticeEngine.Result r = engine.update(scene, scene.timeMs);
        FragmentPracticeBinding b = ui;
        if (b == null || (!r.completedRepetition && !drawing.compareAndSet(false, true))) {
            return;
        }
        b.getRoot().post(() -> {
            drawing.set(false);
            if (ui != null) {
                show(scene, r);
            }
        });
    }

    private void show(Scene scene, PracticeEngine.Result r) {
        CameraFragment camera = (CameraFragment) getChildFragmentManager().findFragmentById(R.id.camera);
        boolean good = r.state != SignJudge.State.SEARCHING;
        if (camera != null) {
            camera.showHands(scene, r.hint == null || good ? null : r.hint.finger, good);
        }
        if (finished) {
            return;
        }
        ui.hold.setProgress(Math.round(r.hold * 100));
        String text;
        switch (r.state) {
            case HOLDING:
                text = getString(R.string.practice_hold);
                break;
            case RELEASE:
                text = getString(R.string.practice_release);
                break;
            case DONE:
                text = getString(R.string.practice_done);
                break;
            default:
                text = r.hint == null ? null : Labels.hint(requireContext(), r.hint);
        }
        if (text != null && !text.contentEquals(ui.hint.getText().toString())) {
            ui.hint.setText(Labels.colorFingers(requireContext(), text, false));
        }
        if (r.completedRepetition) {
            reps = r.repetitions;
            showReps();
            Ui.good(ui.getRoot());
            Ui.pop(ui.reps);
        }
        if (r.state == SignJudge.State.DONE) {
            finished = true;
            ui.hold.setProgress(100);
            ui.skip.setVisibility(View.GONE);
            ui.skipOne.setVisibility(View.GONE);
            ((Host) requireActivity()).onPracticeDone(sign.id);
        }
    }

    public void again() {
        reps = 0;
        finished = false;
        restart();
        showReps();
        ui.hold.setProgress(0);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_REPS, reps);
    }

    @Override
    public void onDestroyView() {
        ui = null;
        super.onDestroyView();
    }
}
