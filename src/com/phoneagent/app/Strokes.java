package com.phoneagent.app;

import java.util.ArrayList;
import java.util.List;

/** Turns shapes and points into the path of a finger. Paths are x,y pairs in pixels. No Android imports, so it runs in JVM tests. */
final class Strokes {
    private Strokes() {}

    static final List<String> SHAPES = List.of("circle", "square", "triangle", "star", "heart", "spiral", "wave");

    /** A shape around a centre. "size" is its width in pixels, so circles stay round on every screen. */
    static float[] shape(String name, float cx, float cy, float size) {
        float r = size / 2;
        List<Float> p = new ArrayList<>();
        switch (name) {
            case "circle":
                for (int i = 0; i <= 72; i++) add(p, cx + r * Math.cos(-Math.PI / 2 + i * Math.PI / 36), cy + r * Math.sin(-Math.PI / 2 + i * Math.PI / 36));
                break;
            case "square":
                for (int[] c : new int[][] {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}, {-1, -1}}) add(p, cx + r * c[0], cy + r * c[1]);
                break;
            case "triangle": corners(p, cx, cy, r, 3, 1); break;
            case "star": corners(p, cx, cy, r, 5, 2); break;
            case "heart":
                for (int i = 0; i <= 80; i++) {
                    double t = i * Math.PI / 40;
                    add(p, cx + r * Math.pow(Math.sin(t), 3), cy - r / 16 * (13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t)));
                }
                break;
            case "spiral":
                for (int i = 0; i <= 144; i++) add(p, cx + r * i / 144 * Math.cos(i * Math.PI / 24), cy + r * i / 144 * Math.sin(i * Math.PI / 24));
                break;
            case "wave":
                for (int i = 0; i <= 72; i++) add(p, cx - r + size * i / 72, cy + size / 8 * Math.sin(i * Math.PI / 12));
                break;
            default: throw new IllegalArgumentException("unknown shape " + name);
        }
        return array(p);
    }

    /** Whole pictures whose parts already fit together. */
    static final List<String> PICTURES = List.of("house", "tree", "sun", "flower", "car", "person", "fish", "boat");

    /** A picture around a centre, "size" pixels wide or high. Every entry is one touch. */
    static List<float[]> picture(String name, float cx, float cy, float size) {
        float r = size / 2;
        List<float[]> out = new ArrayList<>();
        switch (name) {
            case "house":
                line(out, cx, cy, r, -1, -.1, 0, -1, 1, -.1);
                line(out, cx, cy, r, -.8, -.1, -.8, 1, .8, 1, .8, -.1, -.8, -.1);
                line(out, cx, cy, r, -.18, 1, -.18, .4, .18, .4, .18, 1);
                for (int s = -1; s <= 1; s += 2) {
                    line(out, cx, cy, r, s * .5 - .16, .15, s * .5 + .16, .15, s * .5 + .16, .47, s * .5 - .16, .47, s * .5 - .16, .15);
                    line(out, cx, cy, r, s * .5, .15, s * .5, .47);
                    line(out, cx, cy, r, s * .5 - .16, .31, s * .5 + .16, .31);
                }
                break;
            case "tree":
                line(out, cx, cy, r, -.14, .3, -.14, 1, .14, 1, .14, .3);
                out.add(shape("circle", cx, cy - r * .35f, r * 1.3f));
                break;
            case "sun":
                out.add(shape("circle", cx, cy, r));
                for (int i = 0; i < 8; i++) { double c = Math.cos(i * Math.PI / 4), s = Math.sin(i * Math.PI / 4); line(out, cx, cy, r, .65 * c, .65 * s, c, s); }
                break;
            case "flower":
                out.add(shape("circle", cx, cy - r * .45f, r * .3f));
                for (int i = 0; i < 6; i++) out.add(shape("circle", cx + r * .34f * (float) Math.cos(i * Math.PI / 3), cy - r * .45f + r * .34f * (float) Math.sin(i * Math.PI / 3), r * .36f));
                line(out, cx, cy, r, 0, .08, 0, 1);
                out.add(smooth(place(cx, cy, r, 0, .7, .25, .4, .5, .4, .3, .65, 0, .7)));
                break;
            case "car":
                line(out, cx, cy, r, -.7, .35, -1, .35, -1, 0, -.6, -.05, -.35, -.45, .35, -.45, .6, -.05, 1, 0, 1, .35, .7, .35);
                line(out, cx, cy, r, -.3, .35, .3, .35);
                line(out, cx, cy, r, -.6, -.05, .6, -.05);
                line(out, cx, cy, r, 0, -.45, 0, -.05);
                out.add(shape("circle", cx - r * .5f, cy + r * .35f, r * .4f));
                out.add(shape("circle", cx + r * .5f, cy + r * .35f, r * .4f));
                break;
            case "person":
                out.add(shape("circle", cx, cy - r * .72f, r * .56f));
                line(out, cx, cy, r, 0, -.44, 0, .35);
                line(out, cx, cy, r, -.45, .1, 0, -.25, .45, .1);
                line(out, cx, cy, r, -.4, 1, 0, .35, .4, 1);
                break;
            case "fish":
                out.add(smooth(place(cx, cy, r, .5, 0, .1, -.35, -.5, -.35, -1, 0, -.5, .35, .1, .35, .5, 0)));
                line(out, cx, cy, r, .5, 0, 1, -.4, 1, .4, .5, 0);
                out.add(shape("circle", cx - r * .65f, cy - r * .08f, r * .1f));
                break;
            case "boat":
                line(out, cx, cy, r, -1, .4, 1, .4, .65, .9, -.65, .9, -1, .4);
                line(out, cx, cy, r, 0, .4, 0, -1, .75, .2, 0, .2);
                break;
            default: throw new IllegalArgumentException("unknown shape " + name);
        }
        return out;
    }

    static final List<String> GESTURES = List.of("zoom_in", "zoom_out", "rotate", "swipe", "tap", "double_tap", "slider", "custom");

    /** Paths of fingers that touch at the same time, around a centre. "r" is how far they reach in pixels. */
    static List<float[]> fingers(String kind, float cx, float cy, float r, int count, String direction, double degrees) {
        List<float[]> out = new ArrayList<>();
        switch (kind) {
            case "zoom_in": case "zoom_out":
                for (int s = -1; s <= 1; s += 2) {
                    float c = .7071f * s, near = r * .2f;
                    float[] p = {cx + c * near, cy - c * near, cx + c * r, cy - c * r};
                    out.add(kind.equals("zoom_in") ? p : new float[] {p[2], p[3], p[0], p[1]});
                }
                break;
            case "rotate":
                for (int s = 0; s < 2; s++) {
                    List<Float> p = new ArrayList<>();
                    for (int i = 0; i <= 24; i++) { double t = s * Math.PI + Math.toRadians(degrees) * i / 24; add(p, cx + r * .7 * Math.cos(t), cy + r * .7 * Math.sin(t)); }
                    out.add(array(p));
                }
                break;
            case "swipe": case "tap": case "double_tap": {
                float dx = 0, dy = 0;
                if (kind.equals("swipe")) switch (direction) {
                    case "left": dx = -r; break;
                    case "right": dx = r; break;
                    case "up": dy = -r; break;
                    case "down": dy = r; break;
                    default: throw new IllegalArgumentException("direction must be up, down, left or right");
                }
                // The fingers lie next to each other, across the direction they move in.
                for (int i = 0; i < count; i++) {
                    float side = (i - (count - 1) / 2f) * r * .4f, x = cx + (dx == 0 ? side : 0), y = cy + (dx == 0 ? 0 : side);
                    out.add(kind.equals("swipe") ? new float[] {x - dx, y - dy, x + dx, y + dy} : new float[] {x, y});
                }
                break;
            }
            default: throw new IllegalArgumentException("unknown gesture " + kind);
        }
        return out;
    }

    private static void line(List<float[]> out, float cx, float cy, float r, double... p) { out.add(place(cx, cy, r, p)); }

    private static float[] place(float cx, float cy, float r, double... p) {
        float[] a = new float[p.length];
        for (int i = 0; i < a.length; i++) a[i] = (i % 2 == 0 ? cx : cy) + r * (float) p[i];
        return a;
    }

    /** What each touch of a ready picture draws, in the same order. */
    static List<String> parts(String picture) {
        switch (picture) {
            case "house": return List.of("roof", "walls", "door", "left window", "left window", "left window", "right window", "right window", "right window");
            case "tree": return List.of("trunk", "leaves");
            case "sun": return List.of("disc", "rays", "rays", "rays", "rays", "rays", "rays", "rays", "rays");
            case "flower": return List.of("centre", "petal 1", "petal 2", "petal 3", "petal 4", "petal 5", "petal 6", "stem", "leaf");
            case "car": return List.of("body", "floor", "window line", "window line", "left wheel", "right wheel");
            case "person": return List.of("head", "body", "arms", "legs");
            case "fish": return List.of("body", "tail", "eye");
            case "boat": return List.of("hull", "sail");
            default: throw new IllegalArgumentException("unknown shape " + picture);
        }
    }

    /** Lines close together that colour in a closed shape, as one touch. */
    static float[] fill(float[] a, float gap) {
        float top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 1; i < a.length; i += 2) { top = Math.min(top, a[i]); bottom = Math.max(bottom, a[i]); }
        List<Float> p = new ArrayList<>();
        boolean right = true;
        for (float y = top + gap / 2; y < bottom; y += gap) {
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (int i = 0, n = a.length / 2; i < n; i++) {
                int j = (i + 1) % n;
                float y1 = a[2 * i + 1], y2 = a[2 * j + 1];
                if (y1 <= y == y2 <= y) continue;
                float x = a[2 * i] + (a[2 * j] - a[2 * i]) * (y - y1) / (y2 - y1);
                lo = Math.min(lo, x);
                hi = Math.max(hi, x);
            }
            if (hi < lo) continue;
            float in = Math.min(gap / 3, (hi - lo) / 2);
            add(p, right ? lo + in : hi - in, y);
            add(p, right ? hi - in : lo + in, y);
            right = !right;
        }
        return p.isEmpty() ? a : array(p);
    }

    /** The largest free square between the controls, as left, top, side in pixels. Null when nothing useful is free. Boxes are left, top, right, bottom. */
    static int[] frame(List<int[]> boxes, int w, int h) {
        int top = h / 20, bottom = h - h / 25;
        java.util.TreeSet<Integer> ys = new java.util.TreeSet<>(List.of(top, bottom));
        for (int[] b : boxes) for (int y : new int[] {b[1], b[3]}) if (y > top && y < bottom) ys.add(y);
        List<int[]> sorted = new ArrayList<>(boxes);
        sorted.sort((a, b) -> Integer.compare(a[0], b[0]));
        int[] best = null;
        long score = 0;
        for (int y1 : ys) for (int y2 : ys.tailSet(y1, false)) {
            int from = 0;
            for (int i = 0; i <= sorted.size(); i++) {
                int[] b = i < sorted.size() ? sorted.get(i) : new int[] {w, y1, w, y2};
                if (i < sorted.size() && (b[3] <= y1 || b[1] >= y2)) continue;
                long wide = b[0] - from, side = Math.min(wide, y2 - y1), s = side * 100000 + Math.max(wide, y2 - y1);
                if (side > 0 && s > score) { score = s; best = new int[] {from, y1, b[0], y2}; }
                from = Math.max(from, b[2]);
            }
        }
        if (best == null) return null;
        int side = Math.min(best[2] - best[0], best[3] - best[1]) * 9 / 10;
        return side < w * 2 / 5 ? null : new int[] {(best[0] + best[2] - side) / 2, (best[1] + best[3] - side) / 2, side};
    }

    /** True for the undo (or redo) button of an app, judged by its name or id. */
    static boolean isUndo(String label, boolean redo) {
        String s = " " + label.replaceAll("(\\p{Ll})(\\p{Lu})", "$1 $2").toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{M}]+", " ") + " ";
        for (String k : redo ? new String[] {" redo ", " دوبارہ کریں ", " फिर से करें "} : new String[] {" undo ", " واپس لیں ", " کالعدم ", " पहले जैसा करें "}) if (s.contains(k)) return true;
        return false;
    }

    /** Joins every "step"-th corner of a regular figure. */
    private static void corners(List<Float> p, float cx, float cy, float r, int n, int step) {
        for (int i = 0; i <= n; i++) {
            double t = -Math.PI / 2 + 2 * Math.PI * i * step / n;
            add(p, cx + r * Math.cos(t), cy + r * Math.sin(t));
        }
    }

    private static void add(List<Float> p, double x, double y) { p.add((float) x); p.add((float) y); }

    private static float[] array(List<Float> p) {
        float[] a = new float[p.size()];
        for (int i = 0; i < a.length; i++) a[i] = p.get(i);
        return a;
    }

    /** A smooth line through all points (Catmull-Rom). */
    static float[] smooth(float[] a) {
        int n = a.length / 2;
        if (n < 3) return a;
        List<Float> p = new ArrayList<>();
        for (int i = 0; i < n - 1; i++) for (int k = 0; k < 8; k++) {
            double t = k / 8.0;
            add(p, curve(a, i, 0, n, t), curve(a, i, 1, n, t));
        }
        add(p, a[a.length - 2], a[a.length - 1]);
        return array(p);
    }

    private static double curve(float[] a, int i, int axis, int n, double t) {
        double p0 = a[2 * Math.max(0, i - 1) + axis], p1 = a[2 * i + axis], p2 = a[2 * (i + 1) + axis], p3 = a[2 * Math.min(n - 1, i + 2) + axis];
        return 0.5 * (2 * p1 + (p2 - p0) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (3 * p1 - p0 - 3 * p2 + p3) * t * t * t);
    }

    /** Keeps every point on the screen. */
    static void clamp(float[] a, int w, int h) {
        for (int i = 0; i < a.length; i++) a[i] = Math.max(0, Math.min((i % 2 == 0 ? w : h) - 1, a[i]));
    }

    static double length(float[] a) {
        double s = 0;
        for (int i = 2; i < a.length; i += 2) s += Math.hypot(a[i] - a[i - 2], a[i + 1] - a[i - 1]);
        return s;
    }

    /** How long the finger takes: quick, but slow enough for drawing apps to catch every corner. */
    static long time(float[] a) { return Math.max(60, Math.min(6000, Math.round(length(a) / 2.5) + a.length)); }
}
