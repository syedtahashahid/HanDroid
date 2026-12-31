package com.phoneagent.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Lightweight on-device graph of UI transitions: (screen signature, action) -> expected next screen signature.
 * Helps Handroid predict what screen comes next, stop waiting the moment it arrives, and give the AI lookahead hints
 * for safe multi-step batching. No Android or org.json imports so it runs in JVM unit tests.
 */
final class ScreenGraph {
    static final int MAX_EDGES = 200;
    private static final int MAX_HINTS = 6;

    static final class Edge {
        final String fromSig;
        final String action;
        String toSig;
        int hits;
        int fails;
        long avgMs;
        long lastUsed;

        Edge(String fromSig, String action, String toSig, int hits, int fails, long avgMs, long lastUsed) {
            this.fromSig = fromSig;
            this.action = action;
            this.toSig = toSig;
            this.hits = hits;
            this.fails = fails;
            this.avgMs = avgMs;
            this.lastUsed = lastUsed;
        }
    }

    private final Map<String, Edge> edges = new LinkedHashMap<>();

    static String key(String fromSig, String action) {
        return fromSig + "\u0000" + action;
    }

    /** Extracts the trailing "#id" from a control label, or empty string. */
    static String labelId(String label) {
        if (label == null) return "";
        int at = label.lastIndexOf('#');
        if (at < 0) return "";
        if (at > 0 && !Character.isWhitespace(label.charAt(at - 1))) return "";
        String id = label.substring(at);
        return id.indexOf(' ') >= 0 ? "" : id;
    }

    /** Strips a trailing "#id" from a control label. */
    static String labelText(String label) {
        if (label == null) return "";
        String id = labelId(label);
        if (id.isEmpty()) return label.trim();
        return label.substring(0, label.length() - id.length()).trim();
    }

    /**
     * Computes a stable fingerprint for a screen using its package name and structural controls.
     * Ignores pure numbers, timestamps, and long dynamic text so clocks/counters don't break matching.
     */
    static String signature(String pkg, List<String> labels) {
        if (pkg == null || pkg.isEmpty()) return "";
        Set<String> tokens = new TreeSet<>();
        for (String raw : labels) {
            if (raw == null || raw.isEmpty()) continue;
            String id = labelId(raw);
            if (!id.isEmpty()) {
                tokens.add(id.toLowerCase(Locale.ROOT));
                continue;
            }
            String text = labelText(raw).toLowerCase(Locale.ROOT);
            if (text.isEmpty() || text.length() > 28) continue;
            // Ignore clocks, counters, and pure punctuation/digits.
            if (text.matches("^[\\d\\s:.,/%+\\-]+$")) continue;
            if (text.matches(".*\\b\\d{1,2}:\\d{2}\\b.*")) continue;
            tokens.add(text);
        }
        StringBuilder canonical = new StringBuilder(pkg.toLowerCase(Locale.ROOT));
        int count = 0;
        for (String t : tokens) {
            canonical.append('|').append(t);
            if (++count >= 24) break;
        }
        return pkg.toLowerCase(Locale.ROOT) + ":" + fnv1aHex(canonical.toString());
    }

    /** Normalizes an action into a safe, value-free transition key (never stores typed private text). */
    static String actionKey(String tool, String labelOrName) {
        if (tool == null || tool.isEmpty()) return "";
        String t = tool.toLowerCase(Locale.ROOT).trim();
        if (t.equals("type_text")) {
            String id = labelOrName == null ? "" : labelId(labelOrName);
            return id.isEmpty() ? "" : "type " + id;
        }
        if (t.equals("open_app") || t.equals("press")) {
            String n = sanitize(labelOrName, 40);
            return n.isEmpty() ? "" : t + " " + n;
        }
        if (t.equals("tap") || t.equals("long_press")) {
            String id = labelOrName == null ? "" : labelId(labelOrName);
            String txt = labelOrName == null ? "" : sanitize(labelText(labelOrName), 32);
            if (!id.isEmpty() && !txt.isEmpty()) return t + " \"" + txt + "\" " + id;
            if (!id.isEmpty()) return t + " " + id;
            if (!txt.isEmpty()) return t + " \"" + txt + "\"";
        }
        return "";
    }

