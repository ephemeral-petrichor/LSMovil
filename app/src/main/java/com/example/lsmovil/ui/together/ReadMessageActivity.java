package com.example.lsmovil.ui.together;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.databinding.ActivityReadBinding;
import com.example.lsmovil.domain.ReadingPace;
import com.example.lsmovil.domain.SecretMessage;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.rewards.Rewards;

import java.util.List;

/** Opens a code that somebody sent, plays it and checks what the learner read. */
public class ReadMessageActivity extends AppCompatActivity {
    private static final String STATE_MESSAGE = "message";
    private static final String STATE_TRIES = "tries";
    private static final String STATE_SOLVED = "solved";
    /** After this many misses, seeing the answer teaches more than trying again. */
    private static final int TRIES = 2;

    private ActivityReadBinding ui;
    private String message;
    private int tries;
    private boolean solved;

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        ui = ActivityReadBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, false);
        Ui.insets(ui.scroll, false, true);
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        ui.paste.setOnClickListener(v -> paste());
        ui.open.setOnClickListener(v -> open(String.valueOf(ui.code.getText())));
        ui.check.setOnClickListener(v -> check());
        ui.answer.setOnEditorActionListener((v, action, e) -> {
            if (action == EditorInfo.IME_ACTION_DONE) {
                check();
            }
            return false;
        });
        ui.show.setOnClickListener(v -> solve(false));
        ui.reply.setOnClickListener(v -> {
            startActivity(new Intent(this, WriteMessageActivity.class));
            finish();
        });
        if (state != null) {
            message = state.getString(STATE_MESSAGE);
            tries = state.getInt(STATE_TRIES);
            solved = state.getBoolean(STATE_SOLVED);
        }
        show();
    }

    private void paste() {
        ClipboardManager board = ContextCompat.getSystemService(this, ClipboardManager.class);
        ClipData clip = board == null ? null : board.getPrimaryClip();
        CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).coerceToText(this);
        open(text == null ? "" : text.toString());
    }

    private void open(String text) {
        String found = SecretMessage.decode(text);
        if (found == null) {
            ui.codeField.setError(getString(R.string.read_no_code));
            return;
        }
        ui.codeField.setError(null);
        message = found;
        tries = 0;
        solved = false;
        show();
        WindowCompat.getInsetsController(getWindow(), ui.getRoot()).hide(WindowInsetsCompat.Type.ime());
    }

    private void show() {
        ui.input.setVisibility(message == null ? View.VISIBLE : View.GONE);
        ui.reading.setVisibility(message == null ? View.GONE : View.VISIBLE);
        if (message == null) {
            return;
        }
        List<String> letters = Catalog.spell(message);
        ui.player.setMessage(message, ReadingPace.holdMs(LsmApp.from(this).progress().get(), letters));
        ui.blanks.setText(message.replaceAll("[^ ]", "_ ").replace("  ", "   "));
        ui.blanks.setContentDescription(getResources().getQuantityString(
                R.plurals.read_length, letters.size(), letters.size()));
        showResult();
    }

    private void showResult() {
        ui.answerField.setVisibility(solved ? View.GONE : View.VISIBLE);
        ui.check.setVisibility(solved ? View.GONE : View.VISIBLE);
        ui.show.setVisibility(!solved && tries >= TRIES ? View.VISIBLE : View.GONE);
        ui.reply.setVisibility(solved ? View.VISIBLE : View.GONE);
        if (solved) {
            ui.blanks.setText(message);
            ui.blanks.setContentDescription(null);
        }
    }

    private void check() {
        String typed = SecretMessage.clean(String.valueOf(ui.answer.getText()));
        if (typed.isEmpty()) {
            return;
        }
        if (typed.equals(message)) {
            solve(true);
            return;
        }
        tries++;
        Ui.bad(ui.getRoot());
        ui.answerField.setError(getString(R.string.read_wrong));
        showResult();
    }

    private void solve(boolean read) {
        solved = true;
        ui.answerField.setError(null);
        WindowCompat.getInsetsController(getWindow(), ui.getRoot()).hide(WindowInsetsCompat.Type.ime());
        showResult();
        ui.question.setText(read ? R.string.read_right : R.string.read_was);
        if (!read) {
            return;
        }
        Ui.good(ui.getRoot());
        Ui.pop(ui.blanks);
        List<String> unlocked = LsmApp.from(this).progress().recordReading();
        Rewards.announce(this, ui.getRoot(), null, unlocked);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_MESSAGE, message);
        out.putInt(STATE_TRIES, tries);
        out.putBoolean(STATE_SOLVED, solved);
    }
}
