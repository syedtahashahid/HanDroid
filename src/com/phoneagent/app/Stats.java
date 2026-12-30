package com.phoneagent.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Speed and size of recent AI replies. Holds no text. */
final class Stats {
    private static final int MAX = 300;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("stats", Context.MODE_PRIVATE); }

    static JSONArray all(Context c) {
        try { return new JSONArray(prefs(c).getString("calls", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    static synchronized void add(Context c, String model, long ms, int in, int out, boolean exact) {
        try {
            JSONArray a = all(c);
            a.put(new JSONObject().put("m", model.substring(model.indexOf('/') + 1)).put("ms", ms).put("in", in).put("out", out).put("x", exact).put("t", System.currentTimeMillis()));
            while (a.length() > MAX) a.remove(0);
            prefs(c).edit().putString("calls", a.toString()).apply();
        } catch (JSONException e) { /* Statistics are optional. */ }
    }

    /** Model name to {calls, average ms, slowest ms, tokens in, tokens out}. */
    static Map<String, long[]> byModel(Context c) {
        Map<String, long[]> m = new LinkedHashMap<>();
        JSONArray a = all(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            long[] v = m.computeIfAbsent(o.optString("m"), k -> new long[5]);
            v[0]++;
            v[1] += o.optLong("ms");
            v[2] = Math.max(v[2], o.optLong("ms"));
            v[3] += o.optLong("in");
            v[4] += o.optLong("out");
        }
        m.values().forEach(v -> v[1] /= v[0]);
        return m;
    }

    static void clear(Context c) { prefs(c).edit().clear().apply(); }
}
