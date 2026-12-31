package com.example.lsmovil.data;

import java.util.TimeZone;

/** Local calendar days as numbers. java.time needs API 26 and the app supports 24. */
public final class Days {
    private static final long DAY = 86_400_000L;

    private Days() {
    }

    public static long today() {
        return of(System.currentTimeMillis(), TimeZone.getDefault());
    }

    static long of(long millis, TimeZone zone) {
        return Math.floorDiv(millis + zone.getOffset(millis), DAY);
    }

    /** 0 = Monday .. 6 = Sunday. */
    public static int weekday(long day) {
        return (int) Math.floorMod(day + 3, 7L);
    }
}
