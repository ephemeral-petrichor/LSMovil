package com.example.lsmovil.ui.lesson;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignUnit;
import com.example.lsmovil.data.Days;
import com.example.lsmovil.databinding.ActivityLessonBinding;
import com.example.lsmovil.databinding.ItemOptionBinding;
import com.example.lsmovil.databinding.ItemOptionSignBinding;
import com.example.lsmovil.databinding.StepChoiceBinding;
import com.example.lsmovil.databinding.StepIntroBinding;
import com.example.lsmovil.databinding.StepSummaryBinding;
import com.example.lsmovil.databinding.ViewMessageBinding;
import com.example.lsmovil.domain.Challenge;
import com.example.lsmovil.domain.Exercise;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.LessonPlanner;
import com.example.lsmovil.domain.LessonSession;
import com.example.lsmovil.domain.ReadingPace;
import com.example.lsmovil.domain.Skill;
import com.example.lsmovil.ui.Sounds;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.explore.SignActivity;
import com.example.lsmovil.ui.practice.PracticeFragment;
import com.example.lsmovil.ui.rewards.Rewards;
import com.example.lsmovil.ui.widget.Labels;
import com.example.lsmovil.ui.widget.MasteryTile;
import com.example.lsmovil.vision.SignMatcher;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Runs a lesson or a review, one exercise at a time. */
public class LessonActivity extends AppCompatActivity implements PracticeFragment.Host {
    private static final String EXTRA_UNIT = "unit";
    private static final String EXTRA_LESSON = "lesson";
    private static final String STATE_SESSION = "session";
    private static final String STATE_CHOSEN = "chosen";
    private static final String STATE_UNLOCKED = "unlocked";
    private static final String STATE_CAMERA_DONE = "camera_done";
    private static final String STATE_KNOWN = "known";
    private static final String STATE_LOOT = "loot";

    private ActivityLessonBinding ui;
    private LsmApp app;
    private LessonSession session;
    /** Option picked in the current exercise, or null while it is unanswered. */
    private String chosen;
    private boolean cameraDone;
    /** Signs known when the lesson began. */
    private int known;
    private Rewards.Loot loot;
    private int bottomInset;
    private ArrayList<String> unlocked = new ArrayList<>();
    private final List<View> optionViews = new ArrayList<>();
    private OnBackPressedCallback confirmExit;

    public static Intent lesson(Context c, String unit, int lesson) {
        return new Intent(c, LessonActivity.class).putExtra(EXTRA_UNIT, unit).putExtra(EXTRA_LESSON, lesson);
    }

