package com.phoneagent.app;

import java.util.List;

public class HandTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }
    static String find(List<String> want, List<String> labels) { try { return Keys.find(want, labels).toString(); } catch (IllegalArgumentException e) { return e.getMessage(); } }

    public static void main(String[] a) {
        List<String> calc = List.of("", "AC #clr", "7 #digit_7", "8 8", "× multiply #op_mul", "#op_add", "Equals #eq", "Plus shipping", "1 #digit_1", "−", ". #dec_point");
        ok(find(List.of("7", "8", "×", "1", "="), calc).equals("[2, 3, 4, 8, 6]"), "calculator keys are found by name");
        ok(find(List.of("78*1="), calc).equals("[2, 3, 4, 8, 6]"), "a joined sum is split into keys");
        ok(find(List.of("+"), calc).equals("[5]"), "a key without a name is found by its id");
        ok(find(List.of("7-1.8"), calc).equals("[2, 9, 8, 10, 3]"), "minus and point have several spellings");
        ok(find(List.of("7", "9"), calc).contains("no button \"9\""), "a missing key is reported before anything is pressed");
        ok(find(List.of("OK"), List.of("OK", "OK #b")).contains("several"), "a name used twice is refused");
        ok(find(List.of("Send"), List.of("Resend", "Send now")).contains("no button"), "similar names are not mixed up");

        float[] c = Strokes.shape("circle", 500, 1000, 400);
        boolean round = true;
        for (int i = 0; i < c.length; i += 2) round &= Math.abs(Math.hypot(c[i] - 500, c[i + 1] - 1000) - 200) < 0.1;
        ok(round && Math.abs(c[0] - c[c.length - 2]) < 0.1, "a circle is round and closed");
        boolean all = true;
        for (String s : Strokes.SHAPES) { float[] p = Strokes.shape(s, 500, 1000, 400); for (int i = 0; i < p.length; i += 2) all &= p[i] >= 299 && p[i] <= 701 && p[i + 1] >= 780 && p[i + 1] <= 1220; }
        ok(all, "every shape stays inside its size");
        float[] q = {0, 0, 100, 50, 200, 0}, m = Strokes.smooth(q);
        ok(m.length > q.length && m[16] == 100 && m[17] == 50 && m[m.length - 2] == 200, "a curve passes through its points");
        float[] out = {-5, 20, 2000, 9000};
        Strokes.clamp(out, 1080, 2412);
        ok(out[0] == 0 && out[2] == 1079 && out[3] == 2411, "points stay on the screen");
        ok(Strokes.time(new float[] {5, 5}) == 60 && Strokes.time(new float[] {0, 0, 1000, 0}) >= 400, "long lines take longer than dots");
        System.exit(failed == 0 ? 0 : 1);
    }
}
