package com.phoneagent.app;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;

/** Unpacks a small archive made with the real tar and bzip2 formats. */
public class UnpackTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }

    static Map<String, String> files(byte[] archive) throws Exception {
        Map<String, ByteArrayOutputStream> m = new TreeMap<>();
        Untar.read(new Bunzip(new ByteArrayInputStream(archive)), (n, s) -> {
            if (n.equals("skip.txt")) return null;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            m.put(n, o);
            return o;
        });
        Map<String, String> out = new TreeMap<>();
        for (Map.Entry<String, ByteArrayOutputStream> e : m.entrySet()) out.put(e.getKey(), e.getValue().toString("UTF-8"));
        return out;
    }

    public static void main(String[] a) throws Exception {
        byte[] good = Base64.getDecoder().decode("QlpoOTFBWSZTWYk8LeEAALXbkOuQQAH/gAEgZu3eQQACKAggAJKKyENNGgADRoB6IIpRGmjJoMRoyBoDTFociGNMCBd3kmBB32mLQSsBFdm1pZxBgG+Rowx6bG1nENDArfhEqvPM1ca7rsLAnJAU1YKSIikDoMDdQ6Jr0cvPDP0tyYdxpFRLEtnBK8INL+cm1sEECqYRUHgCkCCB/F3JFOFCQiTwt4Q=");
        Map<String, String> f = files(good);
        ok(f.size() == 2 && "hello phone\n".equals(f.get("a.txt")), "files are unpacked without their folders, others are skipped");
        ok("x".repeat(70000).concat("end").equals(f.get("long.txt")), "long repeats come out right");
        try { files(java.util.Arrays.copyOf(good, good.length / 2)); ok(false, "a cut-off archive is refused"); }
        catch (java.io.IOException e) { ok(true, "a cut-off archive is refused"); }
        try { files("<html>blocked</html>".getBytes()); ok(false, "a web page instead of the archive is refused"); }
        catch (java.io.IOException e) { ok(true, "a web page instead of the archive is refused"); }
        System.exit(failed == 0 ? 0 : 1);
    }
}
