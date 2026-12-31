package com.example.lsmovil.data;

import android.content.SharedPreferences;

import com.example.lsmovil.domain.Look;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Preferences of this phone. They are not part of the backup. */
public final class Settings {
    private final SharedPreferences prefs;

    public Settings(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    public boolean onboardingDone() {
        return prefs.getBoolean("onboarding_done", false);
    }

    public void setOnboardingDone() {
        prefs.edit().putBoolean("onboarding_done", true).apply();
    }

    public boolean leftHanded() {
        return prefs.getBoolean("left_handed", false);
    }

    public void setLeftHanded(boolean value) {
        prefs.edit().putBoolean("left_handed", value).apply();
    }

    public boolean backCamera() {
        return prefs.getBoolean("back_camera", false);
    }

    public void setBackCamera(boolean value) {
        prefs.edit().putBoolean("back_camera", value).apply();
    }

    /** Whether the learner already found out that signs can be turned. */
    public boolean turnKnown() {
        return prefs.getBoolean("turn_known", false);
    }

    public void setTurnKnown() {
        prefs.edit().putBoolean("turn_known", true).apply();
    }

    /** How the signer looks. */
    public Look look() {
        return Look.decode(prefs.getString("look", null));
    }

    public void setLook(Look look) {
        prefs.edit().putString("look", look.encode()).apply();
    }

    /** The signer in 3D. Phones that cannot show it always get the drawing. */
    public boolean threeD() {
        return prefs.getBoolean("three_d", true);
    }

    public void setThreeD(boolean value) {
        prefs.edit().putBoolean("three_d", value).apply();
    }

    /** Whether every finger has its own color, which helps to tell them apart. */
    public boolean fingerColors() {
        return prefs.getBoolean("finger_colors", true);
    }

    public void setFingerColors(boolean value) {
        prefs.edit().putBoolean("finger_colors", value).apply();
    }

    /** Items of the wardrobe that the learner already saw open. */
    public Set<String> seenItems() {
        return new HashSet<>(prefs.getStringSet("seen_items", Collections.emptySet()));
    }

    public void setSeenItems(Set<String> keys) {
        prefs.edit().putStringSet("seen_items", new HashSet<>(keys)).apply();
    }

    /** Sections that the learner prefers closed. */
    public Set<String> folded() {
        return new HashSet<>(prefs.getStringSet("folded", Collections.emptySet()));
    }

    public void setFolded(String section, boolean folded) {
        Set<String> all = folded();
        if (folded ? all.add(section) : all.remove(section)) {
            prefs.edit().putStringSet("folded", all).apply();
        }
    }

    /** Best result of the quick game against the clock. */
    public int flashBest() {
        return prefs.getInt("flash_best", 0);
    }

    public void setFlashBest(int value) {
        prefs.edit().putInt("flash_best", value).apply();
    }

    public boolean sounds() {
        return prefs.getBoolean("sounds", true);
    }

    public void setSounds(boolean value) {
        prefs.edit().putBoolean("sounds", value).apply();
    }

    public boolean cameraAsked() {
        return prefs.getBoolean("camera_asked", false);
    }

    public void setCameraAsked() {
        prefs.edit().putBoolean("camera_asked", true).apply();
    }
}
