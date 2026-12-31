package com.phoneagent.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashMap;
import java.util.Map;

/** Keeps today's use of the free services across restarts. */
final class Quota {
    private Quota() {}

    static Limits book = new Limits(new HashMap<>());

    static void init(Context c) {
        SharedPreferences p = c.getSharedPreferences("quota", Context.MODE_PRIVATE);
        Map<String, Long> m = new HashMap<>();
        p.getAll().forEach((k, v) -> { if (v instanceof Long) m.put(k, (Long) v); });
        book = new Limits(m);
        book.changed = () -> {
            SharedPreferences.Editor e = p.edit().clear();
            m.forEach(e::putLong);
            e.apply();
        };
    }
}
