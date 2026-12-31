package com.example.lsmovil.ui.practice;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.GridLayout;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.databinding.ActivityFlashBinding;
import com.example.lsmovil.databinding.ItemOptionBinding;
import com.example.lsmovil.domain.Exercise;
import com.example.lsmovil.domain.FlashGame;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.ReadingPace;
import com.example.lsmovil.domain.Skill;
import com.example.lsmovil.ui.Sounds;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.explore.SignActivity;
import com.example.lsmovil.ui.rewards.Rewards;
import com.example.lsmovil.ui.widget.MasteryTile;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Relámpago: signs to read one after another, with or without a clock. */
public class FlashActivity extends AppCompatActivity {
    private static final String EXTRA_WORDS = "words";
    private static final String STATE_GAME = "game";
    private static final String STATE_LOOT = "loot";
    private static final String STATE_RECORD = "record";
    private static final int ENOUGH = 8;
    private static final long TICK_MS = 50, GOOD_MS = 380, BAD_MS = 1500;
    /** Signs shown to people who have not met enough of them yet. */
    private static final String[] FIRST_UNITS = {"vocales", "arriba"};

    private ActivityFlashBinding ui;
    private LsmApp app;
    private FlashGame game;
    private Rewards.Loot loot;
    private boolean record, visible;
    private long last;
    private OnBackPressedCallback backToSetup;
    private final Random random = new Random();
    private final Runnable tick = this::tick, next = this::next;

