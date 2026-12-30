package com.phoneagent.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * A task that worked, saved as steps with blanks: "Send {file} to {choice} in whatsapp". The same steps then run with other values, without
 * asking the AI at every screen. Values that did not come from the user's own words are never saved, only their blank. No Android imports.
 */
final class Sequence {
    private Sequence() {}

    static final int MAX_STEPS = 25;
    /** Names of ordinary buttons. They may also occur in a request, but are not something that changes. */
    private static final Set<String> COMMON = Set.of("send", "share", "open", "search", "call", "play", "set", "save", "add", "new", "message", "messages", "file", "files", "photo", "photos",
        "group", "groups", "chat", "chats", "document", "video", "attach", "next", "done", "ok", "back", "menu", "more", "home", "all", "create", "edit", "delete", "start", "stop", "settings");

    /** "trace" holds the steps with their real values. Returns {template, slots, steps}, or null when they cannot be repeated. */
    static JSONObject make(String request, JSONArray trace) throws JSONException {
        int from = -1;
        // Whatever happened before the app was last opened was only searching around.
        for (int i = 0; i < trace.length(); i++) if (opens(trace.getJSONObject(i))) from = i;
        if (from < 0 || trace.length() - from < 2 || trace.length() - from > MAX_STEPS) return null;
        Map<String, String> names = new LinkedHashMap<>();
        JSONArray steps = new JSONArray(), slots = new JSONArray();
        String template = clean(request);
        for (int i = from; i < trace.length(); i++) {
            JSONObject t = trace.getJSONObject(i), s = new JSONObject().put("tool", t.getString("tool"));
            String tool = t.getString("tool"), value = null, kind = null;
            switch (tool) {
                case "open_app": s.put("name", t.getString("name")); break;
                case "press": s.put("name", t.getString("name")); break;
                case "open_file":
                    s.put("share", t.optString("share"));
                    value = t.getString("value");
                    value = value.substring(value.lastIndexOf('/') + 1);
                    kind = "file";
                    break;
                case "type_text":
                    s.put("label", stable(t.optString("label")));
                    value = t.getString("value");
                    kind = "text";
                    break;
                case "tap": case "long_press":
                    String label = t.optString("label");
                    if (label.isEmpty() || t.optBoolean("switch")) return null;
                    s.put("risky", t.optBoolean("risky"));
                    value = t.optBoolean("risky") ? null : spoken(text(label), request, names.keySet());
                    if (value == null) s.put("label", label); else s.put("id", id(label));
                    kind = "choice";
                    break;
                default: return null;
            }
            if (value != null) {
                String key = value.toLowerCase(Locale.ROOT).trim(), name = names.get(key);
                if (name == null) {
                    name = kind;
                    for (int n = 2; names.containsValue(name); n++) name = kind + n;
                    names.put(key, name);
                    String now = replace(template, value, name);
                    slots.put(new JSONObject().put("name", name).put("asked", !now.equals(template)));
                    template = now;
                }
                s.put("slot", name);
            }
            steps.put(s);
        }
        return new JSONObject().put("template", template).put("slots", slots).put("steps", steps);
    }

    private static boolean opens(JSONObject s) { return s.optString("tool").equals("open_app") || s.optString("tool").equals("open_file"); }
    private static String clean(String s) { return s.replace('{', '(').replace('}', ')').replaceAll("\\s+", " ").trim(); }

    /** A label is the words of a control and then its "#id". */
    static String text(String label) { return label.replaceFirst("(^|\\s)#\\S+$", "").trim(); }
    static String id(String label) { Matcher m = Pattern.compile("(?:^|\\s)(#\\S+)$").matcher(label); return m.find() ? m.group(1) : ""; }

    /** What the field already held is not its name. */
    private static String stable(String label) { return id(label); }