    synchronized void record(String fromSig, String action, String toSig, long ms) {
        if (fromSig == null || fromSig.isEmpty() || action == null || action.isEmpty() || toSig == null || toSig.isEmpty()) return;
        if (fromSig.equals(toSig)) return;
        String k = key(fromSig, action);
        long now = System.currentTimeMillis();
        long clampedMs = Math.max(20, Math.min(10000, ms));
        Edge e = edges.get(k);
        if (e == null) {
            edges.put(k, new Edge(fromSig, action, toSig, 1, 0, clampedMs, now));
            evictIfNeeded();
            return;
        }
        if (e.toSig.equals(toSig)) {
            e.hits++;
            e.fails = 0;
            e.avgMs = (e.avgMs * Math.min(e.hits - 1, 4) + clampedMs) / Math.min(e.hits, 5);
        } else {
            // Screen flow changed: overwrite with the new target and reset hit counter.
            e.toSig = toSig;
            e.hits = 1;
            e.fails = 0;
            e.avgMs = clampedMs;
        }
        e.lastUsed = now;
    }

    synchronized void failed(String fromSig, String action) {
        if (fromSig == null || action == null) return;
        String k = key(fromSig, action);
        Edge e = edges.get(k);
        if (e == null) return;
        e.fails++;
        if (e.fails >= 2) edges.remove(k);
    }

    synchronized Edge expected(String fromSig, String action) {
        if (fromSig == null || action == null) return null;
        return edges.get(key(fromSig, action));
    }

    synchronized int size() {
        return edges.size();
    }

    /** Short lookahead summary of known outgoing actions from this screen, or empty string. */
    synchronized String hints(String fromSig) {
        if (fromSig == null || fromSig.isEmpty()) return "";
        List<Edge> out = new ArrayList<>();
        for (Edge e : edges.values()) {
            if (e.fromSig.equals(fromSig) && e.fails == 0) out.add(e);
        }
        if (out.isEmpty()) return "";
        Collections.sort(out, (a, b) -> {
            int cmp = Integer.compare(b.hits, a.hits);
            return cmp != 0 ? cmp : Long.compare(b.lastUsed, a.lastUsed);
        });
        StringBuilder b = new StringBuilder("Known transitions from this screen: ");
        int limit = Math.min(MAX_HINTS, out.size());
        for (int i = 0; i < limit; i++) {
            Edge e = out.get(i);
            if (i > 0) b.append("; ");
            b.append(e.action).append(" (").append(e.avgMs).append("ms, ").append(e.hits).append("x)");
        }
        return b.toString();
    }

    synchronized String serialize() {
        StringBuilder b = new StringBuilder();
        for (Edge e : edges.values()) {
            b.append(esc(e.fromSig)).append('\t')
                .append(esc(e.action)).append('\t')
                .append(esc(e.toSig)).append('\t')
                .append(e.hits).append('\t')
                .append(e.fails).append('\t')
                .append(e.avgMs).append('\t')
                .append(e.lastUsed).append('\n');
        }
        return b.toString();
    }

    static ScreenGraph deserialize(String data) {
        ScreenGraph g = new ScreenGraph();
        if (data == null || data.isEmpty()) return g;
        for (String line : data.split("\n")) {
            if (line.isEmpty()) continue;
            String[] p = line.split("\t", -1);
            if (p.length != 7) continue;
            try {
                String from = unesc(p[0]), act = unesc(p[1]), to = unesc(p[2]);
                int hits = Integer.parseInt(p[3]), fails = Integer.parseInt(p[4]);
                long avg = Long.parseLong(p[5]), used = Long.parseLong(p[6]);
                if (!from.isEmpty() && !act.isEmpty() && !to.isEmpty()) {
                    g.edges.put(key(from, act), new Edge(from, act, to, hits, fails, avg, used));
                }
            } catch (NumberFormatException ignored) { /* Skip malformed lines. */ }
        }
        return g;
    }

    private void evictIfNeeded() {
        while (edges.size() > MAX_EDGES) {
            String oldestKey = null;
            long oldest = Long.MAX_VALUE;
            for (Map.Entry<String, Edge> en : edges.entrySet()) {
                if (en.getValue().lastUsed < oldest) {
                    oldest = en.getValue().lastUsed;
                    oldestKey = en.getKey();
                }
            }
            if (oldestKey == null) break;
            edges.remove(oldestKey);
        }
    }

    private static String sanitize(String s, int max) {
        if (s == null) return "";
        String clean = s.replaceAll("[\\s\"\\t\\r\\n]+", " ").trim();
        return clean.length() > max ? clean.substring(0, max) : clean;
    }

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n");
    }

    private static String unesc(String s) {
        return s.replace("\\n", "\n").replace("\\t", "\t").replace("\\\\", "\\");
    }

    private static String fnv1aHex(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 0x100000001b3L;
        }
        return Long.toHexString(h);
    }
}
