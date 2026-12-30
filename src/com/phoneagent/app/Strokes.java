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
