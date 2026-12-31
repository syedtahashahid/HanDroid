package com.phoneagent.app;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** A line picture that a model planned part by part. No Android imports, so it runs in JVM tests. */
final class Sketch {
    static final String ARTIST = "You draw simple, clear line pictures that anyone recognises at once, like in a colouring book.\n"
        + "Shapes, all numbers are plain integers 0-999, 0,0 is top left:\n"
        + "{\"part\":\"head\",\"ellipse\":[centre x,centre y,half width,half height]}\n"
        + "{\"part\":\"table\",\"box\":[left,top,right,bottom]}\n"
        + "{\"part\":\"left arm\",\"line\":[x,y,x,y,...]} straight lines through the points; repeat the first point to close it\n"
        + "{\"part\":\"hair\",\"curve\":[x,y,x,y,...]} a smooth curve through the points\n"
        + "First decide what the picture must show so that it matches every word of the request, and where each thing goes. Then list the shapes, big things first and details last. "
        + "Use the whole area. Parts that belong together touch at the same coordinates. Reply only with JSON: {\"plan\":[\"one short step per thing\"],\"strokes\":[...]} with 8 to 45 shapes.";

    final List<String> plan = new ArrayList<>(), names = new ArrayList<>();
    /** One touch each, 0-1000 in both directions. */
    final List<float[]> paths = new ArrayList<>();

    /** The model's own words, to ask it for a better one. */
    String source = "";

    /** The touches to draw. Drawing apps round the corners of a quick line, so every straight side is a touch of its own. */
    List<float[]> touches() {
        List<float[]> r = new ArrayList<>();
        for (float[] p : paths) {
            if (p.length < 6 || p.length > 24) { r.add(p); continue; }
            for (int i = 0; i + 3 < p.length; i += 2) if (Math.hypot(p[i + 2] - p[i], p[i + 3] - p[i + 1]) > 3) r.add(new float[] {p[i], p[i + 1], p[i + 2], p[i + 3]});
        }
        return r;
    }

    static Sketch read(String reply) throws JSONException {
        int from = reply.indexOf('{'), to = reply.lastIndexOf('}');
        if (from < 0 || to < from) throw new JSONException("no picture in the answer");
        JSONObject o = new JSONObject(reply.substring(from, to + 1));
        Sketch s = new Sketch();
        JSONArray steps = o.optJSONArray("plan"), all = o.getJSONArray("strokes");
        for (int i = 0; steps != null && i < steps.length() && i < 10; i++) s.plan.add(steps.optString(i));
        for (int i = 0; i < all.length() && s.paths.size() < 60; i++) {
            JSONObject z = all.optJSONObject(i);
            float[] p = z == null ? null : path(z);
            if (p == null) continue;
            s.paths.add(p);
            s.names.add(z.optString("part", "part").toLowerCase(Locale.ROOT).trim());
        }
        if (s.paths.size() < 2) throw new JSONException("no usable shapes in the answer");
        s.fit();
        return s;
    }

    private static float[] path(JSONObject z) {
        for (String kind : new String[] {"ellipse", "box", "line", "curve"}) {
            JSONArray a = z.optJSONArray(kind);
            if (a == null) continue;
            float[] v = new float[a.length() / 2 * 2];
            for (int i = 0; i < v.length; i++) {
                double d = a.optDouble(i, Double.NaN);
                if (Double.isNaN(d) || Math.abs(d) > 3000) return null;
                v[i] = (float) d;
            }
            if (v.length < 4) return null;
            if (kind.equals("ellipse")) {
                float[] p = new float[74];
                for (int i = 0; i < 37; i++) {
                    p[2 * i] = (float) (v[0] + v[2] * Math.cos(i * Math.PI / 18));
                    p[2 * i + 1] = (float) (v[1] + v[3] * Math.sin(i * Math.PI / 18));
                }
                return p;
            }
            if (kind.equals("box")) return new float[] {v[0], v[1], v[2], v[1], v[2], v[3], v[0], v[3], v[0], v[1]};
            return kind.equals("curve") && v.length > 4 ? Strokes.smooth(v) : v;
        }
        return null;
    }

    /** Some models draw in a corner, so the picture is enlarged to fill the square. */
    private void fit() {
        float l = Float.MAX_VALUE, t = l, r = -l, b = -l;
        for (float[] p : paths) for (int i = 0; i < p.length; i += 2) { l = Math.min(l, p[i]); r = Math.max(r, p[i]); t = Math.min(t, p[i + 1]); b = Math.max(b, p[i + 1]); }
        float k = 960 / Math.max(1, Math.max(r - l, b - t));
        for (float[] p : paths) for (int i = 0; i < p.length; i++) p[i] = 500 + (p[i] - (i % 2 == 0 ? (l + r) / 2 : (t + b) / 2)) * k;
    }

    /** The paths of a part, to colour it in: the exact name, else names that contain it. */
    List<float[]> part(String name) {
        String w = name.toLowerCase(Locale.ROOT).trim();
        List<float[]> exact = new ArrayList<>(), near = new ArrayList<>();
        for (int i = 0; i < paths.size(); i++) if (names.get(i).equals(w)) exact.add(paths.get(i)); else if (!w.isEmpty() && names.get(i).contains(w)) near.add(paths.get(i));
        return exact.isEmpty() ? near : exact;
    }

    String parts() { return String.join(", ", new LinkedHashSet<>(names)); }
}