    private static Pattern word(String s) { return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(s) + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE); }

    private static String replace(String template, String value, String name) {
        String v = clean(value);
        return v.isEmpty() ? template : word(v).matcher(template).replaceFirst(Matcher.quoteReplacement("{" + name + "}"));
    }

    /** The longest beginning of a control's text that the user said, or that was a value before. Null for an ordinary button. */
    private static String spoken(String text, String request, Set<String> before) {
        String[] w = text.split("\\s+");
        for (int n = Math.min(8, w.length); n > 0; n--) {
            String s = String.join(" ", java.util.Arrays.copyOf(w, n)).replaceAll("[\\p{P}&&[^)]]+$", "");
            if (s.length() < 2 || COMMON.contains(s.toLowerCase(Locale.ROOT))) continue;
            if (before.contains(s.toLowerCase(Locale.ROOT)) || word(s).matcher(clean(request)).find()) return s;
        }
        return null;
    }

    /** The values when a request has exactly the saved wording, else null. Longer or combined requests are left to the AI. */
    static Map<String, String> match(JSONObject seq, String request) throws JSONException {
        JSONArray slots = seq.getJSONArray("slots");
        for (int i = 0; i < slots.length(); i++) if (!slots.getJSONObject(i).getBoolean("asked")) return null;
        String t = seq.getString("template");
        StringBuilder p = new StringBuilder();
        List<String> names = new ArrayList<>();
        int at = 0, fixed = 0;
        for (Matcher m = Pattern.compile("\\{(\\w+)\\}").matcher(t); ; ) {
            boolean more = m.find();
            String lit = t.substring(at, more ? m.start() : t.length());
            for (String w : lit.trim().split("\\s+")) if (!w.isEmpty()) fixed++;
            p.append(Pattern.quote(lit));
            if (!more) break;
            p.append("(.{1,80}?)");
            names.add(m.group(1));
            at = m.end();
        }
        if (fixed < 2) return null;
        Matcher m = Pattern.compile(p + "[.!?]?", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean(request));
        if (!m.matches()) return null;
        Map<String, String> v = new HashMap<>();
        for (int i = 0; i < names.size(); i++) {
            String x = m.group(i + 1).trim();
            if (x.isEmpty() || x.matches("(?i).*(,|;|\\b(and|then|aur|phir|this|that|it|these|last|latest|newest)\\b).*")) return null;
            v.put(names.get(i), x);
        }
        return v;
    }

    /** The steps with their values. Fails when one is missing. */
    static JSONArray bind(JSONObject seq, Map<String, String> values) throws JSONException {
        JSONArray out = new JSONArray(), steps = seq.getJSONArray("steps");
        for (int i = 0; i < steps.length(); i++) {
            JSONObject s = new JSONObject(steps.getJSONObject(i).toString());
            if (s.has("slot")) {
                String v = values.get(s.getString("slot"));
                if (v == null || v.trim().isEmpty()) throw new IllegalArgumentException("value for \"" + s.getString("slot") + "\" is missing");
                s.put("value", v.trim());
            }
            out.put(s);
        }
        return out;
    }

    /** Which control a step means: the only one that fits, or -1. Never a guess between two. */
    static int find(JSONObject step, List<String> labels) {
        String want = step.optString("label"), value = step.optString("value"), id = step.optString("id");
        boolean typing = step.optString("tool").equals("type_text"), exact = !typing && !step.has("slot");
        int hit = -1, full = -1, fulls = 0, hits = 0;
        for (int i = 0; i < labels.size(); i++) {
            String l = labels.get(i);
            if (exact) { if (l.equals(want)) { hit = i; hits++; } continue; }
            if (typing) { if (!want.isEmpty() && id(l).equals(want)) { hit = i; hits++; } continue; }
            if (!id.isEmpty() && !id(l).equals(id)) continue;
            String t = text(l);
            if (t.equalsIgnoreCase(value)) { full = i; fulls++; }
            Matcher m = word(value).matcher(t);
            if (m.find() && m.start() == 0) { hit = i; hits++; }
        }
        return fulls == 1 ? full : hits == 1 && fulls == 0 ? hit : -1;
    }

    /** One line for the AI. */
    static String describe(JSONObject seq) throws JSONException {
        StringBuilder b = new StringBuilder("\"" + seq.getString("template") + "\": ");
        JSONArray steps = seq.getJSONArray("steps");
        for (int i = 0; i < steps.length(); i++) {
            JSONObject s = steps.getJSONObject(i);
            String what = s.has("slot") ? "{" + s.getString("slot") + "}" + (s.optString("share").isEmpty() ? "" : " with " + s.getString("share")) : s.optString("name", text(s.optString("label")));
            b.append(i == 0 ? "" : " > ").append(s.getString("tool")).append(' ').append(what.length() > 40 ? what.substring(0, 40) : what);
        }
        return b.toString();
    }
}
