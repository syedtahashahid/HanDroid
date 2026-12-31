package com.phoneagent.app;

import java.util.List;

/** JVM checks for ScreenGraph fingerprinting, transition learning, pruning, and serialization. */
final class ScreenGraphTest {
    public static void main(String[] args) {
        String s1 = ScreenGraph.signature("com.example.app", List.of("Search #search_btn", "12:45", "99", "Home #nav_home"));
        String s2 = ScreenGraph.signature("com.example.app", List.of("Home #nav_home", "12:59", "142", "Search #search_btn"));
        check(s1.equals(s2), "signature ignores dynamic digits, timestamps, and order");
        check(!s1.isEmpty(), "signature is non-empty");

        String s3 = ScreenGraph.signature("com.example.app", List.of("Back #back_btn", "Send #send_btn"));
        check(!s1.equals(s3), "different screens produce different signatures");

        String aTap = ScreenGraph.actionKey("tap", "Search #search_btn");
        check("tap \"Search\" #search_btn".equals(aTap), "tap actionKey keeps label and id: " + aTap);

        String aType = ScreenGraph.actionKey("type_text", "secret message #search_box");
        check("type #search_box".equals(aType), "type_text never stores private text: " + aType);

        ScreenGraph g = new ScreenGraph();
        g.record(s1, aTap, s3, 200);
        g.record(s1, aTap, s3, 400);
        ScreenGraph.Edge e = g.expected(s1, aTap);
        check(e != null && e.hits == 2 && e.toSig.equals(s3), "edge recorded with 2 hits");
        check(e.avgMs == 300, "rolling avgMs computed: " + e.avgMs);

        String hints = g.hints(s1);
        check(hints.contains(aTap) && hints.contains("2x"), "hints include recorded action: " + hints);

        // Serialization round-trip
        ScreenGraph loaded = ScreenGraph.deserialize(g.serialize());
        ScreenGraph.Edge e2 = loaded.expected(s1, aTap);
        check(e2 != null && e2.toSig.equals(s3) && e2.hits == 2 && e2.avgMs == 300, "serialization round-trip preserves edge");

        // Failure pruning
        loaded.failed(s1, aTap);
        check(loaded.expected(s1, aTap) != null, "single failure keeps edge");
        loaded.failed(s1, aTap);
        check(loaded.expected(s1, aTap) == null, "second failure prunes edge");

        // Self-loop ignored
        loaded.record(s1, aTap, s1, 100);
        check(loaded.expected(s1, aTap) == null, "self-loop transition ignored");

        System.out.println("ScreenGraphTest: all checks passed");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
