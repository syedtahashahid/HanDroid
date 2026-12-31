package com.phoneagent.app;

import java.util.ArrayList;
import java.util.List;

/** Finds coloured things in a picture, so games and drawings can be understood without a picture model. No Android imports, so it runs in JVM tests. */
final class Blobs {
    private Blobs() {}

    static final class Blob {
        String colour;
        int left, top, right, bottom, area;
        boolean round;
        int x() { return (left + right) / 2; }
        int y() { return (top + bottom) / 2; }
    }

    private static final int MOST = 70;
    private static final String[] NAMES = {"black", "grey", "white", "red", "orange", "yellow", "green", "cyan", "blue", "purple", "pink", "brown"};

    static int colour(int argb) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255, max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        if (max < 50) return 0;
        if (d * 100 < max * 18) return max > 215 ? 2 : max < 70 ? 0 : 1;
        double h = max == r ? 60.0 * (g - b) / d : max == g ? 120 + 60.0 * (b - r) / d : 240 + 60.0 * (r - g) / d;
        if (h < 0) h += 360;
        if (h >= 12 && h < 45 && max < 160) return 11;
        return h < 12 || h >= 345 ? 3 : h < 42 ? 4 : h < 70 ? 5 : h < 165 ? 6 : h < 195 ? 7 : h < 255 ? 8 : h < 295 ? 9 : 10;
    }

    /** Areas of one colour, largest first. Backgrounds and specks are left out. */
    static List<Blob> find(int[] pixels, int w, int h) {
        byte[] c = new byte[w * h];
        for (int i = 0; i < c.length; i++) c[i] = (byte) colour(pixels[i]);
        boolean[] seen = new boolean[c.length];
        int[] queue = new int[c.length];
        List<Blob> out = new ArrayList<>();
        for (int s = 0; s < c.length; s++) {
            if (seen[s]) continue;
            int from = 0, to = 0;
            queue[to++] = s;
            seen[s] = true;
            Blob b = new Blob();
            b.left = b.right = s % w;
            b.top = b.bottom = s / w;
            while (from < to) {
                int p = queue[from++], x = p % w, y = p / w;
                b.left = Math.min(b.left, x);
                b.right = Math.max(b.right, x);
                b.top = Math.min(b.top, y);
                b.bottom = Math.max(b.bottom, y);
                if (x > 0 && !seen[p - 1] && c[p - 1] == c[s]) { seen[p - 1] = true; queue[to++] = p - 1; }
                if (x < w - 1 && !seen[p + 1] && c[p + 1] == c[s]) { seen[p + 1] = true; queue[to++] = p + 1; }
                if (y > 0 && !seen[p - w] && c[p - w] == c[s]) { seen[p - w] = true; queue[to++] = p - w; }
                if (y < h - 1 && !seen[p + w] && c[p + w] == c[s]) { seen[p + w] = true; queue[to++] = p + w; }
            }
            b.area = to;
            int bw = b.right - b.left + 1, bh = b.bottom - b.top + 1;
            if (to < c.length / 1500 || to > c.length / 4 || Math.min(bw, bh) < 3) continue;
            b.colour = NAMES[c[s]];
            double full = to / (double) (bw * bh);
            b.round = full > .68 && full < .88 && Math.abs(bw - bh) <= Math.max(2, Math.max(bw, bh) / 5);
            out.add(b);
        }
        out.sort((p, q) -> Integer.compare(q.area, p.area));
        return out.size() > MOST ? new ArrayList<>(out.subList(0, MOST)) : out;
    }

    /** One line per thing, from top to bottom, with positions 0-999. */
    static String describe(List<Blob> found, int w, int h) {
        List<Blob> l = new ArrayList<>(found);
        // Things in one row of a board are read from left to right.
        int row = Math.max(1, h / 40);
        l.sort((p, q) -> p.y() / row != q.y() / row ? Integer.compare(p.y(), q.y()) : Integer.compare(p.x(), q.x()));
        StringBuilder s = new StringBuilder();
        for (Blob b : l) s.append(b.colour).append(b.round ? " round @" : " @").append(b.x() * 1000 / w).append(',').append(b.y() * 1000 / h)
            .append(" size ").append((b.right - b.left + 1) * 1000 / w).append('x').append((b.bottom - b.top + 1) * 1000 / h).append('\n');
        return s.toString();
    }
}
