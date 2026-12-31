package com.example.lsmovil.domain;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/** Everything the app remembers about the learner. */
public final class LearnerState {
    public static final int DEFAULT_GOAL = 15;

    private final Map<String, SkillState> recognize = new TreeMap<>();
    private final Map<String, SkillState> produce = new TreeMap<>();
    /** Right answers per local epoch day. */
    private final TreeMap<Long, Integer> activity = new TreeMap<>();
    /** Achievement id to the day it was reached. */
    private final Map<String, Long> achievements = new TreeMap<>();
    /** Words spelled with the camera, with the number of times. */
    private final Map<String, Integer> spelled = new TreeMap<>();
    /** Finished goals per day, one bit for each. See {@link Challenge}. */
    private final TreeMap<Long, Integer> challenges = new TreeMap<>();
    /** What happened on the last day of practice, to follow the goals of that day. */
    private final Map<Challenge.Event, Integer> events = new EnumMap<>(Challenge.Event.class);
    private long eventsDay;
    public int dailyGoal = DEFAULT_GOAL;
    public long updatedAt;

    public SkillState get(String sign, Skill skill) {
        SkillState s = map(skill).get(sign);
        return s == null ? SkillState.NEW : s;
    }

    public void put(String sign, Skill skill, SkillState s) {
        map(skill).put(sign, s);
    }

    public Map<String, SkillState> all(Skill skill) {
        return Collections.unmodifiableMap(map(skill));
    }

    private Map<String, SkillState> map(Skill skill) {
        return skill == Skill.RECOGNIZE ? recognize : produce;
    }

    public void record(String sign, Skill skill, boolean correct, long today) {
        put(sign, skill, Leitner.answer(get(sign, skill), correct, today));
        // A wrong answer is practice too.
        addActivity(today, 1);
    }

    public void addActivity(long day, int n) {
        activity.put(day, activityOn(day) + n);
    }

    public void setActivity(long day, int n) {
        activity.put(day, n);
    }

    public int activityOn(long day) {
        Integer n = activity.get(day);
        return n == null ? 0 : n;
    }

    public TreeMap<Long, Integer> activity() {
        return new TreeMap<>(activity);
    }

    public Map<String, Long> achievements() {
        return Collections.unmodifiableMap(achievements);
    }

    public void unlock(String id, long day) {
        Long old = achievements.get(id);
        achievements.put(id, old == null ? day : Math.min(old, day));
    }

    public Map<String, Integer> spelled() {
        return Collections.unmodifiableMap(spelled);
    }

    public void addSpelled(String word, int times) {
        Integer n = spelled.get(word);
        spelled.put(word, (n == null ? 0 : n) + times);
    }

    public TreeMap<Long, Integer> challenges() {
        return new TreeMap<>(challenges);
    }

    public int challengesOn(long day) {
        Integer bits = challenges.get(day);
        return bits == null ? 0 : bits;
    }

    public void setChallenges(long day, int bits) {
        challenges.put(day, bits);
    }

    /** Goals finished since the beginning. */
    public int challengesDone() {
        int n = 0;
        for (int bits : challenges.values()) {
            n += Integer.bitCount(bits);
        }
        return n;
    }

    public long eventsDay() {
        return eventsDay;
    }

    public int eventsOn(long day, Challenge.Event e) {
        Integer n = day == eventsDay ? events.get(e) : null;
        return n == null ? 0 : n;
    }

    public void addEvent(long day, Challenge.Event e, int n) {
        if (day != eventsDay) {
            events.clear();
            eventsDay = day;
        }
        events.put(e, eventsOn(day, e) + n);
    }

    /** The learner has met this sign in a lesson. */
    public boolean knows(String sign) {
        return get(sign, Skill.RECOGNIZE).box > 0;
    }

    public int knownCount() {
        int n = 0;
        for (SkillState s : recognize.values()) {
            if (s.box > 0) {
                n++;
            }
        }
        return n;
    }

    public LearnerState copy() {
        LearnerState c = new LearnerState();
        c.recognize.putAll(recognize);
        c.produce.putAll(produce);
        c.activity.putAll(activity);
        c.achievements.putAll(achievements);
        c.spelled.putAll(new HashMap<>(spelled));
        c.challenges.putAll(challenges);
        c.events.putAll(events);
        c.eventsDay = eventsDay;
        c.dailyGoal = dailyGoal;
        c.updatedAt = updatedAt;
        return c;
    }
}
