package com.phoneagent.app;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Which app is used for which kind of task. No Android imports, so it runs in JVM tests. */
final class TaskApps {
    private TaskApps() {}

    static final List<String> TASKS = List.of("Drawing", "Notes", "Messages", "Email", "Music", "Videos", "Maps", "Browser", "Photos", "Calendar");
    /** Notes apps with a drawing page, best first. */
    private static final List<String> NOTES = List.of("com.coloros.note", "com.oneplus.note", "com.samsung.android.app.notes", "com.miui.notes", "com.google.android.keep", "com.microsoft.office.onenote");

    /** The package for a task: the user's choice, else a notes app for drawing and notes, else null so the AI chooses. "apps" is package to name. */
    static String pick(String task, String chosen, Map<String, String> apps) {
        if (chosen != null && apps.containsKey(chosen)) return chosen;
        if (!task.equals("Drawing") && !task.equals("Notes")) return null;
        for (String p : NOTES) if (apps.containsKey(p)) return p;
        for (Map.Entry<String, String> e : apps.entrySet()) if (e.getValue().toLowerCase(Locale.ROOT).matches(".*\\bnotes?\\b.*")) return e.getKey();
        return null;
    }

    /** One line for the AI, like "Drawing: Keep Notes; Music: Spotify", or an empty string. */
    static String line(Map<String, String> chosen, Map<String, String> apps) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String t : TASKS) { String p = pick(t, chosen.get(t), apps); if (p != null) out.put(t, t + ": " + apps.get(p).replaceAll("[;\\s]+", " ").trim()); }
        return String.join("; ", out.values());
    }
}
