package com.example.lsmovil.ui.together;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.domain.Challenge;
import com.example.lsmovil.databinding.ActivityWriteBinding;
import com.example.lsmovil.domain.SecretMessage;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.rewards.Rewards;

/** Writes a short message, shows it fingerspelled and sends it as a code or as a video. */
public class WriteMessageActivity extends AppCompatActivity {
    private static final long PREVIEW_HOLD_MS = 900;
    private static final long TYPING_PAUSE_MS = 600;
    private ActivityWriteBinding ui;
    private String message = "";
    private final Runnable preview = this::preview;

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        ui = ActivityWriteBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, false);
        Ui.insets(ui.scroll, false, true);
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        ui.field.setCounterMaxLength(SecretMessage.MAX_LENGTH);
        ui.text.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(SecretMessage.MAX_LENGTH)});
        ui.text.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                changed(s.toString());
            }
        });
        ui.sendCode.setOnClickListener(v -> sendCode());
        ui.sendVideo.setOnClickListener(v ->
                VideoSheet.message(message).show(getSupportFragmentManager(), "video"));
        changed(String.valueOf(ui.text.getText()));
    }

    @Override
    protected void onRestoreInstanceState(Bundle state) {
        super.onRestoreInstanceState(state);
        changed(String.valueOf(ui.text.getText()));
    }

    private void changed(String typed) {
        String clean = SecretMessage.clean(typed);
        // Numbers and signs are not spelled with letters, so they would vanish without notice.
        ui.field.setHelperText(getString(typed.matches("[\\p{L}\\p{M}\\s]*") ? R.string.write_help
                : R.string.write_only_letters));
        if (clean.equals(message) && !clean.isEmpty()) {
            return;
        }
        message = clean;
        ui.sendCode.setEnabled(!clean.isEmpty());
        ui.sendVideo.setEnabled(!clean.isEmpty());
        ui.preview.setVisibility(clean.isEmpty() ? View.GONE : View.VISIBLE);
        ui.getRoot().removeCallbacks(preview);
        if (!clean.isEmpty()) {
            ui.getRoot().postDelayed(preview, TYPING_PAUSE_MS);
        }
    }

    private void preview() {
        ui.player.setMessage(message, PREVIEW_HOLD_MS);
        ui.player.setDescription(message);
    }

    private void sendCode() {
        String text = getString(R.string.message_text, SecretMessage.encode(message), getString(R.string.about_code_url));
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text), null));
        LsmApp.from(this).progress().happened(Challenge.Event.WRITTEN);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The message was sent, and now the app is on screen again to tell it.
        Rewards.announce(this, ui.getRoot(), null, java.util.Collections.emptyList());
    }

    @Override
    protected void onDestroy() {
        if (ui != null) {
            ui.getRoot().removeCallbacks(preview);
        }
        super.onDestroy();
    }
}
