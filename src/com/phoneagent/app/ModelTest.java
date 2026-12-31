package com.phoneagent.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.Base64;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** Checks each model of a service with a drawn picture, never the user's screen. The fastest accurate one is used first. */
final class ModelTest {
    private static final int X = 700, Y = 300;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("models", Context.MODE_PRIVATE); }

    /** Models to try, starting with the winner of the last test. */
    static String[] order(Context c, Provider p) {
        List<String> all = new ArrayList<>(List.of(p.models));
        String best = prefs(c).getString(p.name(), "");
        // The later models are weaker, so they lead only after winning the test.
        if (all.indexOf(best) >= 2 && !best.equals(prefs(c).getString(p.name() + "_tested", ""))) best = "";
        if (all.remove(best)) all.add(0, best);
        return all.toArray(new String[0]);
    }

    private static String slot(Provider p, boolean pictures) { return p.name() + (pictures ? "_picture" : ""); }

    /** The model that passed the picture test, or null. */
    static String pictureModel(Context c, Provider p) { return prefs(c).getString(slot(p, true), null); }

    /** Tries this model first from now on, because it answered when the usual one did not. */
    static void prefer(Context c, Provider p, String model) { prefs(c).edit().putString(slot(p, false), model).apply(); }

    private static String picture() {
        Bitmap b = Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.WHITE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.rgb(190, 40, 40));
        c.drawRect(60, 800, 220, 880, p);
        p.setColor(Color.rgb(20, 140, 60));
        c.drawRect(298, 320, 458, 400, p);
        p.setColor(Color.WHITE);
        p.setTextSize(34);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText("Stop", 140, 852, p);
        c.drawText("Go", 378, 372, p);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 85, o);
        return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }

    /** "out" gets each result line, on any thread. */
    static void run(Context c, Provider p, String key, boolean pictures, Consumer<String> out) {
        Consumer<String> say = s -> { Chat.log(s); out.accept(s); };
        say.accept("Testing " + p.models.length + " " + p.company + " model(s) " + (pictures ? "with a picture" : "with text only") + ", up to 45 seconds…");
        prefs(c).edit().remove(slot(p, pictures)).apply();
        List<Thread> threads = new ArrayList<>();
        List<Object[]> good = Collections.synchronizedList(new ArrayList<>());
        String jpeg = picture();
        for (String model : p.models) {
            Thread t = new Thread(() -> {
                long began = System.currentTimeMillis();
                String result;
                try {
                    JSONArray content = !pictures ? new JSONArray().put(new JSONObject().put("type", "text").put("text",
                        "Elements:\n[0] Button \"Stop\" @259,700 clickable\n[1] Button \"Go\" @700,300 clickable\n"
                        + "Use the tap tool with an element number to tap Go.")) : new JSONArray()
                        .put(new JSONObject().put("type", "text").put("text", "This picture is a phone screen. Use the tap tool with x and y, "
                            + "integers 0-999 across the full width and height, to tap the centre of the green Go button."))
                        .put(new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", "data:image/jpeg;base64," + jpeg)));
                    JSONObject m = new ModelApi(p, key, s -> { }, new String[] {model}, 1)
                        .chat(new JSONArray().put(new JSONObject().put("role", "user").put("content", content)), AgentLoop.tools(false, false, false));
                    double secs = (System.currentTimeMillis() - began) / 1000.0;
                    JSONArray calls = m.optJSONArray("tool_calls");
                    if (calls == null || calls.length() == 0) {
                        result = "replied without using a tool";
                    } else {
                        JSONObject f = calls.getJSONObject(0).getJSONObject("function");
                        JSONObject a = new JSONObject(f.getString("arguments"));
                        int x = a.optInt("x", -1), y = a.optInt("y", -1), el = a.optInt("element", -1);
                        boolean hit = f.getString("name").equals("tap")
                            && (pictures ? Math.abs(x - X) < 140 && Math.abs(y - Y) < 30 : el == 1);
                        result = (hit ? "OK" : "MISSED") + ", " + f.getString("name") + (pictures ? " " + x + "," + y + " (target " + X + "," + Y + ")" : " element " + el + " (target 1)");
                        if (hit) good.add(new Object[] {secs, model});
                    }
                } catch (Exception e) {
                    result = "failed: " + e.getMessage();
                }
                String line = model.substring(model.indexOf('/') + 1) + ": " + result + ", "
                    + (System.currentTimeMillis() - began) / 100 / 10.0 + " s";
                Log.w("PhoneAgent", "test " + line);
                say.accept(line);
            });
            threads.add(t);
            t.start();
        }
        // The services that look at pictures while a task runs, asked the same way as there.
        String[] seen = {null};
        if (pictures) for (Provider q : new Provider[] {Provider.CLOUDFLARE, Provider.OPENROUTER}) {
            String k = q == p || q.eyes() == null ? null : KeyStoreBox.load(c, q);
            if (k == null) continue;
            Thread t = new Thread(() -> {
                long began = System.currentTimeMillis();
                String result;
                try {
                    String r = new ModelApi(q, k, s -> { }, new String[] {q.eyes()}, 1).chat(new JSONArray().put(new JSONObject().put("role", "user").put("content", new JSONArray()
                        .put(new JSONObject().put("type", "text").put("text", "This is a phone screen. Reply only with x,y as integers 0-999: the centre of the green Go button."))
                        .put(new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", "data:image/jpeg;base64," + jpeg))))), new JSONArray()).optString("content");
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})\\D+(\\d{1,3})").matcher(r);
                    boolean hit = m.find() && Math.abs(Integer.parseInt(m.group(1)) - X) < 140 && Math.abs(Integer.parseInt(m.group(2)) - Y) < 30;
                    result = (hit ? "OK" : "MISSED") + ", " + r.trim() + " (target " + X + "," + Y + ")";
                    if (hit) synchronized (seen) { if (seen[0] == null || q == Provider.CLOUDFLARE) seen[0] = q.company; }
                } catch (Exception e) { result = "failed: " + e.getMessage(); }
                String line = q.company + ": " + result + ", " + (System.currentTimeMillis() - began) / 100 / 10.0 + " s";
                Log.w("PhoneAgent", "test " + line);
                say.accept(line);
            });
            threads.add(t);
            t.start();
        }
        new Thread(() -> {
            try { for (Thread t : threads) t.join(); } catch (InterruptedException e) { return; }
            good.sort((a, b) -> Double.compare((Double) a[0], (Double) b[0]));
            if (!good.isEmpty()) prefs(c).edit().putString(slot(p, pictures), (String) good.get(0)[1])
                .putString(pictures ? "picture_tested" : p.name() + "_tested", (String) good.get(0)[1]).apply();
            String end = good.isEmpty() ? seen[0] != null ? "Pictures work, with " + seen[0] + "." : "No model passed the test." : "Will use first: " + good.get(0)[1];
            Log.w("PhoneAgent", "test " + end);
            say.accept(end);
        }).start();
    }
}
