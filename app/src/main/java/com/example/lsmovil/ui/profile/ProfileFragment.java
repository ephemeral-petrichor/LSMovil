package com.example.lsmovil.ui.profile;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.account.AccountUser;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.data.Days;
import com.example.lsmovil.databinding.FragmentProfileBinding;
import com.example.lsmovil.databinding.ItemAchievementBinding;
import com.example.lsmovil.databinding.ItemSkillBinding;
import com.example.lsmovil.domain.Achievements;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.Skill;
import com.example.lsmovil.domain.Streak;
import com.example.lsmovil.three.Studio;
import com.example.lsmovil.ui.Sounds;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.account.AccountActivity;
import com.example.lsmovil.ui.rewards.CollectionActivity;
import com.example.lsmovil.ui.rewards.Rewards;
import com.example.lsmovil.ui.rewards.WardrobeActivity;
import com.example.lsmovil.ui.widget.Labels;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

/** What the learner can do, their rhythm, and the settings. */
public class ProfileFragment extends Fragment {
    private FragmentProfileBinding ui;
    private LsmApp app;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        ui = FragmentProfileBinding.inflate(inflater, parent, false);
        return ui.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        Ui.insets(view, true, false);
        app = LsmApp.from(requireContext());
        ui.goal.setOnClickListener(v -> chooseGoal());
        ui.left.setOnClickListener(v -> {
            app.settings().setLeftHanded(!app.settings().leftHanded());
            showSettings();
        });
        ui.three.setOnClickListener(v -> {
            app.settings().setThreeD(!app.settings().threeD());
            // Every stage chooses its look when it is created.
            requireActivity().recreate();
        });
        ui.fingers.setOnClickListener(v -> {
            app.settings().setFingerColors(!app.settings().fingerColors());
            showSettings();
        });
        ui.sounds.setOnClickListener(v -> {
            app.settings().setSounds(!app.settings().sounds());
            showSettings();
            Sounds.play(requireContext(), Sounds.Effect.RIGHT);
        });
        boolean able = Studio.supported(requireContext());
        ui.three.setEnabled(able);
        ui.threeDetail.setText(able ? R.string.setting_three_detail : R.string.setting_three_missing);
        ui.wardrobe.setOnClickListener(v -> startActivity(new Intent(requireContext(), WardrobeActivity.class)));
        ui.collection.setOnClickListener(v -> startActivity(new Intent(requireContext(), CollectionActivity.class)));
        ui.account.setOnClickListener(v -> startActivity(new Intent(requireContext(), AccountActivity.class)));
        ui.about.setOnClickListener(v -> startActivity(new Intent(requireContext(), AboutActivity.class)));
        ui.reset.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.reset_title)
                .setMessage(R.string.reset_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    app.progress().reset();
                    Snackbar.make(ui.getRoot(), R.string.reset_done, Snackbar.LENGTH_SHORT).show();
                }).show());
        app.progress().observe().observe(getViewLifecycleOwner(), this::show);
    }

    @Override
    public void onResume() {
        super.onResume();
        show(app.progress().get());
        showSettings();
        boolean wardrobe = Rewards.wardrobe(requireContext());
        ui.window.setVisibility(wardrobe ? View.VISIBLE : View.GONE);
        ui.wardrobe.setVisibility(wardrobe ? View.VISIBLE : View.GONE);
        if (ui.window.signer() != null) {
            ui.window.signer().setLook(app.settings().look());
            ui.window.signer().idle(true);
            ui.window.signer().setOnClickListener(v -> startActivity(new Intent(requireContext(), WardrobeActivity.class)));
        }
    }

    private void show(LearnerState s) {
        Streak streak = Streak.of(s.activity(), Days.today());
        ui.streak.setText(Labels.rhythm(requireContext(), s, streak));
        ui.grace.setText(streak.graceLeft == 0 ? getString(R.string.grace_none)
                : getResources().getQuantityString(R.plurals.grace_left, streak.graceLeft, streak.graceLeft));
        ui.week.bind(s, streak);
        skill(ui.lettersRead, R.string.skill_letters_read, SignKind.LETTER, Skill.RECOGNIZE, s);
        skill(ui.lettersMake, R.string.skill_letters_make, SignKind.LETTER, Skill.PRODUCE, s);
        skill(ui.numbers, R.string.skill_numbers, SignKind.NUMBER, Skill.RECOGNIZE, s);
        skill(ui.words, R.string.skill_words, SignKind.WORD, Skill.RECOGNIZE, s);

        ui.achievements.removeAllViews();
        for (Achievements.Status a : Achievements.evaluate(app.catalog(), s)) {
            boolean done = s.achievements().containsKey(a.id);
            ItemAchievementBinding row = ItemAchievementBinding.inflate(getLayoutInflater(), ui.achievements, true);
            row.name.setText(Labels.achievement(requireContext(), a.id));
            row.name.setTextColor(color(done ? com.google.android.material.R.attr.colorOnSurface
                    : com.google.android.material.R.attr.colorOnSurfaceVariant));
            row.icon.setBackgroundResource(done ? R.drawable.bg_node_done : R.drawable.bg_node);
            row.icon.setColorFilter(color(done ? com.google.android.material.R.attr.colorOnTertiary
                    : com.google.android.material.R.attr.colorOnSurfaceVariant));
            row.icon.setImageResource(done ? R.drawable.ic_check : R.drawable.ic_trophy);
            row.count.setVisibility(done || a.total == 1 ? View.GONE : View.VISIBLE);
            row.count.setText(getString(R.string.count_of, a.done, a.total));
        }
        ui.goalDetail.setText(getString(R.string.setting_goal_value, s.dailyGoal));
    }

    private int color(int attr) {
        return MaterialColors.getColor(ui.getRoot(), attr);
    }

    private void skill(ItemSkillBinding row, int name, SignKind kind, Skill skill, LearnerState s) {
        List<Sign> signs = app.catalog().ofKind(kind);
        int n = 0;
        for (Sign sign : signs) {
            n += s.get(sign.id, skill).box > 0 ? 1 : 0;
        }
        row.name.setText(name);
        row.count.setText(getString(R.string.count_of, n, signs.size()));
        row.bar.setMax(signs.size());
        row.bar.setProgressCompat(n, false);
    }

    private void showSettings() {
        ui.leftSwitch.setChecked(app.settings().leftHanded());
        ui.threeSwitch.setChecked(app.settings().threeD() && ui.three.isEnabled());
        ui.fingersSwitch.setChecked(app.settings().fingerColors());
        ui.soundsSwitch.setChecked(app.settings().sounds());
        AccountUser user = app.account().user();
        ui.accountDetail.setText(user == null ? getString(R.string.setting_account_off)
                : getString(R.string.setting_account_on, user.email));
    }

    private void chooseGoal() {
        int[] values = getResources().getIntArray(R.array.goal_values);
        int selected = -1;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == app.progress().get().dailyGoal) {
                selected = i;
            }
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.setting_goal)
                .setSingleChoiceItems(R.array.goal_names, selected, (d, i) -> {
                    app.progress().setDailyGoal(values[i]);
                    d.dismiss();
                }).setNegativeButton(R.string.cancel, null).show();
    }

    @Override
    public void onDestroyView() {
        ui = null;
        super.onDestroyView();
    }
}
