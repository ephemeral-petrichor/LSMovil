package com.example.lsmovil.data;

import com.example.lsmovil.domain.Challenge;
import com.example.lsmovil.domain.Leitner;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.Skill;
import com.example.lsmovil.domain.SkillState;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;

/** Saves and restores the learner's progress. The same text is used for the online backup. */
public final class ProgressJson {
    private static final int VERSION = 1;

    private ProgressJson() {
    }

    public static String write(LearnerState s) {
        try {
            JSONObject o = new JSONObject();
            o.put("version", VERSION);
            o.put("updatedAt", s.updatedAt);
            o.put("dailyGoal", s.dailyGoal);
            o.put("recognize", skills(s, Skill.RECOGNIZE));
            o.put("produce", skills(s, Skill.PRODUCE));
            JSONObject activity = new JSONObject();
            for (Map.Entry<Long, Integer> e : s.activity().entrySet()) {
                activity.put(String.valueOf(e.getKey()), e.getValue());
            }
            o.put("activity", activity);
            JSONObject achievements = new JSONObject();
            for (Map.Entry<String, Long> e : s.achievements().entrySet()) {
                achievements.put(e.getKey(), e.getValue());
            }
            o.put("achievements", achievements);
            JSONObject spelled = new JSONObject();
            for (Map.Entry<String, Integer> e : s.spelled().entrySet()) {
                spelled.put(e.getKey(), e.getValue());
            }
            o.put("spelled", spelled);
            JSONObject challenges = new JSONObject();
            for (Map.Entry<Long, Integer> e : s.challenges().entrySet()) {
                challenges.put(String.valueOf(e.getKey()), e.getValue());
            }
            o.put("challenges", challenges);
            JSONObject events = new JSONObject();
            for (Challenge.Event e : Challenge.Event.values()) {
                if (s.eventsOn(s.eventsDay(), e) > 0) {
                    events.put(e.name(), s.eventsOn(s.eventsDay(), e));
                }
            }
            o.put("eventsDay", s.eventsDay());
            o.put("events", events);
            return o.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JSONObject skills(LearnerState s, Skill skill) throws JSONException {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, SkillState> e : s.all(skill).entrySet()) {
            SkillState v = e.getValue();
            out.put(e.getKey(), new JSONArray().put(v.box).put(v.dueDay).put(v.lastDay)
                    .put(v.right).put(v.wrong));
        }
        return out;
    }

    public static LearnerState read(String text) throws JSONException {
        JSONObject o = new JSONObject(text);
        if (o.optInt("version", 0) > VERSION) {
            throw new JSONException("Progress was saved by a newer version of the app");
        }
        LearnerState s = new LearnerState();
        s.updatedAt = o.optLong("updatedAt");
        s.dailyGoal = Math.max(1, o.optInt("dailyGoal", LearnerState.DEFAULT_GOAL));
        readSkills(o.optJSONObject("recognize"), s, Skill.RECOGNIZE);
        readSkills(o.optJSONObject("produce"), s, Skill.PRODUCE);
        JSONObject activity = o.optJSONObject("activity");
        if (activity != null) {
            for (Iterator<String> it = activity.keys(); it.hasNext(); ) {
                String k = it.next();
                s.setActivity(day(k), activity.getInt(k));
            }
        }
        JSONObject challenges = o.optJSONObject("challenges");
        if (challenges != null) {
            for (Iterator<String> it = challenges.keys(); it.hasNext(); ) {
                String k = it.next();
                s.setChallenges(day(k), challenges.getInt(k));
            }
        }
        JSONObject events = o.optJSONObject("events");
        if (events != null) {
            for (Challenge.Event e : Challenge.Event.values()) {
                if (events.optInt(e.name()) > 0) {
                    s.addEvent(o.optLong("eventsDay"), e, events.getInt(e.name()));
                }
            }
        }
        JSONObject achievements = o.optJSONObject("achievements");
        if (achievements != null) {
            for (Iterator<String> it = achievements.keys(); it.hasNext(); ) {
                String k = it.next();
                s.unlock(k, achievements.getLong(k));
            }
        }
        JSONObject spelled = o.optJSONObject("spelled");
        if (spelled != null) {
            for (Iterator<String> it = spelled.keys(); it.hasNext(); ) {
                String k = it.next();
                s.addSpelled(k, spelled.getInt(k));
            }
        }
        return s;
    }

    private static long day(String key) throws JSONException {
        try {
            return Long.parseLong(key);
        } catch (NumberFormatException e) {
            throw new JSONException("Bad day " + key);
        }
    }

    private static void readSkills(JSONObject o, LearnerState s, Skill skill) throws JSONException {
        if (o == null) {
            return;
        }
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONArray a = o.getJSONArray(k);
            int box = Math.max(0, Math.min(Leitner.TOP_BOX, a.getInt(0)));
            s.put(k, skill, new SkillState(box, a.getLong(1), a.getLong(2), a.getInt(3), a.getInt(4)));
        }
    }
}
