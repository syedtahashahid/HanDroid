package com.phoneagent.app;

public class SketchTest {
    private static int failed;
    private static void ok(boolean b, String what) { System.out.println((b ? "pass " : "FAIL ") + what); if (!b) failed++; }

    public static void main(String[] x) throws Exception {
        String small = "Here it is:\n```json\n{\"plan\":[\"table\",\"person\"],\"strokes\":[{\"part\":\"Table\",\"box\":[100,200,200,220]},{\"part\":\"head\",\"ellipse\":[150,120,20,20]},"
            + "{\"part\":\"left arm\",\"line\":[140,150,120,190]},{\"part\":\"right arm\",\"line\":[160,150,180,190]},{\"part\":\"hair\",\"curve\":[130,110,150,95,170,110]},{\"part\":\"bad\",\"line\":[1]},{\"part\":\"odd\",\"ellipse\":[\"a\",2,3,4]}]}\n```";
        Sketch s = Sketch.read(small);
        ok(s.paths.size() == 5 && s.plan.size() == 2, "shapes are read, broken ones are left out");
        float lo = 9999, hi = -9999;
        for (float[] p : s.paths) for (float v : p) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
        ok(lo >= 0 && hi <= 1000 && hi - lo > 940, "a picture drawn in a corner fills the page: " + lo + " to " + hi);
        float[] h = s.part("head").get(0);
        ok(Math.abs((h[0] - h[36]) - 2 * (h[19] - 500 - (h[1] - 500))) < 12, "a round head stays round");
        ok(s.part("arm").size() == 2 && s.part("Left Arm").size() == 1 && s.part("dog").isEmpty(), "parts are found by name");
        ok(s.touches().size() == 8, "the four sides of a box are drawn one by one, so corners stay sharp");
        boolean refused = false;
        try { Sketch.read("I cannot draw that."); } catch (org.json.JSONException e) { refused = true; }
        ok(refused, "an answer without a picture is refused");
        if (failed > 0) System.exit(1);
    }
}
