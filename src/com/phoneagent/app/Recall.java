package com.phoneagent.app;

import java.util.HashSet;
import java.util.Set;

/** Compares requests, to recognise tasks that were done before. No Android imports, so it runs in plain JVM tests. */
final class Recall {
    private Recall() {}

    private static final Set<String> FILLER = Set.of("a", "an", "the", "my", "me", "i", "you", "please", "can", "could", "would", "to", "of", "in", "on",
        "and", "for", "it", "is", "now", "hey", "ok", "okay", "want", "just", "then", "with", "app", "karo", "kar", "do", "mera", "meri", "mere", "ko", "ka",
        "ki", "ke", "ہے", "کو", "کا", "کی", "کے", "میں", "میرا", "میری", "میرے", "کرو", "کریں", "براہ", "کرم", "मेरा", "मेरी", "को", "का", "की", "के", "करो");

    static Set<String> words(String s) {
        Set<String> w = new HashSet<>();
        for (String x : Speech.normal(s).split(" ")) if (!x.isEmpty() && !FILLER.contains(x)) w.add(x.length() > 4 && x.endsWith("s") ? x.substring(0, x.length() - 1) : x);
        return w;
    }

    /** 0 for unrelated requests, 1 for the same words. */
    static double similar(String a, String b) {
        Set<String> x = words(a), y = words(b);
        if (x.isEmpty() || y.isEmpty()) return 0;
        Set<String> both = new HashSet<>(x);
        both.retainAll(y);
        return 2.0 * both.size() / (x.size() + y.size());
    }

    /** True only for the same request, including every number and name. */
    static boolean same(String a, String b) { return !words(a).isEmpty() && words(a).equals(words(b)); }

    /** True when a note clearly comes from the user's own words, not from something the AI read on a screen. */
    static boolean fromUser(String note, String said) {
        Set<String> n = words(note), u = words(said);
        n.removeAll(Set.of("user", "prefer", "like", "alway", "always", "use", "when", "their", "they", "s"));
        if (n.isEmpty()) return false;
        int hit = 0;
        for (String w : n) if (u.contains(w)) hit++;
        return hit * 10 >= n.size() * 7;
    }
}
