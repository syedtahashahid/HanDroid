package com.phoneagent.app;

import java.util.List;

public class BlobsTest {
    private static int failed;
    private static void ok(boolean b, String what) { System.out.println((b ? "pass " : "FAIL ") + what); if (!b) failed++; }

    public static void main(String[] a) {
        int w = 180, h = 400;
        int[] p = new int[w * h];
        java.util.Arrays.fill(p, 0xffffffff);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (x >= 20 && x < 60 && y >= 300 && y < 330) p[y * w + x] = 0xffc02828;
            if (Math.hypot(x - 126, y - 120) < 15) p[y * w + x] = 0xff148c3c;
        }
        p[0] = 0xff0000ff;
        List<Blobs.Blob> f = Blobs.find(p, w, h);
        String s = Blobs.describe(f, w, h);
        ok(f.size() == 2, "background and specks are left out");
        ok(s.startsWith("green round @700,300"), "a round thing is found with its place: " + s.split("\n")[0]);
        ok(s.contains("\nred @2"), "a box is not called round");
        ok(Blobs.colour(0xffffee00) == 5 && Blobs.colour(0xff2050ff) == 8 && Blobs.colour(0xff808080) == 1, "colours get plain names");
        ok(Gate.hit("Buy 100 coins") != null, "text found in a picture can be checked like a button name");
        System.exit(failed == 0 ? 0 : 1);
    }
}
