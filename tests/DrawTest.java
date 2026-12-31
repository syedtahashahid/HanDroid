package com.phoneagent.app;

import java.util.List;
import java.util.Map;

public class DrawTest {
    private static int failed;
    private static void ok(boolean b, String what) { System.out.println((b ? "pass " : "FAIL ") + what); if (!b) failed++; }

    private static double gap(List<float[]> f, boolean start) {
        float[] a = f.get(0), b = f.get(1);
        int i = start ? 0 : a.length - 2;
        return Math.hypot(a[i] - b[i], a[i + 1] - b[i + 1]);
    }

    public static void main(String[] x) {
        // A page like Keep's: a bar on top, tools at the bottom.
        List<int[]> bars = List.of(new int[] {0, 100, 150, 250}, new int[] {800, 100, 950, 250}, new int[] {100, 2150, 250, 2300}, new int[] {700, 2150, 900, 2300});
        int[] f = Strokes.frame(bars, 1080, 2412);
        ok(f != null && f[0] >= 0 && f[0] + f[2] <= 1080 && f[1] >= 250 && f[1] + f[2] <= 2150 && f[2] > 850, "the frame is a large square between the toolbars");
        ok(Strokes.frame(List.of(new int[] {0, 200, 1080, 1300}, new int[] {0, 1400, 1080, 2300}), 1080, 2412) == null, "a full screen has no drawing area");
        for (String s : Strokes.PICTURES) {
            boolean in = true;
            List<float[]> l = Strokes.picture(s, 500, 600, 400);
            for (float[] p : l) for (int i = 0; i < p.length; i += 2) in &= p[i] >= 298 && p[i] <= 702 && p[i + 1] >= 398 && p[i + 1] <= 802;
            ok(in && l.size() > 1 && l.size() == Strokes.parts(s).size(), s + " stays inside its size and names its parts");
        }
        List<float[]> h = Strokes.picture("house", 500, 600, 400);
        ok(h.get(0)[1] == h.get(1)[1] && h.get(0)[0] <= h.get(1)[0] && h.get(0)[4] >= h.get(1)[4], "the roof sits on the walls");
        ok(Strokes.isUndo("Undo", false) && Strokes.isUndo("#btn_undo", false) && Strokes.isUndo("#menuUndo", false) && Strokes.isUndo("واپس لیں", false), "undo is found by name or id");
        ok(!Strokes.isUndo("Redo", false) && Strokes.isUndo("Redo #redo", true) && !Strokes.isUndo("Undone tasks", false), "redo and similar words are kept apart");
        float[] c = Strokes.shape("circle", 500, 600, 400), k = Strokes.fill(c, 18);
        boolean inside = k.length > 60;
        for (int i = 0; i < k.length; i += 2) inside &= Math.hypot(k[i] - 500, k[i + 1] - 600) <= 201;
        ok(inside, "colouring stays inside the shape");
        List<float[]> in = Strokes.fingers("zoom_in", 540, 1200, 400, 2, "", 90), out = Strokes.fingers("zoom_out", 540, 1200, 400, 2, "", 90);
        ok(in.size() == 2 && gap(in, true) < gap(in, false) && gap(out, true) > gap(out, false), "fingers move apart to zoom in and together to zoom out");
        List<float[]> turn = Strokes.fingers("rotate", 540, 1200, 400, 2, "", 90);
        ok(Math.abs(gap(turn, true) - gap(turn, false)) < 1 && Math.abs(turn.get(0)[0] - 540) < 1 != Math.abs(turn.get(0)[turn.get(0).length - 2] - 540) < 1, "rotating keeps the distance and turns by a quarter");
        List<float[]> three = Strokes.fingers("swipe", 540, 1200, 400, 3, "up", 90);
        ok(three.size() == 3 && three.get(0)[1] > three.get(0)[3] && three.get(0)[0] != three.get(1)[0], "three fingers swipe up side by side");
        ok(Strokes.fingers("tap", 540, 1200, 400, 1, "", 90).get(0).length == 2, "a tap stays in place");
        Map<String, String> apps = Map.of("com.google.android.keep", "Keep Notes", "com.spotify.music", "Spotify");
        ok("com.google.android.keep".equals(TaskApps.pick("Drawing", null, apps)) && TaskApps.pick("Music", null, apps) == null, "drawing goes to the notes app by itself");
        ok(TaskApps.line(Map.of("Music", "com.spotify.music", "Maps", "gone"), apps).equals("Drawing: Keep Notes; Notes: Keep Notes; Music: Spotify"), "chosen apps are listed, removed ones are not");
        System.exit(failed == 0 ? 0 : 1);
    }
}
