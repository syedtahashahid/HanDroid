package com.phoneagent.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** Starts conversations and typed tasks, after checking that everything needed is set up. */
final class Starter {
    private Starter() {}

    static boolean setUp(Context c) { return AgentService.instance != null && KeyStoreBox.load(c, Prefs.provider(c)) != null; }

    private static boolean ready(Activity a) {
        if (!setUp(a)) {
            a.startActivity(new Intent(a, PageActivity.class).setAction("setup"));
            return false;
        }
        AgentService s = AgentService.instance;
        if (s.running() && !s.resting()) {
            Toast.makeText(a, "A task is already running", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    /** Ends a session that only rests as a bubble, then runs the action. */
    static void afterResting(Runnable then) {
        AgentService s = AgentService.instance;
        if (s == null || !s.resting()) { then.run(); return; }
        s.stopTask("a new session was started");
        new Handler(Looper.getMainLooper()).postDelayed(then, 700);
    }

    /** False when it could not start. "done" runs once it has started. When permission is missing it asks, and the activity calls again. */
    static boolean talk(Activity a, Runnable done) {
        if (!ready(a)) return false;
        if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(Build.VERSION.SDK_INT >= 33 ? new String[] {Manifest.permission.RECORD_AUDIO, "android.permission.POST_NOTIFICATIONS"}
                : new String[] {Manifest.permission.RECORD_AUDIO}, 1);
            return true;
        }
        AgentLoop.Options o = Prefs.options(a);
        if (o == null) return false;
        o.voice = true;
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
        if (!ready(a)) return false;
        AgentLoop.Options o = Prefs.options(a);
        if (o == null) return false;
        o.task = task;
        o.attachment = picture;
        o.soFar = soFar;
        afterResting(() -> { AgentService s = AgentService.instance; if (s != null) s.startTask(o); });
        return true;
    }
}
