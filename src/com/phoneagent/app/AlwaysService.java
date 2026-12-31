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
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/** Keeps the app ready in the background, with a quiet notification to start talking. The microphone stays off unless "Hey Handroid" is on. */
public class AlwaysService extends Service {
    static boolean on(Context c) { return Prefs.of(c).getBoolean("always", true); }

    static void set(Context c, boolean on) {
        Prefs.of(c).edit().putBoolean("always", on).apply();
        if (on) start(c); else c.stopService(new Intent(c, AlwaysService.class));
    }

    /** Safe to call at any time. Android may refuse from the background; then the next chance is used. */
    static void start(Context c) {
        if (!on(c)) return;
        try { c.startForegroundService(new Intent(c, AlwaysService.class)); }
        catch (RuntimeException e) { Log.w("PhoneAgent", "always on: " + e.getClass().getSimpleName()); }
    }

    private WakeWord wake;

    @Override public void onDestroy() {
        if (wake != null) wake.close();
        super.onDestroy();
    }

    /** Android allows the microphone only when the service is (re)started while the app is on screen. */
    private boolean withMicrophone(Notification n) {
        if (!WakeWord.on(this) || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        try {
            startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE | (Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0));
            return true;
        } catch (RuntimeException e) { return false; }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("always", "Always ready", NotificationManager.IMPORTANCE_MIN));
        PendingIntent talk = PendingIntent.getActivity(this, 2, new Intent(this, RunActivity.class).setAction("talk").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 3, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, "always").setSmallIcon(R.drawable.ic_hand).setContentTitle("Handroid is ready")
            .setContentText("Say \"Hey Handroid\" or tap Talk.").setContentIntent(open).setOngoing(true).setShowWhen(false)
            .addAction(new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_mic), "Talk", talk).build());
        boolean had = wake != null;
        if (withMicrophone(b.build())) {
            if (wake == null) wake = new WakeWord(this);
            return START_STICKY;
        }
        if (had && WakeWord.on(this)) return START_STICKY;
        if (had) { wake.close(); wake = null; }
        Notification n = b.setContentText(WakeWord.on(this) ? "Open Handroid once, so that it can listen for its name." : "The microphone is off until you tap Talk.").build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); else startForeground(2, n);
        } catch (RuntimeException e) {
            Log.w("PhoneAgent", "always on: " + e.getClass().getSimpleName());
            stopSelf();
            return START_NOT_STICKY;
        }
        // Android starts it again by itself after running short of memory.
        return START_STICKY;
    }
}
