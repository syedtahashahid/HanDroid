package com.phoneagent.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The open conversation. The agent writes to it and the main screen shows it. */
final class Chat {
    private static final StringBuilder LOG = new StringBuilder();
    private static final ExecutorService DISK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Context app;
    private static Chats store;
    private static JSONObject chat, task;
    /** Called on the main thread after every change. */
    static Runnable listener;
    private static final Runnable TELL = () -> { if (listener != null) listener.run(); };

    static synchronized void init(Context c) {
        if (store != null) return;
        app = c.getApplicationContext();
        store = new Chats(new File(app.getFilesDir(), "chats"));
        moveOldHistory();
        chat = store.load(app.getSharedPreferences("chat", 0).getString("open", ""));
        if (chat == null) fresh();
        try { if (Chats.repair(chat)) save(); } catch (JSONException e) { fresh(); }
    }

    static Chats store() { return store; }

    private static void fresh() {
        try { chat = Chats.create(System.currentTimeMillis()); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** Turns the plain history of older versions into one chat. */
    private static void moveOldHistory() {
        try {
            JSONArray old = new JSONArray(app.getSharedPreferences("history", 0).getString("items", "[]"));
            if (old.length() == 0) return;
            JSONObject c = Chats.create(old.getJSONObject(0).optLong("time", 1)).put("title", "Earlier tasks");
            for (int i = old.length() - 1; i >= 0; i--) {
                JSONObject o = old.getJSONObject(i);
                c.getJSONArray("items").put(new JSONObject().put("t", "user").put("text", o.optString("task")).put("time", o.optLong("time")))
                    .put(new JSONObject().put("t", "agent").put("text", o.optString("result")).put("time", o.optLong("time")));
            }
            store.save(c.getString("id"), c.toString());
            app.getSharedPreferences("history", 0).edit().clear().apply();
        } catch (JSONException | IOException e) { Log.w("PhoneAgent", "old history not moved"); }
    }

    private static void save() {
        try {
            chat.put("time", System.currentTimeMillis());
            String id = chat.getString("id"), json = chat.toString();
            app.getSharedPreferences("chat", 0).edit().putString("open", id).apply();
            DISK.execute(() -> { try { store.save(id, json); } catch (IOException e) { Log.w("PhoneAgent", "chat not saved"); } });
        } catch (JSONException e) { Log.w("PhoneAgent", "chat not saved"); }
        changed();
    }

    static void refresh() { changed(); }

    /** What a conversation inside the app is doing now, such as "Listening…". Null when there is none. */
    static volatile String live;
    static void live(String s) { live = s; changed(); }

    private static void changed() {
        MAIN.removeCallbacks(TELL);
        MAIN.postDelayed(TELL, 60);
    }

    /** A copy for drawing, so the agent can keep writing. */
    static synchronized JSONArray items() {
        try { return new JSONArray(chat.getJSONArray("items").toString()); } catch (JSONException e) { return new JSONArray(); }
    }

    static synchronized String id() { return chat.optString("id"); }
    static synchronized String title() { return Chats.title(chat); }
    static synchronized String recap() { return Chats.recap(chat, 12); }

    static synchronized boolean busy() { return task != null; }

    /** False while a task is writing to the open chat. */
    static synchronized boolean open(String id) {
        if (task != null) return false;
        JSONObject c = store.load(id);
        if (c == null) return false;
        chat = c;
        try { Chats.repair(chat); } catch (JSONException e) { return false; }
        app.getSharedPreferences("chat", 0).edit().putString("open", id).apply();
        changed();
        return true;
    }

    static synchronized boolean startNew() {
        if (task != null) return false;
        fresh();
        app.getSharedPreferences("chat", 0).edit().remove("open").apply();
        changed();
        return true;
    }

    static synchronized void rename(String id, String title) {
        try {
            if (id.equals(id())) { chat.put("title", title); save(); return; }
            JSONObject c = store.load(id);
            if (c != null) store.save(id, c.put("title", title).toString());
        } catch (JSONException | IOException e) { Log.w("PhoneAgent", "chat not renamed"); }
    }

    static synchronized boolean delete(String id) {
        if (id.equals(id()) && !startNew()) return false;
        // Runs after any save still waiting, so the file does not come back.
        DISK.execute(() -> { try { store.delete(id); } catch (IOException e) { Log.w("PhoneAgent", "chat not deleted"); } });
        return true;
    }

    /** Runs on the main thread once everything so far is on disk. */
    static void afterSaving(Runnable r) { DISK.execute(() -> MAIN.post(r)); }

    private static JSONObject put(String kind, String text) {
        try {
            JSONObject o = new JSONObject().put("t", kind).put("text", text).put("time", System.currentTimeMillis());
            chat.getJSONArray("items").put(o);
            save();
            return o;
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static synchronized void user(String text) { put("user", text); log("You: " + text); }

    /** What the agent says. Sentences of one reply are joined into one message. */
    static synchronized void agent(String text, boolean join) {
        if (text.isEmpty()) return;
        try {
            JSONArray items = chat.getJSONArray("items");
            JSONObject last = items.length() == 0 ? null : items.getJSONObject(items.length() - 1);
            if (join && last != null && last.optString("t").equals("agent")) { last.put("text", last.getString("text") + " " + text); save(); }
            else put("agent", text);
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** A small message from the app itself, such as a missing key. */
    static synchronized void note(String text) { put("note", text); log(text); }

    static synchronized void taskBegin(String request) {
        task = put("task", "");
        try { task.put("request", request).put("status", "running").put("steps", new JSONArray()).put("start", System.currentTimeMillis()); save(); }
        catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static synchronized void step(String text) {
        log(text);
        if (task == null) return;
        try { task.getJSONArray("steps").put(text); save(); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static synchronized void todo(JSONArray list) {
        if (task == null) return;
        try { task.put("todo", list); save(); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** Files the user can open from the card of the running task. */
    static synchronized void files(java.util.Collection<String> paths) {
        if (task == null || paths.isEmpty()) return;
        try { task.put("files", new JSONArray(paths)); save(); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** "status" is done, stopped, failed or answered. A plain answer needs no card. */
    static synchronized void taskEnd(String status, String result) {
        log("Result: " + result);
        if (task == null) return;
        try {
            task.put("status", status).put("result", result).put("ms", System.currentTimeMillis() - task.getLong("start"));
            if (status.equals("answered") && task.getJSONArray("steps").length() == 0) {
                JSONArray items = chat.getJSONArray("items");
                for (int i = items.length() - 1; i >= 0; i--) if (items.get(i) == task) items.remove(i);
            }
            task = null;
            save();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** Technical details, kept in memory only and shown under Settings. */
    static void log(String line) {
        synchronized (LOG) {
            if (LOG.length() > 40000) LOG.delete(0, 20000);
            LOG.append(String.format(java.util.Locale.ROOT, "%tT ", System.currentTimeMillis())).append(line).append('\n');
        }
    }

    static String logText() { synchronized (LOG) { return LOG.length() == 0 ? "Nothing yet." : LOG.toString(); } }
}
