package com.example.lsmovil.domain;

import java.util.HashSet;
import java.util.Set;
import java.util.SortedMap;

/**
 * Days in a row with practice. A grace day covers a missed day automatically, so a busy
 * day never erases weeks of work. Derived only from activity: nothing to buy or to sync.
 */
public final class Streak {
    public static final int MAX_GRACE = 2;
    private static final int DAYS_PER_GRACE = 5;

    public final int days;
    public final int graceLeft;
    public final Set<Long> graceDays;
    public final boolean practicedToday;

    private Streak(int days, int graceLeft, Set<Long> graceDays, boolean practicedToday) {
        this.days = days;
        this.graceLeft = graceLeft;
        this.graceDays = graceDays;
        this.practicedToday = practicedToday;
    }

    public static Streak of(SortedMap<Long, Integer> activity, long today) {
        int days = 0;
        int grace = 1;
        int practiced = 0;
        Set<Long> used = new HashSet<>();
        long start = Long.MAX_VALUE;
        for (Long d : activity.keySet()) {
            if (activity.get(d) > 0) {
                start = d;
                break;
            }
        }
        // Older history cannot change today's result beyond a few years.
        start = Math.max(start, today - 3660);
        for (long d = start; d <= today; d++) {
            Integer n = activity.get(d);
            if (n != null && n > 0) {
                days++;
                practiced++;
                if (practiced % DAYS_PER_GRACE == 0) {
                    grace = Math.min(MAX_GRACE, grace + 1);
                }
            } else if (d < today) {
                if (days > 0 && grace > 0) {
                    grace--;
                    used.add(d);
                } else {
                    days = 0;
                    practiced = 0;
                    grace = Math.max(grace, 1);
                }
            }
        }
        Integer t = activity.get(today);
        return new Streak(days, grace, used, t != null && t > 0);
    }
}
