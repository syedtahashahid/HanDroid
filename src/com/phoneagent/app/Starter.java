package com.phoneagent.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

/** Starts conversations and typed tasks, after checking that everything needed is set up. */
final class Starter {
    private Starter() {}

    static boolean setUp(Context c) { return AgentService.instance != null && KeyStoreBox.load(c, Prefs.provider(c)) != null; }

    /** Switched on in Android's settings, but not connected: the phone closed the app and did not start its service again. */
    static boolean stopped(Context c) {
        return AgentService.instance == null && ServiceList.has(Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            c.getPackageName(), AgentService.class.getName());
    }

    /** Phones that do not start a closed app's services again until the user allows it. Apps cannot see or change that setting. */
    static boolean limitsAutoLaunch() {
        return java.util.Arrays.asList("oneplus", "oppo", "realme", "xiaomi", "vivo").contains(Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT));
    }

    private static boolean ready(Activity a, boolean talk) {
        if (!setUp(a)) {
            a.startActivity(new Intent(a, PageActivity.class).setAction("setup"));
            return false;
        }
        AgentService s = AgentService.instance;
        // A typed task may replace a conversation that is only listening.
        if (talk ? s.running() && !s.resting() && !s.ending() : s.working()) {
            Toast.makeText(a, s.working() ? "A task is already running" : "Already listening", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    /** Ends a session that only rests or listens, then runs the action. */
    static void afterResting(Runnable then) {
        AgentService s = AgentService.instance;
        if (s == null || !s.running()) { then.run(); return; }
        s.stopTask("a new session was started");
        Handler h = new Handler(Looper.getMainLooper());
        long end = android.os.SystemClock.uptimeMillis() + 3000;
        h.postDelayed(new Runnable() {
            @Override public void run() { if (s.running() && android.os.SystemClock.uptimeMillis() < end) h.postDelayed(this, 100); else then.run(); }
        }, 100);
    }

    /** False when it could not start. "done" runs once it has started. When permission is missing it asks, and the activity calls again. */
    static boolean talk(Activity a, Runnable done) {
        if (!ready(a, true)) return false;
        if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(Build.VERSION.SDK_INT >= 33 ? new String[] {Manifest.permission.RECORD_AUDIO, "android.permission.POST_NOTIFICATIONS"}
                : new String[] {Manifest.permission.RECORD_AUDIO}, 1);
            return true;
        }
        AgentLoop.Options o = Prefs.options(a);
        if (o == null) return false;
        o.voice = true;
        o.inApp = a instanceof MainActivity;
        o.stay = a.getIntent().getBooleanExtra("stay", false);
        Context app = a.getApplicationContext();
        afterResting(() -> TalkService.begin(a, () -> {
            AgentService s = AgentService.instance;
            if (s == null || !s.startTask(o)) TalkService.end(app);
            done.run();
        }));
        return true;
    }

    /** Starts a typed task. "picture" is a base64 JPEG or null; "soFar" says what a cut-off task had already done, or null. */
    static boolean run(Activity a, String task, String picture, String soFar) {
        if (!ready(a, false)) return false;
        AgentLoop.Options o = Prefs.options(a);
        if (o == null) return false;
        o.task = task;
        o.attachment = picture;
        o.soFar = soFar;
        afterResting(() -> { AgentService s = AgentService.instance; if (s != null) s.startTask(o); });
        return true;
    }
}
