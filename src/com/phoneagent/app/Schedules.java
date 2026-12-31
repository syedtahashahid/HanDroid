package com.phoneagent.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Tasks for later. When one is due it shows a notification; the user taps it to start, because the phone must be unlocked. */
public class Schedules extends BroadcastReceiver {
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("schedules", Context.MODE_PRIVATE); }

    static synchronized JSONArray all(Context c) {
        try { return new JSONArray(prefs(c).getString("items", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    private static void save(Context c, JSONArray a) { prefs(c).edit().putString("items", a.toString()).apply(); }

    /** "day" may be null. Adds a task and returns when it is due first. */
    static synchronized String add(Context c, String task, LocalTime at, String repeat, DayOfWeek day) throws JSONException {
        LocalDateTime now = LocalDateTime.now();
        // Without a day, a weekly task keeps the day of its first run.
        LocalDateTime due = day != null && !repeat.equals(Times.WEEKDAYS) && !repeat.equals(Times.DAILY) ? Times.next(now, at, Times.WEEKLY, day)
            : Times.next(now, at, repeat.equals(Times.WEEKLY) ? Times.ONCE : repeat, null);
        int id = prefs(c).getInt("next", 1);
        prefs(c).edit().putInt("next", id + 1).apply();
        JSONObject o = new JSONObject().put("id", id).put("task", task).put("time", at.toString()).put("repeat", repeat)
            .put("day", due.getDayOfWeek().getValue()).put("due", millis(due));
        save(c, all(c).put(o));
        arm(c, o);
        return describe(o);
    }

    static synchronized void remove(Context c, int id) throws JSONException {
        JSONArray a = all(c), b = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getInt("id") != id) b.put(a.get(i));
        save(c, b);
        c.getSystemService(AlarmManager.class).cancel(alarm(c, id));
    }

    /** Without this permission Android may be some minutes late. */
    static boolean exact(Context c) { return android.os.Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms(); }

    static boolean canNotify(Context c) { return c.getSystemService(NotificationManager.class).areNotificationsEnabled(); }

    static String describe(JSONObject o) {
        LocalDateTime d = LocalDateTime.ofInstant(Instant.ofEpochMilli(o.optLong("due")), ZoneId.systemDefault());
        String r = o.optString("repeat");
        return d.format(DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH)) + (r.equals(Times.ONCE) ? "" : ", " + r);
    }

    private static long millis(LocalDateTime t) { return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); }

    private static PendingIntent alarm(Context c, int id) {
        return PendingIntent.getBroadcast(c, id, new Intent(c, Schedules.class).setAction("due").putExtra("id", id), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void arm(Context c, JSONObject o) {
        // Exact alarms need an extra permission. A few minutes' delay is fine for a reminder.
        AlarmManager m = c.getSystemService(AlarmManager.class);
        if (exact(c)) m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, o.optLong("due"), alarm(c, o.optInt("id")));
        else m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, o.optLong("due"), alarm(c, o.optInt("id")));
    }

    /** Alarms are lost on restart and update, so they are set again. */
    static synchronized void armAll(Context c) {
        JSONArray a = all(c);
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) arm(c, a.optJSONObject(i));
    }

    @Override public void onReceive(Context c, Intent i) {
        if (!"due".equals(i.getAction())) { armAll(c); AlwaysService.start(c); return; }
        try { fire(c, i.getIntExtra("id", -1)); } catch (JSONException e) { /* A damaged entry is skipped. */ }
    }

    private static synchronized void fire(Context c, int id) throws JSONException {
        JSONArray a = all(c), b = new JSONArray();
        String task = null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            if (o.getInt("id") != id) { b.put(o); continue; }
            task = o.getString("task");
            if (o.getString("repeat").equals(Times.ONCE)) continue;
            o.put("due", millis(Times.next(LocalDateTime.now(), LocalTime.parse(o.getString("time")), o.getString("repeat"), DayOfWeek.of(o.getInt("day")))));
            b.put(o);
            arm(c, o);
        }
        save(c, b);
        if (task == null) return;
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("due", "Scheduled tasks", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent run = PendingIntent.getActivity(c, id, new Intent(c, RunActivity.class).setAction("run").putExtra("task", task)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        m.notify(1000 + id, new Notification.Builder(c, "due").setSmallIcon(R.drawable.ic_hand).setContentTitle("Time for: " + task)
            .setContentText("Tap to start").setContentIntent(run).setAutoCancel(true).build());
    }
}
