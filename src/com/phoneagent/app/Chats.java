package com.phoneagent.app;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Saved conversations, one small file each. No Android imports, so it runs in JVM tests. */
final class Chats {
    /** One line in the list of chats. */
    static final class Summary {
        String id, title, last;
        long time;
    }

    private final File dir;

    Chats(File dir) {
        this.dir = dir;
        dir.mkdirs();
    }

    static JSONObject create(long now) throws JSONException {
        return new JSONObject().put("id", "c" + now).put("title", "").put("time", now).put("items", new JSONArray());
    }

    private File file(String id) throws IOException {
        if (!id.matches("c\\d+")) throw new IOException("bad chat id");
        return new File(dir, id + ".json");
    }

    /** Writes to a second file first, so a crash never leaves half a chat. */
    synchronized void save(String id, String json) throws IOException {
        File to = file(id), part = new File(dir, id + ".part");
        Files.write(part.toPath(), json.getBytes(StandardCharsets.UTF_8));
        Files.move(part.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** Returns the chat, or null when it is missing or damaged. */
    synchronized JSONObject load(String id) {
        try { return new JSONObject(new String(Files.readAllBytes(file(id).toPath()), StandardCharsets.UTF_8)); }
        catch (IOException | JSONException e) { return null; }
    }

    synchronized void delete(String id) throws IOException { Files.deleteIfExists(file(id).toPath()); }

    /** Chats that contain the words, newest first. An empty search returns all. */
    synchronized List<Summary> list(String search) {
        List<Summary> out = new ArrayList<>();
        File[] files = dir.listFiles((d, n) -> n.endsWith(".json"));
        if (files == null) return out;
        String want = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        for (File f : files) {
            JSONObject c = load(f.getName().replace(".json", ""));
            if (c == null) continue;
            JSONArray items = c.optJSONArray("items");
            if (items == null || items.length() == 0) continue;
            StringBuilder all = new StringBuilder(c.optString("title"));
            String last = "";
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null) continue;
                String t = it.optString(it.optString("t").equals("task") ? "result" : "text");
                all.append('\n').append(t);
                if (!t.isEmpty()) last = t;
            }
            if (!want.isEmpty() && !all.toString().toLowerCase(Locale.ROOT).contains(want)) continue;
            Summary s = new Summary();
            s.id = c.optString("id");
            s.title = title(c);
            s.last = last;
            s.time = c.optLong("time");
            out.add(s);
        }
        out.sort((a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    /** The user's title, or the first thing they asked. */
    static String title(JSONObject chat) {
        String t = chat.optString("title");
        JSONArray items = chat.optJSONArray("items");
        for (int i = 0; t.isEmpty() && items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it != null && it.optString("t").equals("user")) t = it.optString("text");
        }
        t = t.replaceAll("\\s+", " ").trim();
        return t.isEmpty() ? "New chat" : t.length() > 60 ? t.substring(0, 60) + "…" : t;
    }

    /** The latest messages as text, so a new session knows what was said before. */
    static String recap(JSONObject chat, int max) {
        JSONArray items = chat.optJSONArray("items");
        List<String> lines = new ArrayList<>();
        for (int i = items == null ? -1 : items.length() - 1; i >= 0 && lines.size() < max; i--) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            String kind = it.optString("t"), text = it.optString("text");
            if (text.length() > 300) text = text.substring(0, 300) + "…";
            if (kind.equals("user")) lines.add(0, "User: " + text);
            else if (kind.equals("agent")) lines.add(0, "You: " + text);
        }
        return String.join("\n", lines);
    }

    /** Marks work that was cut off by a restart. Returns true if anything changed. */
    static boolean repair(JSONObject chat) throws JSONException {
        boolean changed = false;
        JSONArray items = chat.getJSONArray("items");
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            if (it.optString("t").equals("task") && it.optString("status").equals("running")) {
                it.put("status", "interrupted").put("result", "Interrupted before it finished");
                changed = true;
            }
        }
        return changed;
    }
}
