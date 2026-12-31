package com.phoneagent.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** What was done without asking, so the user can look it up. Stays on the phone. */
final class Deeds {
    private Deeds() {}

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("deeds", Context.MODE_PRIVATE); }

    static synchronized JSONArray all(Context c) {
        try { return new JSONArray(prefs(c).getString("items", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    static synchronized void add(Context c, String kind, String line) {
        try {
            JSONArray a = all(c).put(new JSONObject().put("t", System.currentTimeMillis()).put("k", kind).put("s", line));
            while (a.length() > 200) a.remove(0);
            prefs(c).edit().putString("items", a.toString()).apply();
        } catch (JSONException e) { /* The list is only information. */ }
    }

    /** Messages and calls since midnight. */
    static int contacts(Context c) {
        long midnight = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        JSONArray a = all(c);
        int n = 0;
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optLong("t") >= midnight && a.optJSONObject(i).optString("k").equals("contact")) n++;
        return n;
    }

    static void clear(Context c) { prefs(c).edit().clear().apply(); }
}