    public static Intent intent(Context c, boolean words) {
        return new Intent(c, FlashActivity.class).putExtra(EXTRA_WORDS, words);
    }

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        app = LsmApp.from(this);
        ui = ActivityFlashBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, false);
        Ui.insets(ui.bottom, false, true);
        ui.toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        backToSetup = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                game = null;
                loot = null;
                show();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backToSetup);
        ui.modes.check(getIntent().getBooleanExtra(EXTRA_WORDS, false) ? R.id.mode_words : R.id.mode_timed);
        ui.modes.setOnCheckedStateChangeListener((g, ids) -> describe());
        ui.main.setOnClickListener(v -> start());
        if (state != null) {
            game = (FlashGame) state.getSerializable(STATE_GAME);
            loot = (Rewards.Loot) state.getSerializable(STATE_LOOT);
            record = state.getBoolean(STATE_RECORD);
        }
        show();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putSerializable(STATE_GAME, game);
        out.putSerializable(STATE_LOOT, loot);
        out.putBoolean(STATE_RECORD, record);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        if (game != null && loot == null) {
            if (game.answer() != null) {
                ui.getRoot().postDelayed(next, GOOD_MS);
            } else {
                run();
            }
        }
    }

    @Override
    protected void onStop() {
        visible = false;
        ui.getRoot().removeCallbacks(tick);
        ui.getRoot().removeCallbacks(next);
        super.onStop();
    }

    private List<String> pool() {
        LearnerState s = app.progress().get();
        List<String> out = new ArrayList<>();
        for (Sign sign : app.catalog().all()) {
            if (s.knows(sign.id)) {
                out.add(sign.id);
            }
        }
        for (String unit : FIRST_UNITS) {
            for (String id : app.catalog().unit(unit).signs) {
                if (out.size() < ENOUGH && !out.contains(id)) {
                    out.add(id);
                }
            }
        }
        return out;
    }

    private FlashGame.Mode mode() {
        int id = ui.modes.getCheckedChipId();
        return id == R.id.mode_words ? FlashGame.Mode.WORDS : id == R.id.mode_calm ? FlashGame.Mode.CALM
                : FlashGame.Mode.TIMED;
    }

    private void start() {
        game = new FlashGame(mode(), pool());
        loot = null;
        record = false;
        next();
    }

    private void next() {
        ui.getRoot().removeCallbacks(next);
        if (game == null) {
            return;
        }
        if (game.finished()) {
            finishGame();
            return;
        }
        game.next(app.catalog(), app.progress().get(), random);
        show();
        run();
    }

    // Clock

    private void run() {
        ui.getRoot().removeCallbacks(tick);
        if (visible && game != null && game.mode == FlashGame.Mode.TIMED && game.answer() == null && !game.finished()) {
            last = SystemClock.uptimeMillis();
            ui.getRoot().postDelayed(tick, TICK_MS);
        }
    }

    private void tick() {
        if (game == null || game.answer() != null) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        // It would not be fair to count the time before the sign appears.
        if (ui.window.isReady()) {
            game.spend(now - last);
        }
        last = now;
        ui.clock.setProgress(game.progress());
        if (game.finished()) {
            finishGame();
        } else {
            ui.getRoot().postDelayed(tick, TICK_MS);
        }
    }

    // Screens

    private void show() {
        boolean setup = game == null, done = loot != null, playing = !setup && !done;
        boolean words = !setup && game.mode == FlashGame.Mode.WORDS;
        backToSetup.setEnabled(!setup);
        ui.clock.setVisibility(playing ? View.VISIBLE : View.INVISIBLE);
        ui.scoreRow.setVisibility(playing ? View.VISIBLE : View.GONE);
        ui.window.setVisibility(playing && words ? View.GONE : View.VISIBLE);
        ui.player.setVisibility(playing && words ? View.VISIBLE : View.GONE);
        ui.title.setVisibility(playing ? View.GONE : View.VISIBLE);
        ui.detail.setVisibility(playing ? View.GONE : View.VISIBLE);
        ui.modes.setVisibility(playing ? View.GONE : View.VISIBLE);
        ui.options.setVisibility(playing ? View.VISIBLE : View.GONE);
        ui.bottom.setVisibility(playing ? View.GONE : View.VISIBLE);
        ui.rewards.setVisibility(done ? View.VISIBLE : View.GONE);
        boolean missed = done && !game.missed().isEmpty();
        ui.missedTitle.setVisibility(missed ? View.VISIBLE : View.GONE);
        ui.missed.setVisibility(missed ? View.VISIBLE : View.GONE);
        ui.main.setText(done ? R.string.flash_again : R.string.flash_start);
        if (setup) {
            ui.title.setText(R.string.flash_setup);
            if (ui.window.signer() != null) {
                ui.window.signer().idle(true);
            } else {
                ui.window.setSign("L_L");
            }
            describe();
        } else if (done) {
            result();
        } else {
            round();
        }
        ui.scroll.scrollTo(0, 0);
    }

    private void describe() {
        if (game != null) {
            return;
        }
        FlashGame.Mode m = mode();
        String text = getString(m == FlashGame.Mode.TIMED ? R.string.flash_setup_timed
                : m == FlashGame.Mode.CALM ? R.string.flash_setup_calm : R.string.flash_setup_words);
        int best = app.settings().flashBest();
        ui.detail.setText(m == FlashGame.Mode.TIMED && best > 0
                ? text + "\n" + getString(R.string.flash_best, best) : text);
    }

    private void round() {
        Exercise e = game.round();
        ui.clock.setProgress(game.progress());
        score();
        boolean word = e.type == Exercise.Type.READ_WORD;
        if (word) {
            List<String> letters = Catalog.spell(e.target);
            ui.player.setWord(letters, ReadingPace.holdMs(app.progress().get(), letters));
        } else {
            ui.window.ask(e.target);
        }
        ui.options.removeAllViews();
        int gap = getResources().getDimensionPixelSize(R.dimen.option_gap);
        for (String option : e.options) {
            MaterialButton b = ItemOptionBinding.inflate(getLayoutInflater(), ui.options, false).getRoot();
            b.setText(word ? option : app.catalog().sign(option).label);
            b.setTag(option);
            GridLayout.LayoutParams p = (GridLayout.LayoutParams) b.getLayoutParams();
            p.width = 0;
            p.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, GridLayout.FILL, 1f);
            p.setMargins(gap, gap, gap, gap);
            b.setOnClickListener(v -> answer(option));
            ui.options.addView(b, p);
        }
        if (game.answer() != null) {
            reveal();
        }
    }

    private void score() {
        ui.score.setText(String.valueOf(game.right()));
        ui.score.setContentDescription(getResources().getQuantityString(R.plurals.flash_result, game.right(), game.right()));
        ui.streak.setVisibility(game.streak() >= 2 ? View.VISIBLE : View.INVISIBLE);
        ui.streak.setText(getString(R.string.flash_streak, game.streak()));
    }

    private void answer(String option) {
        if (game == null || game.answer() != null || game.finished()) {
            return;
        }
        boolean ok = game.answer(option);
        if (ok) {
            Ui.good(ui.getRoot());
            Ui.pop(ui.score);
            if (game.mode == FlashGame.Mode.WORDS) {
                app.progress().recordReading();
            }
            if (game.streak() % 5 == 0 && ui.window.signer() != null) {
                ui.window.signer().celebrate();
            }
        } else {
            Ui.bad(ui.getRoot());
        }
        score();
        ui.clock.setProgress(game.progress());
        reveal();
        ui.getRoot().postDelayed(next, ok ? GOOD_MS : BAD_MS);
    }

    private void reveal() {
        for (int i = 0; i < ui.options.getChildCount(); i++) {
            MaterialButton b = (MaterialButton) ui.options.getChildAt(i);
            boolean target = b.getTag().equals(game.round().target), picked = b.getTag().equals(game.answer());
            b.setClickable(false);
            if (!target && !picked) {
                b.setAlpha(0.5f);
                continue;
            }
            int back = MaterialColors.getColor(b, target ? com.google.android.material.R.attr.colorTertiaryContainer
                    : com.google.android.material.R.attr.colorErrorContainer);
            int front = MaterialColors.getColor(b, target ? com.google.android.material.R.attr.colorOnTertiaryContainer
                    : com.google.android.material.R.attr.colorOnErrorContainer);
            b.setBackgroundTintList(ColorStateList.valueOf(back));
            b.setTextColor(front);
            b.setStrokeColor(ColorStateList.valueOf(front));
            b.setIconResource(target ? R.drawable.ic_check : R.drawable.ic_close);
            b.setIconTint(ColorStateList.valueOf(front));
        }
    }

    private void finishGame() {
        ui.getRoot().removeCallbacks(tick);
        List<String> achievements = game.mode == FlashGame.Mode.WORDS ? new ArrayList<>()
                : app.progress().recordFlash(game.right());
        if (game.mode == FlashGame.Mode.TIMED && game.right() > app.settings().flashBest()) {
            app.settings().setFlashBest(game.right());
            record = true;
        }
        loot = Rewards.collect(this, achievements, 0);
        // The last quick taps of the game must not open a prize.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        ui.getRoot().postDelayed(() -> getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE), 700);
        Sounds.play(this, loot.isEmpty() ? Sounds.Effect.DONE : Sounds.Effect.PRIZE);
        show();
    }

    private void result() {
        ui.window.cheer("W_bien");
        ui.title.setText(getResources().getQuantityString(R.plurals.flash_result, game.right(), game.right()));
        ui.detail.setText(game.mode != FlashGame.Mode.TIMED ? getString(R.string.flash_result_calm, game.answered())
                : record ? getString(R.string.flash_record)
                : getString(R.string.flash_result_best, app.settings().flashBest()));
        Rewards.fill(ui.rewards, loot);
        ui.missed.removeAllViews();
        LearnerState s = app.progress().get();
        for (String id : game.missed()) {
            MasteryTile tile = new MasteryTile(this);
            tile.bind(app.catalog().sign(id), s.get(id, Skill.RECOGNIZE).box);
            tile.setOnClickListener(v -> startActivity(SignActivity.intent(this, id)));
            ui.missed.addView(tile, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }
}
