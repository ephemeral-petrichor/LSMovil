package com.example.lsmovil.ui.practice;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.databinding.ActivityContainerBinding;
import com.example.lsmovil.domain.Skill;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.widget.Labels;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

/** Camera practice of a single sign, opened from the dictionary. */
public class PracticeActivity extends AppCompatActivity implements PracticeFragment.Host {
    private static final String EXTRA_SIGN = "sign";
    private ActivityContainerBinding ui;

    public static Intent intent(Context c, String sign) {
        return new Intent(c, PracticeActivity.class).putExtra(EXTRA_SIGN, sign);
    }

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        ui = ActivityContainerBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, true);
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        String sign = getIntent().getStringExtra(EXTRA_SIGN);
        if (sign == null || !LsmApp.from(this).catalog().has(sign)) {
            finish();
            return;
        }
        if (state == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(R.id.content, PracticeFragment.of(sign, false)).commit();
        }
    }

    @Override
    public void onPracticeDone(String sign) {
        List<String> unlocked = LsmApp.from(this).progress().record(sign, Skill.PRODUCE, true);
        String text = unlocked.isEmpty() ? getString(R.string.practice_done)
                : getString(R.string.achievement_new, Labels.achievement(this, unlocked.get(0)));
        Snackbar.make(ui.getRoot(), text, Snackbar.LENGTH_INDEFINITE)
                .setAction(R.string.practice_again, v -> {
                    PracticeFragment f = (PracticeFragment) getSupportFragmentManager()
                            .findFragmentById(R.id.content);
                    if (f != null) {
                        f.again();
                    }
                }).show();
    }

    @Override
    public void onPracticeSkipped(boolean all) {
        finish();
    }
}
