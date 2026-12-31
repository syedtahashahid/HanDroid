package com.phoneagent.app;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

public class App extends Application {
    private static int screens;

    /** True while one of Handroid's own pages is on the screen. */
    static boolean shown() { return screens > 0; }

    @Override public void onCreate() {
        super.onCreate();
        // The Python sandbox runs in a process that may not open any of the app's files.
        if (android.os.Process.isIsolated()) return;
        Chat.init(this);
        Quota.init(this);
        KeyFile.take(this);
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            private void count(Activity a, int by) {
                // This one is invisible and only starts a conversation.
                if (a instanceof RunActivity) return;
                screens += by;
                if (by > 0) Prefs.of(a).edit().putBoolean("bubbleAway", false).apply();
                AgentService s = AgentService.instance;
                if (s != null) s.bubble();
            }
            @Override public void onActivityStarted(Activity a) { count(a, 1); }
            @Override public void onActivityStopped(Activity a) { count(a, -1); }
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityResumed(Activity a) {}
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }
}
