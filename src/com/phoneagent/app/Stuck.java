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
    private int refused, loops, laps, denied;
    private static final Set<String> SCREEN = Set.of("tap", "tap_many", "long_press", "swipe", "type_text", "press", "run_steps", "gesture", "wait");
    /** Useless repeats on the screen before it must do something else, and how often that may happen in one request. */
    private static final int LOOPS = 4, LAPS = 2;

    /** The same step on the same screen was refused again. */
    void again() { loops++; }

    /** A part of the to-do list was finished. */
    void progress() { loops = laps = 0; }

    /** Android or the app does not allow it. Another route would only get around a protection. */
    static boolean denied(String result) {
        return result.startsWith("Refused: the private folders") || result.startsWith("Blocked dangerous") || result.contains("Permission denied") || result.contains("Operation not permitted");
    }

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
        if (denied(result) && ++denied >= 2) { tool = name; return; }
        if (!failed(name, result)) { any.remove(name); same.keySet().removeIf(k -> k.startsWith(name + "\n")); return; }
        if (same.merge(name + "\n" + kind(result), 1, Integer::sum) >= SAME | any.merge(name, 1, Integer::sum) >= ANY) tool = name;
    }

    /** What to answer instead of doing the step, or null when it may go on. */
    String stop(String name) {
        if (STILL.contains(name)) return null;
        if (tool.isEmpty() && loops >= LOOPS) {
            if (!SCREEN.contains(name) && laps < LAPS) { loops = refused = 0; laps++; return null; }
            refused++;
            return "Refused: the same steps were repeated without result. This way does not work: leave it. " + (laps < LAPS ? "Go on with the next part of the request in another app or with another tool, or call" : "Call")
                + " finish with success=false and say what is missing.";
        }
        if (tool.isEmpty()) return null;
        refused++;
        if (denied >= 2) return "Refused: this is protected, and looking for another way around it is not allowed. Call finish with success=false and tell the user that it is protected.";
        return "Refused: " + tool + " has failed several times for this request, so no more routes are tried. Call ask_user: say in one sentence what does not work and ask how to go on. Or call finish with success=false.";
    }

    /** The AI ignores the refusal. */
    boolean hopeless() { return refused >= 3; }

    /** The user has answered, or a new request begins. */
    void reset() { same.clear(); any.clear(); tool = ""; refused = loops = laps = denied = 0; }
}
