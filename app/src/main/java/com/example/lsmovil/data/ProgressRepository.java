package com.example.lsmovil.data;

import android.content.SharedPreferences;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.domain.Achievements;
import com.example.lsmovil.domain.Challenge;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.ProgressMerge;
import com.example.lsmovil.domain.Skill;

import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Single source of truth for progress. Lives on the phone; call it from the main thread. */
public final class ProgressRepository {
    private static final String KEY = "progress";
    private static final String KEY_OWNER = "owner";
    private static final String KEY_DAMAGED = "progress_unreadable";

    private final SharedPreferences prefs;
    private final Catalog catalog;
    private final MutableLiveData<LearnerState> live = new MutableLiveData<>();
    private LearnerState state;
    /** Goals of the day that were finished and not announced yet. */
    private final List<Challenge> finished = new ArrayList<>();

    public ProgressRepository(SharedPreferences prefs, Catalog catalog) {
        this.prefs = prefs;
        this.catalog = catalog;
        state = load();
        live.setValue(state);
    }

    private LearnerState load() {
        String text = prefs.getString(KEY, null);
        if (text == null) {
            return new LearnerState();
        }
        try {
            return ProgressJson.read(text);
        } catch (JSONException e) {
            // Keep the original so that it can be recovered, and let the learner go on.
            Log.e("Progress", "Saved progress could not be read", e);
            prefs.edit().putString(KEY_DAMAGED, text).apply();
            return new LearnerState();
        }
    }

    public LiveData<LearnerState> observe() {
        return live;
    }

    public LearnerState get() {
        return state;
    }

    /** @return ids of the achievements reached with this answer */
    public List<String> record(String sign, Skill skill, boolean correct) {
        long today = Days.today();
        boolean known = state.knows(sign);
        state.record(sign, skill, correct, today);
        if (skill == Skill.RECOGNIZE && !known && state.knows(sign)) {
            tick(Challenge.Event.MET, 1, today);
        }
        if (correct) {
            tick(skill == Skill.PRODUCE ? Challenge.Event.MADE : Challenge.Event.RIGHT, 1, today);
        }
        return finish(today);
    }

    /** A fingerspelled word read correctly: practice, but not of a single sign. */
    public List<String> recordReading() {
        long today = Days.today();
        state.addActivity(today, 1);
        tick(Challenge.Event.READ, 1, today);
        tick(Challenge.Event.RIGHT, 1, today);
        return finish(today);
    }

    public List<String> recordSpelled(String word) {
        long today = Days.today();
        state.addSpelled(word, 1);
        tick(Challenge.Event.SPELLED, 1, today);
        tick(Challenge.Event.MADE, Catalog.spell(word).size(), today);
        for (String letter : Catalog.spell(word)) {
            state.record(letter, Skill.PRODUCE, true, today);
        }
        return finish(today);
    }

    /** Right answers of the quick game. They are practice, but too close together to plan reviews. */
    public List<String> recordFlash(int right) {
        long today = Days.today();
        state.addActivity(today, right);
        tick(Challenge.Event.FLASH, right, today);
        tick(Challenge.Event.RIGHT, right, today);
        return finish(today);
    }

    /** Something that counts only for the goals of the day. */
    public List<String> happened(Challenge.Event event) {
        long today = Days.today();
        tick(event, 1, today);
        return finish(today);
    }

    private void tick(Challenge.Event event, int n, long today) {
        finished.addAll(Challenge.count(state, event, n, today));
    }

    /** Goals finished since the last call, to celebrate each one once. */
    public List<Challenge> takeFinished() {
        List<Challenge> out = new ArrayList<>(finished);
        finished.clear();
        return out;
    }

    private List<String> finish(long today) {
        List<String> unlocked = Achievements.unlockNew(catalog, state, today);
        save();
        return unlocked;
    }

    public void setDailyGoal(int goal) {
        state.dailyGoal = goal;
        save();
    }

    /** Joins progress from the online backup and returns the result. */
    public LearnerState merge(LearnerState other) {
        state = ProgressMerge.merge(state, other);
        persist();
        return state;
    }

    /**
     * Two people can share a phone. When another account signs in, the previous progress is put
     * away under its owner instead of being mixed. Progress made without an account is adopted.
     */
    public void useOwner(String uid) {
        String owner = prefs.getString(KEY_OWNER, null);
        if (uid.equals(owner)) {
            return;
        }
        SharedPreferences.Editor edit = prefs.edit().putString(KEY_OWNER, uid);
        if (owner != null) {
            edit.putString(KEY + "_" + owner, ProgressJson.write(state));
            String saved = prefs.getString(KEY + "_" + uid, null);
            edit.remove(KEY + "_" + uid);
            edit.apply();
            LearnerState mine = new LearnerState();
            if (saved != null) {
                try {
                    mine = ProgressJson.read(saved);
                } catch (JSONException e) {
                    Log.e("Progress", "Stored progress could not be read", e);
                }
            }
            state = mine;
            persist();
        } else {
            edit.apply();
        }
    }

    /** After the account is deleted, the progress on this phone belongs to nobody. */
    public void forgetOwner() {
        prefs.edit().remove(KEY_OWNER).apply();
    }

    public void reset() {
        state = new LearnerState();
        save();
    }

    private void save() {
        state.updatedAt = System.currentTimeMillis();
        persist();
    }

    private void persist() {
        prefs.edit().putString(KEY, ProgressJson.write(state)).apply();
        live.setValue(state);
    }
}
