package com.example.lsmovil.ui.spell;

import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.databinding.FragmentSpellBinding;
import com.example.lsmovil.databinding.ViewMessageBinding;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.rewards.Rewards;
import com.example.lsmovil.ui.camera.CameraFragment;
import com.example.lsmovil.ui.widget.Labels;
import com.example.lsmovil.vision.HandFrame;
import com.example.lsmovil.vision.HandHistory;
import com.example.lsmovil.vision.LetterReader;
import com.example.lsmovil.vision.PracticeEngine;
import com.example.lsmovil.vision.SignMatcher;
import com.example.lsmovil.vision.Scene;
import com.example.lsmovil.vision.Speller;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/** Fingerspelling: free text with the hand, or a word to spell letter by letter. */
public class SpellFragment extends Fragment implements CameraFragment.Host {
    private static final String STATE_TEXT = "text";
    private static final String STATE_WORD = "word";
    private static final String STATE_LETTER = "letter";
    private static final String STATE_CHALLENGE = "challenge";

    private FragmentSpellBinding ui;
    private LetterReader reader;
    private PracticeEngine engine;
    private final Speller speller = new Speller();
    private final HandHistory history = new HandHistory();
    private final AtomicBoolean drawing = new AtomicBoolean();
    private volatile boolean challenge;
    private String word;
    private int letter;
    private boolean modelVisible;

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        reader = LsmApp.from(requireContext()).letterReader();
        engine = new PracticeEngine(new SignMatcher(reader));
        if (state != null) {
            speller.setText(state.getString(STATE_TEXT, ""));
            word = state.getString(STATE_WORD);
            letter = state.getInt(STATE_LETTER);
            challenge = state.getBoolean(STATE_CHALLENGE);
        }
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        if (reader == null) {
            ViewMessageBinding m = ViewMessageBinding.inflate(inflater, parent, false);
            m.title.setText(R.string.spell_missing);
            m.detail.setText(R.string.spell_missing_detail);
            Ui.insets(m.getRoot(), true, false);
            return m.getRoot();
        }
        ui = FragmentSpellBinding.inflate(inflater, parent, false);
        return ui.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        if (ui == null) {
            return;
        }
        Ui.insets(view, true, false);
        if (getChildFragmentManager().findFragmentById(R.id.camera) == null) {
            getChildFragmentManager().beginTransaction().add(R.id.camera, CameraFragment.of(false)).commitNow();
        }
        ui.mode.check(challenge ? R.id.mode_challenge : R.id.mode_free);
        ui.mode.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked) {
                challenge = id == R.id.mode_challenge;
                showMode();
            }
        });
        ui.space.setOnClickListener(v -> edit(speller::space));
        ui.delete.setOnClickListener(v -> edit(speller::delete));
        ui.clear.setOnClickListener(v -> clear());
        ui.otherWord.setOnClickListener(v -> newWord());
        ui.showModel.setOnClickListener(v -> {
            modelVisible = !modelVisible;
            showModel();
        });
        showMode();
    }

    private void edit(Runnable change) {
        synchronized (speller) {
            change.run();
        }
        showText();
    }

    private void clear() {
        String old = speller.text();
        if (old.isEmpty()) {
            return;
        }
        edit(speller::clear);
        Snackbar.make(ui.getRoot(), R.string.spell_cleared, Snackbar.LENGTH_LONG)
                .setAnchorView(ui.freeActions)
                .setAction(R.string.undo, v -> edit(() -> speller.setText(old))).show();
    }

    private void showMode() {
        ui.freeActions.setVisibility(challenge ? View.GONE : View.VISIBLE);
        ui.challengeActions.setVisibility(challenge ? View.VISIBLE : View.GONE);
        ui.candidate.setVisibility(View.INVISIBLE);
        ui.hold.setProgress(0);
        if (challenge) {
            if (word == null) {
                newWord();
            } else {
                startLetter();
            }
        } else {
            ui.modelCard.setVisibility(View.GONE);
            ui.hint.setText(R.string.hint_no_hand);
            showText();
        }
    }

    private void showText() {
        ui.text.setTextColor(MaterialColors.getColor(ui.text, com.google.android.material.R.attr.colorOnSurface));
        ui.text.setContentDescription(null);
        ui.text.setText(speller.text());
    }

    // Challenge

    private void newWord() {
        List<String> words = LsmApp.from(requireContext()).catalog().spellingWords();
        String old = word;
        do {
            word = words.get(new Random().nextInt(words.size()));
        } while (word.equals(old));
        letter = 0;
        modelVisible = false;
        startLetter();
    }

    private Sign target() {
        return LsmApp.from(requireContext()).catalog().sign(Catalog.spell(word).get(letter));
    }

    private void startLetter() {
        int total = Catalog.spell(word).size();
        if (letter < total) {
            Sign s = target();
            PoseClip clip = LsmApp.from(requireContext()).poses().clip(s.id);
            engine.start(s, clip == null ? null : HandFrame.ofPose(clip.poster()), 1, 0);
            ui.text.setContentDescription(getString(R.string.spell_letter_now, s.label, letter + 1, total));
        } else {
            ui.text.setContentDescription(word);
        }
        ui.text.setTextColor(MaterialColors.getColor(ui.text, com.google.android.material.R.attr.colorOutline));
        SpannableString text = new SpannableString(word);
        int done = MaterialColors.getColor(ui.text, com.google.android.material.R.attr.colorTertiary);
        int now = MaterialColors.getColor(ui.text, androidx.appcompat.R.attr.colorPrimary);
        text.setSpan(new ForegroundColorSpan(done), 0, letter, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (letter < total) {
            text.setSpan(new ForegroundColorSpan(now), letter, letter + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new android.text.style.UnderlineSpan(), letter, letter + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        ui.text.setText(text);
        showModel();
    }

    private void showModel() {
        boolean done = letter >= Catalog.spell(word).size();
        ui.showModel.setText(modelVisible ? R.string.spell_model_hide : R.string.spell_model);
        ui.showModel.setVisibility(done ? View.GONE : View.VISIBLE);
        ui.modelCard.setVisibility(modelVisible && !done ? View.VISIBLE : View.GONE);
        if (modelVisible && !done) {
            ui.model.setSign(target().id, true);
            ui.model.setContentDescription(target().howTo);
        }
    }

    // Camera

    @Override
    public void onCameraScene(@NonNull Scene scene) {
        if (challenge) {
            onChallengeHand(scene, scene.timeMs);
        } else {
            onFreeHand(scene, scene.timeMs);
        }
    }

    private void onFreeHand(Scene scene, long now) {
        HandFrame hand = scene.hand();
        String written = null, candidate;
        float progress;
        synchronized (speller) {
            if (hand == null) {
                speller.handGone();
            } else {
                history.add(hand);
                written = speller.update(reader.read(hand, history), now);
            }
            candidate = speller.candidate();
            progress = speller.candidateProgress(now);
        }
        boolean wrote = written != null;
        post(wrote, () -> {
            camera().showHands(scene, null, wrote);
            ui.candidate.setVisibility(candidate == null ? View.INVISIBLE : View.VISIBLE);
            ui.candidate.setText(candidate);
            ui.hold.setProgress(Math.round(progress * 100));
            ui.hint.setText(hand == null ? R.string.hint_no_hand : R.string.spell_help);
            if (wrote) {
                showText();
                Ui.good(ui.getRoot());
            }
        });
    }

    private void onChallengeHand(Scene scene, long now) {
        PracticeEngine.Result r = engine.update(scene, now);
        post(r.completedRepetition, () -> {
            boolean good = r.hold > 0 || r.completedRepetition;
            camera().showHands(scene, r.hint == null ? null : r.hint.finger, good);
            if (letter >= Catalog.spell(word).size()) {
                return;
            }
            ui.hold.setProgress(Math.round(r.hold * 100));
            if (r.completedRepetition) {
                Ui.good(ui.getRoot());
                letter++;
                startLetter();
                Ui.pop(ui.text);
                if (letter >= Catalog.spell(word).size()) {
                    finishWord();
                }
            } else if (r.hint != null) {
                ui.hint.setText(Labels.colorFingers(requireContext(), Labels.hint(requireContext(), r.hint), false));
            } else if (r.hold > 0) {
                ui.hint.setText(R.string.practice_hold);
            }
        });
    }

    private void finishWord() {
        ui.hold.setProgress(100);
        ui.hint.setText(getString(R.string.spell_word_done, word));
        List<String> unlocked = LsmApp.from(requireContext()).progress().recordSpelled(word);
        Rewards.announce(requireActivity(), ui.getRoot(), ui.challengeActions, unlocked);
    }

    private CameraFragment camera() {
        return (CameraFragment) getChildFragmentManager().findFragmentById(R.id.camera);
    }

    /** Skips frames while the screen is busy, except those that cannot be lost. */
    private void post(boolean important, Runnable r) {
        FragmentSpellBinding b = ui;
        boolean mode = challenge;
        if (b == null || (!important && !drawing.compareAndSet(false, true))) {
            return;
        }
        b.getRoot().post(() -> {
            if (!important) {
                drawing.set(false);
            }
            if (ui != null && mode == challenge) {
                r.run();
            }
        });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_TEXT, speller.text());
        out.putString(STATE_WORD, word);
        out.putInt(STATE_LETTER, letter);
        out.putBoolean(STATE_CHALLENGE, challenge);
    }

    @Override
    public void onDestroyView() {
        ui = null;
        drawing.set(false);
        super.onDestroyView();
    }
}
