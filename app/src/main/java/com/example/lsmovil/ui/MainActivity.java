package com.example.lsmovil.ui;

import android.content.Intent;
import android.os.Bundle;

import com.example.lsmovil.ui.rewards.Rewards;
import com.google.android.material.badge.BadgeDrawable;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.databinding.ActivityMainBinding;
import com.example.lsmovil.ui.explore.ExploreFragment;
import com.example.lsmovil.ui.home.HomeFragment;
import com.example.lsmovil.ui.onboarding.OnboardingActivity;
import com.example.lsmovil.ui.profile.ProfileFragment;
import com.example.lsmovil.ui.spell.SpellFragment;
import com.example.lsmovil.ui.together.TogetherFragment;

/** Hosts the five main sections. */
public class MainActivity extends AppCompatActivity {
    private ActivityMainBinding ui;
    private OnBackPressedCallback backToPath;

    @Override
    protected void onCreate(Bundle state) {
        SplashScreen.installSplashScreen(this);
        EdgeToEdge.enable(this);
        super.onCreate(state);
        if (!LsmApp.from(this).settings().onboardingDone()) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }
        ui = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        backToPath = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                ui.nav.setSelectedItemId(R.id.nav_path);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backToPath);
        ui.nav.setOnItemSelectedListener(item -> {
            open(item.getItemId());
            return true;
        });
        ui.nav.setOnItemReselectedListener(item -> {
        });
        if (state == null) {
            open(R.id.nav_path);
        }
    }

    @Override
    protected void onRestoreInstanceState(Bundle state) {
        super.onRestoreInstanceState(state);
        if (ui != null) {
            backToPath.setEnabled(ui.nav.getSelectedItemId() != R.id.nav_path);
        }
    }

    public void showExplore() {
        ui.nav.setSelectedItemId(R.id.nav_explore);
    }

    public void showSpell() {
        ui.nav.setSelectedItemId(R.id.nav_spell);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ui != null) {
            // A quiet dot when something new waits in the wardrobe.
            BadgeDrawable dot = ui.nav.getOrCreateBadge(R.id.nav_profile);
            dot.setContentDescriptionNumberless(getString(R.string.reward_new));
            dot.setVisible(!Rewards.fresh(this).isEmpty());
        }
    }

    /** Detached sections keep their state but release their views, and with them the camera. */
    private void open(int id) {
        FragmentManager fm = getSupportFragmentManager();
        String tag = name(id);
        Fragment next = fm.findFragmentByTag(tag);
        FragmentTransaction t = fm.beginTransaction().setReorderingAllowed(true);
        for (Fragment f : fm.getFragments()) {
            if (f != next && !f.isDetached()) {
                t.detach(f);
            }
        }
        if (next == null) {
            t.add(R.id.content, create(id), tag);
        } else {
            t.attach(next);
        }
        t.commitNow();
        backToPath.setEnabled(id != R.id.nav_path);
    }

    private static String name(int id) {
        return id == R.id.nav_path ? "path" : id == R.id.nav_explore ? "explore"
                : id == R.id.nav_spell ? "spell" : id == R.id.nav_together ? "together" : "profile";
    }

    private static Fragment create(int id) {
        return id == R.id.nav_path ? new HomeFragment() : id == R.id.nav_explore ? new ExploreFragment()
                : id == R.id.nav_spell ? new SpellFragment()
                : id == R.id.nav_together ? new TogetherFragment() : new ProfileFragment();
    }

    @Override
    protected void onStop() {
        super.onStop();
        LsmApp.from(this).backup().syncQuietly();
    }
}
