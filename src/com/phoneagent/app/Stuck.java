package com.phoneagent.app;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Notices when a file or web tool keeps failing, so the user is asked instead of trying ever more routes. No Android imports. */
final class Stuck {
    private static final Set<String> WATCHED = Set.of("run_python", "run_shell", "doc_tool", "read_file", "find_files", "open_file", "change_file", "web_search", "web_read");
    private static final Set<String> STILL = Set.of("ask_user", "hand_over", "finish", "go_quiet", "update_todo");
    /** The same error three times, or any five errors of one tool without a success in between. */
    private static final int SAME = 3, ANY = 5;

    private final Map<String, Integer> same = new HashMap<>(), any = new HashMap<>();
    private String tool = "";
    private int refused;

    static boolean failed(String tool, String result) {
        String r = result.trim();
        if (r.contains("\nBROKEN ") || r.startsWith("BROKEN ")) return true;
        if (tool.equals("run_python") || tool.equals("run_shell")) return !r.startsWith("exit=0") && !r.startsWith("Refused");
        for (String s : new String[] {"Invalid", "There is no", "No matching", "No allowed app", "Not done", "Error", "Could not", "The page", "The search"}) if (r.startsWith(s)) return true;
        return false;
    }

    private static String kind(String result) {
        String[] l = result.trim().split("\n");
        return l[l.length - 1].replaceAll("\\d+", "0");
    }

    void note(String name, String result) {
        if (!WATCHED.contains(name)) return;
        if (!failed(name, result)) { any.remove(name); same.keySet().removeIf(k -> k.startsWith(name + "\n")); return; }
        if (same.merge(name + "\n" + kind(result), 1, Integer::sum) >= SAME | any.merge(name, 1, Integer::sum) >= ANY) tool = name;
    }

    /** What to answer instead of doing the step, or null when it may go on. */
    String stop(String name) {
        if (tool.isEmpty() || STILL.contains(name)) return null;
        refused++;
        return "Refused: " + tool + " has failed several times for this request, so no more routes are tried. Call ask_user: say in one sentence what does not work and ask how to go on. Or call finish with success=false.";
    }

    /** The AI ignores the refusal. */
    boolean hopeless() { return refused >= 3; }

    /** The user has answered, or a new request begins. */
    void reset() { same.clear(); any.clear(); tool = ""; refused = 0; }
}