    public static Intent review(Context c) {
        return new Intent(c, LessonActivity.class);
    }

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        app = LsmApp.from(this);
        ui = ActivityLessonBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, false);
        Ui.insets(ui.feedback, false, true);
        // The panel reaches the edge of the screen. Without it, the step leaves that room free.
        ViewCompat.setOnApplyWindowInsetsListener(ui.step, (v, all) -> {
            bottomInset = all.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
            fitStep();
            return all;
        });
        confirmExit = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                askToLeave();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, confirmExit);
        ui.close.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        ui.next.setOnClickListener(v -> next());
        if (state == null) {
            session = new LessonSession(plan());
            known = app.progress().get().knownCount();
        } else {
            session = (LessonSession) state.getSerializable(STATE_SESSION);
            chosen = state.getString(STATE_CHOSEN);
            cameraDone = state.getBoolean(STATE_CAMERA_DONE);
            unlocked = state.getStringArrayList(STATE_UNLOCKED);
            known = state.getInt(STATE_KNOWN);
            loot = (Rewards.Loot) state.getSerializable(STATE_LOOT);
        }
        show(state != null);
    }

    private void fitStep() {
        ui.step.setPadding(0, 0, 0, ui.feedback.getVisibility() == View.VISIBLE ? 0 : bottomInset);
    }

    private List<Exercise> plan() {
        LessonPlanner planner = new LessonPlanner(app.catalog(), new Random());
        LearnerState learner = app.progress().get();
        String id = getIntent().getStringExtra(EXTRA_UNIT);
        List<Exercise> steps;
        if (id == null) {
            steps = planner.review(learner, Days.today(), true);
        } else {
            SignUnit unit = app.catalog().unit(id);
            steps = planner.lesson(unit.lessons().get(getIntent().getIntExtra(EXTRA_LESSON, 0)), learner, true);
        }
        SignMatcher matcher = new SignMatcher(app.letterReader());
        List<Exercise> possible = new ArrayList<>();
        for (Exercise e : steps) {
            if (e.type != Exercise.Type.CAMERA || matcher.supports(app.catalog().sign(e.target))) {
                possible.add(e);
            }
        }
        return possible;
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putSerializable(STATE_SESSION, session);
        out.putString(STATE_CHOSEN, chosen);
        out.putBoolean(STATE_CAMERA_DONE, cameraDone);
        out.putStringArrayList(STATE_UNLOCKED, unlocked);
        out.putInt(STATE_KNOWN, known);
        out.putSerializable(STATE_LOOT, loot);
    }

    private void askToLeave() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.leave_title)
                .setMessage(R.string.leave_message)
                .setPositiveButton(R.string.stay, null)
                .setNegativeButton(R.string.leave, (d, w) -> finish())
                .show();
    }

    // Steps

    private void show(boolean restored) {
        ui.progress.setProgressCompat(Math.round(session.progress() * 1000), !restored);
        confirmExit.setEnabled(!session.finished() && session.position() > 0);
        optionViews.clear();
        Fragment old = getSupportFragmentManager().findFragmentById(R.id.step);
        boolean camera = !session.finished() && session.current().type == Exercise.Type.CAMERA;
        if (old != null && !(restored && camera)) {
            getSupportFragmentManager().beginTransaction().remove(old).commitNow();
        }
        if (!(restored && camera && old != null)) {
            ui.step.removeAllViews();
        }
        if (session.finished()) {
            showSummary();
            return;
        }
        Exercise e = session.current();
        switch (e.type) {
            case INTRO:
                showIntro(e);
                break;
            case CAMERA:
                if (old == null || !restored) {
                    getSupportFragmentManager().beginTransaction()
                            .add(R.id.step, PracticeFragment.of(e.target, true)).commitNow();
                }
                hideFeedback(cameraDone);
                if (cameraDone) {
                    feedback(true, getString(R.string.practice_done), null);
                }
                return;
            case TEXT_TO_SIGN:
                showPick(e);
                break;
            default:
                showChoice(e);
        }
        if (!restored) {
            Ui.enter(ui.step);
        }
        if (chosen != null) {
            reveal(e);
        }
    }

    private void hideFeedback(boolean buttonVisible) {
        ui.feedbackTitle.setVisibility(View.GONE);
        ui.feedbackDetail.setVisibility(View.GONE);
        ui.feedback.setBackgroundColor(0);
        ui.feedback.setVisibility(buttonVisible ? View.VISIBLE : View.GONE);
        fitStep();
        ui.next.setText(R.string.next);
    }

    private void showIntro(Exercise e) {
        StepIntroBinding b = StepIntroBinding.inflate(getLayoutInflater(), ui.step, true);
        Sign s = app.catalog().sign(e.target);
        b.player.setSign(s.id);
        b.player.setDescription(Labels.full(this, s));
        b.title.setText(Labels.full(this, s));
        b.moments.bind(s.id, b.player);
        b.how.setText(Labels.colorFingers(this, s.howTo, false));
        b.tip.setText(Labels.colorFingers(this, s.tip, false));
        b.tip.setVisibility(s.tip.isEmpty() ? View.GONE : View.VISIBLE);
        hideFeedback(true);
    }

    private void showChoice(Exercise e) {
        StepChoiceBinding b = StepChoiceBinding.inflate(getLayoutInflater(), ui.step, true);
        boolean word = e.type == Exercise.Type.READ_WORD;
        b.question.setText(word ? R.string.question_word : R.string.question_meaning);
        if (word) {
            List<String> letters = Catalog.spell(e.target);
            b.player.setWord(letters, ReadingPace.holdMs(app.progress().get(), letters));
        } else {
            b.player.setSign(e.target);
        }
        for (String option : e.options) {
            MaterialButton button = ItemOptionBinding.inflate(getLayoutInflater(), b.options, false).getRoot();
            button.setText(word ? option : app.catalog().sign(option).label);
            addOption(b.options, button, e, option);
        }
        hideFeedback(false);
    }

    private void showPick(Exercise e) {
        StepChoiceBinding b = StepChoiceBinding.inflate(getLayoutInflater(), ui.step, true);
        Sign s = app.catalog().sign(e.target);
        b.question.setText(getString(R.string.question_which, Labels.inSentence(this, s)));
        b.player.setVisibility(View.GONE);
        int n = 0;
        // Taller cards on tall screens, with room left for the answer panel.
        int height = Math.max(getResources().getDimensionPixelSize(R.dimen.option_sign_height),
                getResources().getDisplayMetrics().heightPixels / 4);
        for (String option : e.options) {
            ItemOptionSignBinding card = ItemOptionSignBinding.inflate(getLayoutInflater(), b.options, false);
            card.getRoot().getLayoutParams().height = height;
            card.pose.setSign(option, true);
            card.getRoot().setContentDescription(getString(R.string.option_n, ++n));
            addOption(b.options, card.getRoot(), e, option);
        }
        hideFeedback(false);
    }

    private void addOption(GridLayout grid, View view, Exercise e, String option) {
        int gap = getResources().getDimensionPixelSize(R.dimen.option_gap);
        GridLayout.LayoutParams p = (GridLayout.LayoutParams) view.getLayoutParams();
        p.width = 0;
        p.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, GridLayout.FILL, 1f);
        p.setMargins(gap, gap, gap, gap);
        view.setTag(option);
        view.setOnClickListener(v -> answer(e, option));
        optionViews.add(view);
        grid.addView(view, p);
    }

    private void answer(Exercise e, String option) {
        if (chosen != null) {
            return;
        }
        chosen = option;
        boolean ok = option.equals(e.target);
        session.answer(ok);
        unlocked.addAll(e.type != Exercise.Type.READ_WORD
                ? app.progress().record(e.target, Skill.RECOGNIZE, ok)
                : app.progress().recordReading());
        if (ok) {
            Ui.good(ui.getRoot());
        } else {
            Ui.bad(ui.getRoot());
        }
        reveal(e);
    }

    /** Colors the options and explains the answer. */
    private void reveal(Exercise e) {
        for (View v : optionViews) {
            boolean target = v.getTag().equals(e.target);
            boolean picked = v.getTag().equals(chosen);
            v.setClickable(false);
            if (v instanceof MaterialButton) {
                MaterialButton b = (MaterialButton) v;
                if (target || picked) {
                    paint(b, target);
                } else {
                    b.setAlpha(0.6f);
                }
            } else {
                ItemOptionSignBinding card = ItemOptionSignBinding.bind(v);
                card.getRoot().setStrokeColor(ContextCompat.getColor(this, target ? R.color.finger_middle
                        : picked ? R.color.finger_index : android.R.color.transparent));
                String label = app.catalog().sign((String) v.getTag()).label;
                card.name.setText(label);
                card.name.setVisibility(View.VISIBLE);
                card.name.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        target ? R.drawable.ic_check : picked ? R.drawable.ic_close : 0, 0, 0, 0);
                v.setContentDescription(label);
            }
        }
        boolean ok = chosen.equals(e.target);
        if (e.type == Exercise.Type.READ_WORD) {
            feedback(ok, ok ? getString(e.retry ? R.string.right_retry : R.string.right)
                    : getString(R.string.wrong, getString(R.string.the_word, e.target)),
                    ok ? null : getString(R.string.wrong_detail));
            return;
        }
        Sign s = app.catalog().sign(e.target);
        String detail = ok ? null : s.tip.isEmpty() ? getString(R.string.wrong_detail) : s.tip;
        feedback(ok, ok ? getString(e.retry ? R.string.right_retry : R.string.right)
                : getString(R.string.wrong, Labels.inSentence(this, s)), detail);
    }

    private void paint(MaterialButton b, boolean good) {
        int back = MaterialColors.getColor(b, good ? com.google.android.material.R.attr.colorTertiaryContainer
                : com.google.android.material.R.attr.colorErrorContainer);
        int front = MaterialColors.getColor(b, good ? com.google.android.material.R.attr.colorOnTertiaryContainer
                : com.google.android.material.R.attr.colorOnErrorContainer);
        b.setBackgroundTintList(ColorStateList.valueOf(back));
        b.setTextColor(front);
        b.setStrokeColor(ColorStateList.valueOf(front));
        b.setIconResource(good ? R.drawable.ic_check : R.drawable.ic_close);
        b.setIconTint(ColorStateList.valueOf(front));
    }

    private void feedback(boolean ok, String title, String detail) {
        int back = MaterialColors.getColor(ui.feedback, ok ? com.google.android.material.R.attr.colorTertiaryContainer
                : com.google.android.material.R.attr.colorErrorContainer);
        int front = MaterialColors.getColor(ui.feedback, ok
                ? com.google.android.material.R.attr.colorOnTertiaryContainer
                : com.google.android.material.R.attr.colorOnErrorContainer);
        ui.feedback.setVisibility(View.VISIBLE);
        fitStep();
        ui.feedback.setBackgroundColor(back);
        ui.feedbackTitle.setVisibility(View.VISIBLE);
        ui.feedbackTitle.setText(title);
        ui.feedbackTitle.setTextColor(front);
        ui.feedbackDetail.setVisibility(detail == null ? View.GONE : View.VISIBLE);
        ui.feedbackDetail.setText(detail);
        ui.feedbackDetail.setTextColor(front);
    }

    // Camera steps

    @Override
    public void onPracticeDone(String sign) {
        cameraDone = true;
        session.answer(true);
        unlocked.addAll(app.progress().record(sign, Skill.PRODUCE, true));
        feedback(true, getString(R.string.practice_done), null);
    }

    @Override
    public void onPracticeSkipped(boolean all) {
        // Skipping is not a mistake: nothing is recorded.
        if (all) {
            session.skipCamera();
        }
        next();
    }

    private void next() {
        if (session.finished()) {
            finish();
            return;
        }
        chosen = null;
        cameraDone = false;
        session.advance();
        show(false);
    }

    private void showSummary() {
        ui.progress.setVisibility(View.INVISIBLE);
        hideFeedback(true);
        ui.next.setText(R.string.back_to_path);
        LearnerState learner = app.progress().get();
        if (session.position() == 0) {
            ViewMessageBinding m = ViewMessageBinding.inflate(getLayoutInflater(), ui.step, true);
            m.title.setText(R.string.empty_review);
            m.detail.setText(R.string.empty_review_detail);
            return;
        }
        StepSummaryBinding b = StepSummaryBinding.inflate(getLayoutInflater(), ui.step, true);
        b.title.setText(getIntent().hasExtra(EXTRA_UNIT) ? R.string.lesson_done : R.string.review_done);
        int right = session.firstTryRight(), total = session.firstTryTotal();
        b.score.setVisibility(total == 0 ? View.GONE : View.VISIBLE);
        b.score.setText(right == total ? getString(R.string.lesson_perfect)
                : getString(R.string.lesson_score, right, total));
        int left = learner.dailyGoal - learner.activityOn(Days.today());
        b.goal.setText(left > 0 ? getString(R.string.lesson_goal_left, left) : getString(R.string.lesson_goal_done));
        if (loot == null) {
            unlocked.addAll(app.progress().happened(Challenge.Event.LESSON));
            loot = Rewards.collect(this, unlocked, learner.knownCount() - known);
            Sounds.play(this, loot.isEmpty() ? Sounds.Effect.DONE : Sounds.Effect.PRIZE);
        }
        Rewards.fill(b.rewards, loot);
        b.window.cheer("W_bien");
        List<Sign> missed = new ArrayList<>();
        for (String id : session.missed()) {
            if (app.catalog().has(id)) {
                missed.add(app.catalog().sign(id));
            }
        }
        b.missedTitle.setVisibility(missed.isEmpty() ? View.GONE : View.VISIBLE);
        for (Sign s : missed) {
            MasteryTile tile = new MasteryTile(this);
            tile.bind(s, learner.get(s.id, Skill.RECOGNIZE).box);
            tile.setOnClickListener(v -> startActivity(SignActivity.intent(this, s.id)));
            b.missed.addView(tile, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }
}
