package com.phoneagent.app;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** Works out when a scheduled task is due next. No Android imports, so it runs in plain JVM tests. */
final class Times {
    private Times() {}

    static final String ONCE = "once", DAILY = "daily", WEEKDAYS = "weekdays", WEEKLY = "weekly";

    /** Reads "7:30", "07:30" or "19:30". */
    static LocalTime parse(String s) {
        String[] p = s.trim().split(":");
        if (p.length != 2 || !p[0].matches("\\d{1,2}") || !p[1].matches("\\d{2}")) throw new IllegalArgumentException("time must look like 07:30");
        int h = Integer.parseInt(p[0]), m = Integer.parseInt(p[1]);
        if (h > 23 || m > 59) throw new IllegalArgumentException("time must be between 00:00 and 23:59");
        return LocalTime.of(h, m);
    }

    static String repeat(String s) {
        String r = s == null || s.isEmpty() ? ONCE : s;
        if (!r.equals(ONCE) && !r.equals(DAILY) && !r.equals(WEEKDAYS) && !r.equals(WEEKLY)) throw new IllegalArgumentException("repeat must be once, daily, weekdays or weekly");
        return r;
    }

    /** The next time strictly after "now". "day" is used by weekly tasks. */
    static LocalDateTime next(LocalDateTime now, LocalTime at, String repeat, DayOfWeek day) {
        LocalDateTime t = now.toLocalDate().atTime(at);
        while (!t.isAfter(now) || repeat.equals(WEEKDAYS) && t.getDayOfWeek().getValue() > 5 || repeat.equals(WEEKLY) && t.getDayOfWeek() != day)
            t = t.plusDays(1);
        return t;
    }
}
