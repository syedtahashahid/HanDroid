package com.phoneagent.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** "When this happens, do that". Like a scheduled task it only offers itself: the user taps to start, so a message from a stranger can never start anything. */
final class Rules {
    private Rules() {}

    static final String[] KINDS = {"message_from", "app_notification", "charger_connected", "charger_disconnected"};
    private static final Map<Integer, Long> LAST = new HashMap<>();

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("rules", Context.MODE_PRIVATE); }

    static synchronized JSONArray all(Context c) {
        try { return new JSONArray(prefs(c).getString("items", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    static synchronized void add(Context c, String when, String who, String task) throws JSONException {
        int id = prefs(c).getInt("next", 1);
        JSONArray a = all(c).put(new JSONObject().put("id", id).put("when", when).put("who", who).put("task", task));
        prefs(c).edit().putInt("next", id + 1).putString("items", a.toString()).apply();
    }

    static synchronized void remove(Context c, int id) throws JSONException {
        JSONArray a = all(c), b = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getInt("id") != id) b.put(a.get(i));
        prefs(c).edit().putString("items", b.toString()).apply();
    }

    static String describe(JSONObject o) {
        String who = o.optString("who");
        switch (o.optString("when")) {
            case "message_from": return "When " + who + " sends a message";
            case "app_notification": return "When " + who + " shows a notification";
            case "charger_connected": return "When the charger is plugged in";
            default: return "When the charger is unplugged";
        }
    }

    /** Something happened. "who" is the sender's or app's name, or empty. */
    static synchronized void happened(Context c, String when, String who) {
        JSONArray a = all(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || !o.optString("when").equals(when)) continue;
            String want = o.optString("who").toLowerCase(Locale.ROOT).trim();
            if (!want.isEmpty() && !(" " + who.toLowerCase(Locale.ROOT) + " ").contains(" " + want + " ")) continue;
            int id = o.optInt("id");
            long now = System.currentTimeMillis();
            // A chat of many messages reminds once.
            if (now - LAST.getOrDefault(id, 0L) < 600000) continue;
            LAST.put(id, now);
            NotificationManager m = c.getSystemService(NotificationManager.class);
            m.createNotificationChannel(new NotificationChannel("due", "Scheduled tasks", NotificationManager.IMPORTANCE_HIGH));
            PendingIntent run = PendingIntent.getActivity(c, 50000 + id, new Intent(c, RunActivity.class).setAction("run").putExtra("task", o.optString("task"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            m.notify(50000 + id, new Notification.Builder(c, "due").setSmallIcon(R.drawable.ic_hand).setContentTitle(o.optString("task"))
                .setContentText(describe(o) + ". Tap to start").setContentIntent(run).setAutoCancel(true).build());
        }
    }
}
