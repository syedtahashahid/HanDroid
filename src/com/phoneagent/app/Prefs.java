package com.phoneagent.app;

import android.content.Context;
import android.content.SharedPreferences;

/** The user's settings. Uses the same storage as older versions, so choices are kept. */
final class Prefs {
    static final String[][] LANGUAGES = {{"English", "en-US"}, {"اردو (Urdu letters)", "ur-PK"}, {"हिन्दी (Hindi)", "hi-IN"}, {"العربية (Arabic)", "ar-SA"},
        {"Urdu + English mixed", Roman.MIXED}};
    static final String[] SAFETY = {"Ask before every step", "Ask when risky", "Show me only, never tap", "Never ask, do everything"};
    static final int EVERY = 0, RISKY = 1, SHOW = 2, NEVER = 3;

    static SharedPreferences of(Context c) { return c.getSharedPreferences("MainActivity", Context.MODE_PRIVATE); }

    static Provider provider(Context c) { return Provider.values()[Math.min(of(c).getInt("provider", 0), Provider.values().length - 1)]; }
    static int language(Context c) { return Math.min(of(c).getInt("language", 0), LANGUAGES.length - 1); }
    static int safety(Context c) { return of(c).getInt("safety", RISKY); }
    /** Saves the safety level. Switching off all questions is confirmed once, because nothing is asked afterwards. */
    static void setSafety(android.app.Activity a, int level, Runnable then) {
        Runnable save = () -> { of(a).edit().putInt("safety", level).apply(); then.run(); };
        if (level != NEVER || safety(a) == NEVER) { save.run(); return; }
        new android.app.AlertDialog.Builder(a).setTitle("Never ask?")
            .setMessage("Handroid will open apps, read files, send messages, make calls, buy and delete without asking you first. Mistakes cannot always be undone.\n\n"
                + "Banking apps, phone settings and apps you excluded stay blocked, and you still type passwords yourself. Volume Down stops it at any time.")
            .setPositiveButton("Never ask", (d, w) -> save.run()).setNegativeButton("Cancel", null).show();
    }
    /** In no-questions mode: still ask before paying and deleting. */
    static boolean keepAsking(Context c) { return of(c).getBoolean("keep_asking", false); }
    /** Messages and calls per day without asking. 0 means no limit. */
    static int contactLimit(Context c) { return of(c).getInt("contact_limit", 20); }
    /** Other services may answer when the main one is busy. OpenRouter's free models may learn from what they get, so for text it needs its own switch. */
    static boolean helper(Context c, Provider p) { return of(c).getBoolean("helpers", true) && (p != Provider.OPENROUTER || of(c).getBoolean("router_text", false)); }
    /** Names and words the user often says, separated by commas. */
    static String words(Context c) { return of(c).getString("words", ""); }

    static boolean plan(Context c) { return of(c).getBoolean("plan", false); }
    static boolean fast(Context c) { return of(c).getBoolean("fast", false); }
    static boolean pictures(Context c) { return of(c).getBoolean("pictures", true); }

    /** The service that looks at pictures, when it is another one than the AI service. Null means the same service. */
    static Provider eyes(Context c) {
        String n = of(c).getString("eyes", "");
        for (Provider p : Provider.values()) if (p.name().equals(n) && p != provider(c)) return p;
        return null;
    }

    /** The user's app for each kind of task: task to package. Tasks without a choice are missing. */
    static java.util.Map<String, String> taskApps(Context c) {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (String t : TaskApps.TASKS) { String p = of(c).getString("app_" + t, null); if (p != null) m.put(t, p); }
        return m;
    }

    /** Everything a session needs, or null when no key is saved. */
    static AgentLoop.Options options(Context c) {
        AgentLoop.Options o = new AgentLoop.Options();
        o.provider = provider(c);
        o.key = KeyStoreBox.load(c, o.provider);
        if (o.key == null) return null;
        o.language = LANGUAGES[language(c)][1];
        o.safety = safety(c);
        o.planFirst = plan(c) && o.safety != NEVER;
        o.fast = fast(c);
        o.pictures = pictures(c);
        return o;
    }
}
