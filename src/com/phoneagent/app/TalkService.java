package com.phoneagent.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.IBinder;

/** Shows the "listening" notification that Android requires while the microphone is used over other apps. */
public class TalkService extends Service {
    private static final String STOP = "stop";
    private static Runnable onReady;

    /** Must be called while the app is on screen. "ready" runs once the microphone may be used. */
    static void begin(Context c, Runnable ready) {
        onReady = ready;
        c.startForegroundService(new Intent(c, TalkService.class));
    }

    /** Keeps the notification honest about whether the microphone is in use. */
    static void listening(Context c, boolean on) {
        c.getSystemService(NotificationManager.class).notify(1, note(c, on));
    }

    private static Notification note(Context c, boolean on) {
        PendingIntent stop = PendingIntent.getService(c, 1, new Intent(c, TalkService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(c, "talk").setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(on ? "Handroid is listening" : "Handroid is ready")
            .setContentText(on ? "The microphone is on." : "The microphone is off. Tap the bubble to talk.").setOngoing(true)
            .addAction(new Notification.Action.Builder(Icon.createWithResource(c, android.R.drawable.ic_media_pause), "Stop", stop).build()).build();
    }

    static void end(Context c) { c.stopService(new Intent(c, TalkService.class)); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && STOP.equals(i.getAction())) {
            AgentService s = AgentService.instance;
            if (s != null) s.stopTask("Stop in the notification");
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("talk", "Listening", NotificationManager.IMPORTANCE_LOW));
        try {
            startForeground(1, note(this, true), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } catch (RuntimeException e) {
            Chat.note("Android did not allow the microphone: " + e.getMessage());
            stopSelf();
            return START_NOT_STICKY;
        }
        Runnable r = onReady;
        onReady = null;
        if (r != null) r.run(); else stopSelf();
        return START_NOT_STICKY;
    }
}
