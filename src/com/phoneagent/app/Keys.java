package com.phoneagent.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Finds buttons such as calculator keys by name. No Android imports, so it runs in JVM tests. */
final class Keys {
    private Keys() {}

    private static final List<Set<String>> SAME = new ArrayList<>();
    static {
        for (String s : new String[] {"+ plus add addition", "- − – minus subtract subtraction sub", "× x * ✕ multiply multiplied by times multiplication mul",
            "÷ / ∕ divide divided by division div", "= equals equal eq", ". , point decimal dot dec", "% percent percentage pct",
            "ac c clear all clr", "⌫ del delete backspace erase", "0 zero", "1 one", "2 two", "3 three", "4 four", "5 five", "6 six", "7 seven",
            "8 eight", "9 nine"}) SAME.add(new HashSet<>(Arrays.asList(s.split(" "))));
    }

    /**
     * The position of each wanted button in "labels" (text, then " #id"). A name like "12+7=" is split into single keys
     * when no button has that name. Throws when a button is missing or its name is not unique.
     */
    static List<Integer> find(List<String> names, List<String> labels) {
        List<Integer> out = new ArrayList<>();
        for (String raw : names) {
            String name = raw.trim();
            int at = one(name, labels);
            if (at >= 0) { out.add(at); continue; }
            if (at == -1 && name.matches("[0-9.,+\\-−×x*÷/=%\\s]{2,}")) {
                for (String c : name.replaceAll("\\s+", "").split("")) {
                    int k = one(c, labels);
                    if (k < 0) throw new IllegalArgumentException("there is no single button \"" + c + "\"");
                    out.add(k);
                }
                continue;
            }
            throw new IllegalArgumentException(at == -1 ? "there is no button \"" + name + "\"" : "several buttons are called \"" + name + "\"");
        }
        return out;
    }

    /** -1 when there is none, -2 when there are several. */
    private static int one(String name, List<String> labels) {
        for (int pass = 0; pass < 3; pass++) {
            int found = -1;
            for (int i = 0; i < labels.size(); i++) if (match(name, labels.get(i), pass)) {
                if (found >= 0) return -2;
                found = i;
            }
            if (found >= 0) return found;
        }
        return -1;
    }

    /** First the exact text, then other names of the same key, then the id the app's makers gave it. */
    private static boolean match(String name, String label, int pass) {
        String want = name.toLowerCase(Locale.ROOT);
        int hash = label.indexOf('#');
        String text = (hash < 0 ? label : label.substring(0, hash)).trim().toLowerCase(Locale.ROOT);
        if (want.isEmpty()) return false;
        if (pass == 0) return text.equals(want);
        Set<String> same = null;
        for (Set<String> s : SAME) if (s.contains(want)) same = s;
        if (pass == 1) {
            if (text.isEmpty()) return false;
            for (String w : text.split("\\s+")) if (same == null ? !w.equals(want) : !same.contains(w)) return false;
            return true;
        }
        if (same == null || hash < 0 || !text.isEmpty() && text.length() > 2) return false;
        String[] id = label.substring(hash + 1).toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        return same.contains(id[id.length - 1]);
    }
}
