package com.example.lsmovil.ui.together;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.databinding.ActivityPairBinding;
import com.example.lsmovil.databinding.ItemOptionBinding;
import com.example.lsmovil.domain.Challenge;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.PairGame;
import com.example.lsmovil.domain.Skill;
import com.example.lsmovil.ui.Sounds;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.rewards.Rewards;
import com.example.lsmovil.ui.explore.SignActivity;
import com.example.lsmovil.ui.widget.Labels;
import com.example.lsmovil.ui.widget.MasteryTile;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The game for two people and one phone. Results are not saved: they belong to both. */
public class PairActivity extends AppCompatActivity {
    private static final String STATE_GAME = "game";
    /** With fewer signs than this, the answers would repeat too much. */
    private static final int MIN_KNOWN = 6;

    private ActivityPairBinding ui;
    private LsmApp app;
    private PairGame game;
    private OnBackPressedCallback backToSetup;

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        app = LsmApp.from(this);
        ui = ActivityPairBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, false);
        Ui.insets(ui.bottom, false, true);
        ui.toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        backToSetup = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                game = null;
                show(true);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backToSetup);
        ui.main.setOnClickListener(v -> next());
        boolean enough = known().size() >= MIN_KNOWN;
        ui.poolKnown.setVisibility(enough ? View.VISIBLE : View.GONE);
        if (state == null) {
            ui.pools.check(enough ? R.id.pool_known : R.id.pool_words);
        } else {
            game = (PairGame) state.getSerializable(STATE_GAME);
        }
        show(false);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putSerializable(STATE_GAME, game);
    }

    private List<String> known() {
        LearnerState learner = app.progress().get();
        List<String> out = new ArrayList<>();
        for (Sign s : app.catalog().all()) {
            if (learner.knows(s.id)) {
                out.add(s.id);
            }
        }
        return out;
    }

    private List<String> pool() {
        int id = ui.pools.getCheckedChipId();
        if (id == R.id.pool_known) {
            return known();
        }
        List<String> out = new ArrayList<>();
        for (Sign s : app.catalog().ofKind(id == R.id.pool_letters ? SignKind.LETTER
                : id == R.id.pool_numbers ? SignKind.NUMBER : SignKind.WORD)) {
            out.add(s.id);
        }
        return out;
    }

    private void next() {
        if (game == null || game.phase() == PairGame.Phase.DONE) {
            game = new PairGame(app.catalog(), pool(), new Random());
        } else {
            game.advance();
            if (game.phase() == PairGame.Phase.DONE) {
                Sounds.play(this, Sounds.Effect.DONE);
                Rewards.announce(this, ui.getRoot(), ui.bottom,
                        app.progress().happened(Challenge.Event.PAIRS));
            }
        }
        show(true);
    }

    private String person(int i) {
        return getString(i == 0 ? R.string.pair_first : R.string.pair_second);
    }

    private void show(boolean enter) {
        backToSetup.setEnabled(game != null);
        PairGame.Phase phase = game == null ? null : game.phase();
        boolean sign = phase == PairGame.Phase.SIGN, answer = phase == PairGame.Phase.ANSWER;
        boolean done = phase == PairGame.Phase.DONE;
        ui.bar.setVisibility(game == null || done ? View.INVISIBLE : View.VISIBLE);
        if (game != null) {
            ui.bar.setMax(game.total());
            ui.bar.setProgressCompat(game.position() + (answer ? 1 : 0), enter);
        }
        ui.setup.setVisibility(phase == null ? View.VISIBLE : View.GONE);
        ui.image.setVisibility(sign || answer || phase == PairGame.Phase.GUESS ? View.GONE : View.VISIBLE);
        ui.image.setImageResource(done ? R.drawable.mascota_celebra : R.drawable.mascota_saludo);
        ui.player.setVisibility(sign || answer ? View.VISIBLE : View.GONE);
        ui.how.setVisibility(sign ? View.VISIBLE : View.GONE);
        ui.options.setVisibility(phase == PairGame.Phase.GUESS || answer ? View.VISIBLE : View.GONE);
        ui.options.removeAllViews();
        ui.missed.setVisibility(done && !game.missed().isEmpty() ? View.VISIBLE : View.GONE);
        ui.main.setVisibility(phase == PairGame.Phase.GUESS ? View.GONE : View.VISIBLE);
        if (phase == null) {
            text(getString(R.string.pair_setup_title), getString(R.string.pair_setup_detail), R.string.pair_start);
        } else {
            showPhase(phase);
        }
        ui.scroll.scrollTo(0, 0);
        if (enter) {
            Ui.enter(ui.step);
        }
    }

    private void text(CharSequence title, CharSequence detail, int button) {
        ui.title.setText(title);
        ui.detail.setText(detail);
        ui.detail.setVisibility(detail == null ? View.GONE : View.VISIBLE);
        if (button != 0) {
            ui.main.setText(button);
        }
    }

    private void showPhase(PairGame.Phase phase) {
        Sign target = app.catalog().sign(game.round().target);
        String signer = person(game.signer()), reader = person(1 - game.signer());
        switch (phase) {
            case READY:
                text(getString(R.string.pair_ready, signer), getString(R.string.pair_ready_detail, reader),
                        R.string.pair_see);
                break;
            case SIGN:
                text(Labels.full(this, target), getString(R.string.pair_sign_detail), R.string.pair_signed);
                ui.player.setSign(target.id);
                ui.player.setDescription(Labels.full(this, target));
                ui.how.setText(Labels.colorFingers(this, target.howTo, false));
                break;
            case GUESS:
                text(getString(R.string.pair_guess, reader), getString(R.string.pair_guess_detail), 0);
                addOptions();
                break;
            case ANSWER:
                boolean ok = game.answer().equals(target.id);
                text(getString(ok ? R.string.pair_right : R.string.pair_wrong, Labels.inSentence(this, target)),
                        getString(ok ? R.string.pair_right_detail : R.string.pair_wrong_detail), R.string.next);
                ui.player.setSign(target.id);
                ui.player.setDescription(Labels.full(this, target));
                addOptions();
                break;
            default:
                boolean all = game.understood() == game.total();
                text(getString(R.string.pair_done, game.understood(), game.total()),
                        getString(all ? R.string.pair_done_all : R.string.pair_done_detail), R.string.pair_again);
                showMissed();
                Ui.pop(ui.image);
        }
    }

    private void addOptions() {
        boolean open = game.phase() == PairGame.Phase.GUESS;
        int gap = getResources().getDimensionPixelSize(R.dimen.option_gap);
        for (String option : game.round().options) {
            boolean target = option.equals(game.round().target), picked = option.equals(game.answer());
            if (!open && !target && !picked) {
                continue;
            }
            MaterialButton b = ItemOptionBinding.inflate(getLayoutInflater(), ui.options, false).getRoot();
            b.setText(app.catalog().sign(option).label);
            GridLayout.LayoutParams p = (GridLayout.LayoutParams) b.getLayoutParams();
            p.width = 0;
            p.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, GridLayout.FILL, 1f);
            p.setMargins(gap, gap, gap, gap);
            if (open) {
                b.setOnClickListener(v -> guess(option));
            } else {
                b.setClickable(false);
                paint(b, target);
            }
            ui.options.addView(b, p);
        }
    }

    private void guess(String option) {
        if (game.phase() != PairGame.Phase.GUESS) {
            return;
        }
        if (game.guess(option)) {
            Ui.good(ui.getRoot());
        } else {
            Ui.bad(ui.getRoot());
        }
        show(true);
    }

    private static void paint(MaterialButton b, boolean good) {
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

    private void showMissed() {
        ui.missedList.removeAllViews();
        LearnerState learner = app.progress().get();
        for (String id : game.missed()) {
            Sign s = app.catalog().sign(id);
            MasteryTile tile = new MasteryTile(this);
            tile.bind(s, learner.get(id, Skill.RECOGNIZE).box);
            tile.setOnClickListener(v -> startActivity(SignActivity.intent(this, id)));
            ui.missedList.addView(tile, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }
}
