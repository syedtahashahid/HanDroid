package com.phoneagent.app;

import android.content.Context;
import android.content.SharedPreferences;

/** The user's settings. Uses the same storage as older versions, so choices are kept. */
final class Prefs {
    static final String[][] LANGUAGES = {{"English", "en-US"}, {"اردو (Urdu letters)", "ur-PK"}, {"हिन्दी (Hindi)", "hi-IN"}, {"العربية (Arabic)", "ar-SA"},
        {"Urdu + English mixed", Roman.MIXED}};
    static final String[] SAFETY = {"Ask before every step", "Ask when risky", "Show me only, never tap"};
    static final int EVERY = 0, RISKY = 1, SHOW = 2;

    static SharedPreferences of(Context c) { return c.getSharedPreferences("MainActivity", Context.MODE_PRIVATE); }

    static Provider provider(Context c) { return Provider.values()[Math.min(of(c).getInt("provider", 0), Provider.values().length - 1)]; }
    static int language(Context c) { return Math.min(of(c).getInt("language", 0), LANGUAGES.length - 1); }
    static int safety(Context c) { return of(c).getInt("safety", RISKY); }
    static boolean plan(Context c) { return of(c).getBoolean("plan", false); }
    static boolean fast(Context c) { return of(c).getBoolean("fast", false); }
    static boolean pictures(Context c) { return of(c).getBoolean("pictures", true); }

    /** Everything a session needs, or null when no key is saved. */
    static AgentLoop.Options options(Context c) {
        AgentLoop.Options o = new AgentLoop.Options();
        o.provider = provider(c);
        o.key = KeyStoreBox.load(c, o.provider);
        if (o.key == null) return null;
        o.language = LANGUAGES[language(c)][1];
        o.safety = safety(c);
        o.planFirst = plan(c);
        o.fast = fast(c);
        o.pictures = pictures(c);
        return o;
    }
}
