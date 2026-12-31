package com.phoneagent.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** What the app has learned: how tasks were done, what the user prefers, and which apps it may use. Kept on the phone. */
final class Memory {
    private static final int MAX_TASKS = 60, MAX_NOTES = 40;
    private final SharedPreferences prefs;

    Memory(Context c) { prefs = c.getSharedPreferences("memory", Context.MODE_PRIVATE); }

    // ---- Learned tasks: {task, fails, steps: [{tool, name, label, nav}]} ----

    private JSONArray tasks() {
        try { return new JSONArray(prefs.getString("tasks", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    private void saveTasks(JSONArray a) { prefs.edit().putString("tasks", a.toString()).apply(); }

    /** Saves how a request was completed, replacing an older way of doing the same thing. */
    synchronized void learn(String task, JSONArray steps) throws JSONException {
        if (steps.length() == 0 || steps.length() > 25) return;
        JSONObject seq = Sequence.make(task, steps), entry = new JSONObject().put("task", task).put("fails", 0);
        if (seq != null) entry.put("seq", seq);
        // Typed text and file paths stay out of the saved steps.
        JSONArray plain = new JSONArray(steps.toString());
        for (int i = 0; i < plain.length(); i++) plain.getJSONObject(i).remove("value");
        JSONArray old = tasks(), now = new JSONArray().put(entry.put("steps", plain));
        for (int i = 0; i < old.length() && now.length() < MAX_TASKS; i++) {
            JSONObject o = old.getJSONObject(i), q = o.optJSONObject("seq");
            if (Recall.same(o.getString("task"), task) || seq != null && q != null && q.getString("template").equalsIgnoreCase(seq.getString("template"))) continue;
            now.put(o);
        }
        saveTasks(now);
    }

    /** The same request done before, or null. */
    synchronized JSONObject same(String task) throws JSONException {
        JSONArray a = tasks();
        for (int i = 0; i < a.length(); i++) if (Recall.same(a.getJSONObject(i).getString("task"), task)) return a.getJSONObject(i);
        return null;
    }

    /** Counts a remembered way that no longer works, and forgets it the second time. */
    synchronized void failed(String task) throws JSONException {
        JSONArray a = tasks(), now = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject t = a.getJSONObject(i);
            if (Recall.same(t.getString("task"), task)) {
                t.put("fails", t.optInt("fails") + 1);
                if (t.getInt("fails") >= 2) continue;
            }
            now.put(t);
        }
        saveTasks(now);
    }

    /** Up to two similar tasks as hints for the AI, or an empty string. */
    synchronized String hints(String task) throws JSONException {
        JSONArray a = tasks();
        JSONObject[] best = new JSONObject[2];
        double[] score = {0.5, 0.5};
        for (int i = 0; i < a.length(); i++) {
            JSONObject t = a.getJSONObject(i);
            double s = Recall.similar(t.getString("task"), task);
            if (s >= score[0]) { best[1] = best[0]; score[1] = score[0]; best[0] = t; score[0] = s; }
            else if (s >= score[1]) { best[1] = t; score[1] = s; }
        }
        StringBuilder b = new StringBuilder();
        for (JSONObject t : best) if (t != null) b.append("- \"").append(t.getString("task")).append("\": ").append(describe(t.getJSONArray("steps"))).append('\n');
        return b.length() == 0 ? "" : "How similar tasks were done before on this phone (a guide only; the screen and the new request come first):\n" + b + "\n";
    }

    /** Tasks that can be repeated with other values, newest first. */
    synchronized List<JSONObject> sequences() throws JSONException {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = tasks();
        for (int i = 0; i < a.length() && out.size() < 12; i++) if (a.getJSONObject(i).has("seq")) out.add(a.getJSONObject(i));
        return out;
    }

    synchronized JSONArray learned() { return tasks(); }

    synchronized void forgetTask(String task) throws JSONException {
        JSONArray a = tasks(), now = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).getString("task").equals(task)) now.put(a.get(i));
        saveTasks(now);
    }

    synchronized void renameTask(String task, String name) throws JSONException {
        JSONArray a = tasks();
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getString("task").equals(task)) a.getJSONObject(i).put("task", name);
        saveTasks(a);
    }

    static String describe(JSONArray steps) throws JSONException {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < steps.length(); i++) {
            JSONObject s = steps.getJSONObject(i);
            b.append(i == 0 ? "" : " > ").append(s.getString("tool")).append(s.optString("name").isEmpty() ? "" : " \"" + s.optString("name") + "\"");
        }
        return b.toString();
    }

    synchronized void clearTasks() { prefs.edit().remove("tasks").apply(); }

    // ---- Preferences, one per line ----

    synchronized String notes() { return prefs.getString("notes", ""); }

    synchronized void setNotes(String s) { prefs.edit().putString("notes", s.trim()).apply(); }

    synchronized void addNote(String note) {
        List<String> all = new ArrayList<>();
        for (String n : notes().split("\n")) if (!n.trim().isEmpty() && !Recall.same(n, note)) all.add(n.trim());
        all.add(note.replaceAll("\\s+", " ").trim());
        while (all.size() > MAX_NOTES) all.remove(0);
        setNotes(String.join("\n", all));
    }

    /** Removes the preference closest to the description. Returns it, or null. */
    synchronized String removeNote(String about) {
        List<String> all = new ArrayList<>(List.of(notes().split("\n")));
        String best = null;
        double score = 0.3;
        for (String n : all) if (Recall.similar(n, about) >= score) { best = n; score = Recall.similar(n, about); }
        if (best != null) { all.remove(best); setNotes(String.join("\n", all)); }
        return best;
    }

    // ---- Apps ----

    Set<String> neverOpen() { return new HashSet<>(prefs.getStringSet("never", Set.of())); }
    Set<String> alwaysAllowed() { return new HashSet<>(prefs.getStringSet("always", Set.of())); }

    void setNeverOpen(Set<String> s) {
        Set<String> a = alwaysAllowed();
        a.removeAll(s);
        prefs.edit().putStringSet("never", new HashSet<>(s)).putStringSet("always", a).apply();
    }

    void allowAlways(String pkg) {
        Set<String> a = alwaysAllowed();
        a.add(pkg);
        prefs.edit().putStringSet("always", a).apply();
    }

    void setAllowed(Set<String> s) { prefs.edit().putStringSet("always", new HashSet<>(s)).apply(); }

    // ---- Recorded UI screen transitions ----

    synchronized ScreenGraph screenGraph() {
        return ScreenGraph.deserialize(prefs.getString("screen_graph", ""));
    }

    synchronized void saveScreenGraph(ScreenGraph g) {
        prefs.edit().putString("screen_graph", g.serialize()).apply();
    }
}
