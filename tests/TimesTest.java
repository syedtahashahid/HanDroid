package com.phoneagent.app;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;

public class TimesTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }
    static LocalDateTime at(String s) { return LocalDateTime.parse(s); }
    public static void main(String[] a) {
        LocalTime eight = Times.parse("8:00");
        LocalDateTime wed = at("2026-12-30T07:00"), fri = at("2027-01-01T09:00");
        ok(Times.next(wed, eight, "once", DayOfWeek.WEDNESDAY).equals(at("2026-12-30T08:00")), "later today");
        ok(Times.next(at("2026-12-30T08:00"), eight, "daily", DayOfWeek.WEDNESDAY).equals(at("2026-12-31T08:00")), "exactly now means tomorrow");
        ok(Times.next(fri, eight, "weekdays", DayOfWeek.FRIDAY).equals(at("2027-01-04T08:00")), "weekdays skip the weekend");
        ok(Times.next(wed.plusHours(3), eight, "weekly", DayOfWeek.WEDNESDAY).equals(at("2027-01-06T08:00")), "weekly keeps its day");
        for (String bad : new String[] {"8", "24:00", "7:5", "ten", "-1:30"}) {
            boolean threw = false;
            try { Times.parse(bad); } catch (IllegalArgumentException e) { threw = true; }
            ok(threw, "bad time refused: " + bad);
        }
        System.exit(failed == 0 ? 0 : 1);
    }
}
