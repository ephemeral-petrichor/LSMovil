package com.example.lsmovil.ui.onboarding;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.databinding.ActivityOnboardingBinding;
import com.example.lsmovil.databinding.ItemWearBinding;
import com.example.lsmovil.domain.Look;
import com.example.lsmovil.domain.Wardrobe;
import com.example.lsmovil.three.Studio;
import com.example.lsmovil.ui.MainActivity;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.lesson.LessonActivity;
import com.example.lsmovil.ui.rewards.Rewards;
import com.example.lsmovil.ui.widget.Labels;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.radiobutton.MaterialRadioButton;

/** Short steps: what the app is, who shows the signs, the dominant hand and the daily goal. */
public class OnboardingActivity extends AppCompatActivity {
    private static final String STATE_STEP = "step";
    private static final String STATE_LEFT = "left";
    private static final String STATE_GOAL = "goal";
    private static final String STATE_PERSON = "person";
    private static final int WELCOME = 0, PERSON = 1, HAND = 2, GOAL = 3;

    private ActivityOnboardingBinding ui;
    private int step;
    private boolean left;
    private int goal = 1;
    /** An item of the wardrobe. */
    private String person = Wardrobe.of(Look.Slot.BODY).get(0).id;
    private OnBackPressedCallback previous;

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        ui = ActivityOnboardingBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, true);
        if (state != null) {
            step = state.getInt(STATE_STEP);
            left = state.getBoolean(STATE_LEFT);
            goal = state.getInt(STATE_GOAL);
            person = state.getString(STATE_PERSON, person);
        }
        previous = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                move(-1);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, previous);
        ui.next.setOnClickListener(v -> {
            if (step == GOAL) {
                finishOnboarding();
            } else {
                move(1);
            }
        });
        show(false);
    }

    private void move(int by) {
        step += by;
        // Without 3D there is nobody to choose.
        if (step == PERSON && !Studio.supported(this)) {
            step += by;
        }
        show(true);
    }

    private void show(boolean animate) {
        previous.setEnabled(step > 0);
        ui.choices.setOnCheckedChangeListener(null);
        ui.choices.removeAllViews();
        ui.people.setVisibility(step == PERSON ? View.VISIBLE : View.GONE);
        ui.image.setVisibility(step == PERSON ? View.GONE : View.VISIBLE);
        switch (step) {
            case WELCOME:
                page(R.drawable.mascota_saludo, R.string.welcome_title, R.string.welcome_body, R.string.welcome_start);
                break;
            case PERSON:
                page(0, R.string.person_title, R.string.person_body, R.string.next);
                people();
                break;
            case HAND:
                page(R.drawable.mascota_piensa, R.string.hand_title, R.string.hand_body, R.string.next);
                choices(new String[]{getString(R.string.hand_right), getString(R.string.hand_left)}, left ? 1 : 0);
                break;
            default:
                page(R.drawable.mascota_descansa, R.string.goal_title, R.string.goal_body, R.string.onboarding_done);
                choices(getResources().getStringArray(R.array.goal_names), goal);
        }
        if (animate) {
            Ui.enter(ui.page);
            ui.getRoot().scrollTo(0, 0);
        }
    }

    private void page(int image, int title, int body, int button) {
        ui.image.setImageResource(image);
        ui.title.setText(title);
        ui.body.setText(body);
        ui.next.setText(button);
    }

    private void people() {
        ui.people.removeAllViews();
        for (Wardrobe.Item item : Wardrobe.of(Look.Slot.BODY)) {
            ItemWearBinding b = ItemWearBinding.inflate(getLayoutInflater(), ui.people, false);
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (ui.people.getChildCount() > 0) {
                place.setMarginStart(getResources().getDimensionPixelSize(R.dimen.person_gap));
            }
            b.getRoot().setLayoutParams(place);
            b.card.getLayoutParams().height = getResources().getDimensionPixelSize(R.dimen.person_card);
            b.lock.setVisibility(View.GONE);
            b.fresh.setVisibility(View.GONE);
            b.name.setText(Labels.item(this, item));
            b.name.setTextAppearance(R.style.Type_BodyLarge);
            b.card.setContentDescription(Labels.item(this, item));
            b.card.setCheckable(true);
            // The person has to be seen well, also when it is the chosen one.
            b.card.setCardForegroundColor(ColorStateList.valueOf(Color.TRANSPARENT));
            b.card.setCheckedIconTint(ContextCompat.getColorStateList(this, R.color.finger_thumb));
            b.card.setOnClickListener(v -> {
                person = item.id;
                mark();
                Ui.tick(v);
            });
            Rewards.picture(b.image, item, firstLook(item.id), 260);
            b.card.setTag(item.id);
            ui.people.addView(b.getRoot());
        }
        mark();
    }

    private void mark() {
        for (Wardrobe.Item item : Wardrobe.of(Look.Slot.BODY)) {
            MaterialCardView card = ui.people.findViewWithTag(item.id);
            boolean on = item.id.equals(person);
            card.setChecked(on);
            card.setStrokeColor(ContextCompat.getColor(this, on ? R.color.finger_thumb : android.R.color.transparent));
        }
    }

    /** Only a starting point. All the hair is for everybody. */
    private Look firstLook(String id) {
        Look l = new Look(LsmApp.from(this).settings().look());
        l.wear(Look.Slot.BODY, id);
        l.wear(Look.Slot.HAIR, id.equals("hombre") ? "corto" : "largo");
        return l;
    }

    private void choices(String[] names, int selected) {
        for (int i = 0; i < names.length; i++) {
            MaterialRadioButton b = new MaterialRadioButton(this);
            b.setId(i + 1);
            b.setText(names[i]);
            b.setTextAppearance(R.style.Type_BodyLarge);
            b.setMinHeight(getResources().getDimensionPixelSize(R.dimen.touch));
            b.setChecked(i == selected);
            ui.choices.addView(b, new android.widget.RadioGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        ui.choices.setOnCheckedChangeListener((g, id) -> {
            if (step == HAND) {
                left = id == 2;
            } else {
                goal = id - 1;
            }
        });
    }

    private void finishOnboarding() {
        LsmApp app = LsmApp.from(this);
        app.settings().setLeftHanded(left);
        app.settings().setLook(firstLook(person));
        app.progress().setDailyGoal(getResources().getIntArray(R.array.goal_values)[goal]);
        app.settings().setOnboardingDone();
        startActivities(new Intent[]{new Intent(this, MainActivity.class),
                LessonActivity.lesson(this, app.catalog().units().get(0).id, 0)});
        finish();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_STEP, step);
        out.putBoolean(STATE_LEFT, left);
        out.putInt(STATE_GOAL, goal);
        out.putString(STATE_PERSON, person);
    }
}
