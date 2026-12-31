package com.phoneagent.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** The chat: what was said, a card for each task, and the box to talk or type. */
public class MainActivity extends Activity {
    private static final int PICK = 7, SHOWN = 80;
    private static final String[] IDEAS = {"Open Clock and set an alarm for 7 am", "Find a short science video on YouTube",
        "Every weekday at 8, tell me the weather"};
    private final Handler main = new Handler(Looper.getMainLooper());
    private Ui ui;
    private LinearLayout list, setup, attached;
    private ScrollView scroll;
    private TextView title, safety, plan;
    private ImageView word;
    private EditText box;
    private ImageView go, mic;
    /** What a spoken conversation is doing, while it stays in the app. */
    private LinearLayout live;
    private TextView liveText;
    private String picture;
    private final Set<String> opened = new HashSet<>();
    private final Runnable later = this::draw;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        LinearLayout v = ui.column();
        v.setBackgroundColor(ui.back);
        v.setFocusableInTouchMode(true); // Keeps the text box from opening the keyboard at once.
        v.addView(header());
        setup = ui.column();
        LinearLayout.LayoutParams sp = ui.wide(4);
        sp.leftMargin = sp.rightMargin = ui.dp(12);
        v.addView(setup, sp);
        list = ui.column();
        list.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(20));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(list);
        v.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        v.addView(composer());
        setContentView(v);
        colourBars(this, ui);
        listen = b == null && fromIcon(getIntent());
        if (b == null && !Starter.setUp(this) && !Prefs.of(this).getBoolean("welcomed", false)) {
            Prefs.of(this).edit().putBoolean("welcomed", true).apply();
            page("setup");
        }
    }

    static void colourBars(Activity a, Ui ui) {
        a.getWindow().setStatusBarColor(ui.back);
        a.getWindow().setNavigationBarColor(ui.back);
        int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        android.view.WindowInsetsController c = a.getWindow().getInsetsController();
        if (c != null) c.setSystemBarsAppearance(android.graphics.Color.luminance(ui.back) > 0.5f ? light : 0, light);
    }

    private void page(String name) { startActivity(new Intent(this, PageActivity.class).setAction(name)); }

    private View header() {
        LinearLayout h = ui.row();
        h.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        h.addView(ui.icon(R.drawable.ic_menu, "Chats", ui.text, ui.back, 48, () -> page("chats")));
        title = ui.text("", 18, ui.text);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams p = Ui.rest();
        p.leftMargin = ui.dp(4);
        h.addView(title, p);
        word = new ImageView(this);
        word.setImageResource(R.drawable.wordmark);
        word.setScaleType(ImageView.ScaleType.FIT_START);
        word.setContentDescription("Handroid");
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, ui.dp(22), 1);
        wp.leftMargin = ui.dp(4);
        h.addView(word, wp);
        h.addView(ui.icon(R.drawable.ic_add, "New chat", ui.text, ui.back, 48, () -> {
            if (!Chat.startNew()) Toast.makeText(this, "Stop the running task first", Toast.LENGTH_SHORT).show();
        }));
        h.addView(ui.icon(R.drawable.ic_settings, "Settings", ui.text, ui.back, 48, () -> page("settings")));
        return h;
    }

    private TextView chip(Runnable tap) {
        TextView t = ui.text("", 13, ui.soft);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(36));
        t.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        t.setOnClickListener(v -> tap.run());
        return t;
    }

    private View composer() {
        LinearLayout c = ui.column();
        c.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(10));
        live = ui.row();
        live.setVisibility(View.GONE);
        live.setBackground(ui.shape(ui.card, 18));
        live.setPadding(ui.dp(16), ui.dp(6), ui.dp(6), ui.dp(6));
        liveText = ui.text("", 15, ui.text);
        liveText.setMaxLines(3);
        live.addView(liveText, Ui.rest());
        live.addView(ui.button("End", false, () -> { AgentService s = AgentService.instance; if (s != null) s.stopTask("End in the chat"); }));
        c.addView(live, ui.wide(0));
        LinearLayout chips = ui.row();
        safety = chip(() -> new AlertDialog.Builder(this).setTitle("Safety").setSingleChoiceItems(Prefs.SAFETY, Prefs.safety(this), (d, i) -> {
            d.dismiss();
            Prefs.setSafety(this, i, this::chips);
        }).setNegativeButton("Cancel", null).show());
        plan = chip(() -> { Prefs.of(this).edit().putBoolean("plan", !Prefs.plan(this)).apply(); chips(); });
        chips.addView(safety);
        chips.addView(plan, ui.beside(8));
        c.addView(chips, ui.wide(6));
        attached = ui.row();
        attached.setVisibility(View.GONE);
        attached.addView(ui.text("Picture added", 14, ui.text), Ui.rest());
        attached.addView(ui.button("Remove", false, () -> attach(null)));
        c.addView(attached, ui.wide(6));
        LinearLayout r = ui.row();
        r.addView(ui.icon(R.drawable.ic_image, "Add a picture", ui.soft, ui.back, 48, this::pick));
        box = new EditText(this);
        box.setHint(Urdu.of(this, "Type a task"));
        box.setHintTextColor(ui.soft);
        box.setTextColor(ui.text);
        box.setTextSize(16);
        box.setMaxLines(5);
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        box.setBackground(ui.shape(ui.card, 24));
        box.setPadding(ui.dp(18), ui.dp(13), ui.dp(18), ui.dp(13));
        r.addView(box, Ui.rest());
        FrameLayout f = new FrameLayout(this);
        mic = ui.icon(R.drawable.ic_mic, "Talk", ui.onAccent, ui.accent, 64, () -> Starter.talk(this, () -> { }));
        go = ui.icon(R.drawable.ic_send, "Send", ui.onAccent, ui.accent, 64, this::send);
        f.addView(mic, new FrameLayout.LayoutParams(ui.dp(64), ui.dp(64)));
        f.addView(go, new FrameLayout.LayoutParams(ui.dp(64), ui.dp(64)));
        go.setVisibility(View.GONE);
        r.addView(f, ui.beside(10));
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable e) {
                boolean words = !e.toString().trim().isEmpty();
                go.setVisibility(words ? View.VISIBLE : View.GONE);
                mic.setVisibility(words ? View.GONE : View.VISIBLE);
            }
        });
        c.addView(r, ui.wide(8));
        return c;
    }

    private void chips() {
        int s = Prefs.safety(this);
        safety.setText(Prefs.SAFETY[s]);
        safety.setBackground(ui.pressable(s == Prefs.NEVER ? ui.accent : ui.raised, 18));
        safety.setTextColor(s == Prefs.NEVER ? ui.onAccent : ui.text);
        boolean on = Prefs.plan(this);
        plan.setText(on ? "✓ Plan first" : "Plan first");
        plan.setContentDescription("Plan first, " + (on ? "on" : "off"));
        plan.setTextColor(on ? ui.onAccent : ui.text);
        plan.setBackground(ui.pressable(on ? ui.accent : ui.raised, 18));
    }

    private void send() {
        String t = box.getText().toString().trim();
        AgentService now = AgentService.instance;
        if (!t.isEmpty() && picture == null && now != null && now.tell(t)) { box.setText(""); return; }
        if (t.isEmpty() || !Starter.run(this, t, picture, null)) return;
        box.setText("");
        attach(null);
    }

    // ---- Picture ----

    private void pick() {
        Provider p = Prefs.provider(this);
        if (p == Provider.NVIDIA && ModelTest.pictureModel(this, p) == null && KeyStoreBox.load(this, Provider.CLOUDFLARE) == null) {
            new AlertDialog.Builder(this).setTitle("Pictures are not available yet")
                .setMessage("NVIDIA's models do not see pictures now. Add a free Cloudflare key in Settings, Backup services.")
                .setPositiveButton("Open Settings", (d, w) -> page("settings")).setNegativeButton("Close", null).show();
            return;
        }
        startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), PICK);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (code != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        new Thread(() -> {
            String p = null;
            try {
                // Saved again as a small JPEG, which also drops the place and time stored in photos.
                Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), u), (d, info, s) -> {
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    float k = Math.min(1f, 1280f / Math.max(info.getSize().getWidth(), info.getSize().getHeight()));
                    d.setTargetSize(Math.max(1, Math.round(info.getSize().getWidth() * k)), Math.max(1, Math.round(info.getSize().getHeight() * k)));
                });
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.JPEG, 80, o);
                p = Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
            } catch (IOException | RuntimeException e) { Chat.log("Picture: " + e.getMessage()); }
            String done = p;
            main.post(() -> {
                if (done == null) Toast.makeText(this, "This picture could not be opened", Toast.LENGTH_SHORT).show();
                attach(done);
            });
        }).start();
    }

    private void attach(String p) {
        picture = p;
        attached.setVisibility(p == null ? View.GONE : View.VISIBLE);
    }

    // ---- Messages ----

    @Override protected void onResume() {
        super.onResume();
        Chat.listener = this::changed;
        // Files may have been changed or deleted in another app meanwhile.
        lastDrawn = "";
        changed();
        AlwaysService.start(this);
        if (listen) { listen = false; listenUntil = android.os.SystemClock.uptimeMillis() + 4000; main.postDelayed(this::listen, 250); }
    }

    /** The user has just tapped the app's icon, which also starts listening. */
    private boolean listen;
    private long listenUntil;

    private static boolean fromIcon(Intent i) {
        return i != null && Intent.ACTION_MAIN.equals(i.getAction()) && i.hasCategory(Intent.CATEGORY_LAUNCHER) && (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0;
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        listen = fromIcon(i);
    }

    private void listen() {
        if (Chat.listener == null || !Prefs.of(this).getBoolean("listen", true) || !box.getText().toString().trim().isEmpty() || picture != null) return;
        AgentService s = AgentService.instance;
        // Accessibility connects a moment after the app was started.
        if (s == null) { if (android.os.SystemClock.uptimeMillis() < listenUntil) main.postDelayed(this::listen, 300); return; }
        if (Starter.setUp(this) && (!s.running() || s.resting())) Starter.talk(this, () -> { });
    }

    @Override protected void onStart() {
        super.onStart();
        if (AgentService.instance != null) AgentService.instance.inChat(true);
    }

    @Override protected void onStop() {
        if (AgentService.instance != null) AgentService.instance.inChat(false);
        super.onStop();
    }

    @Override protected void onPause() {
        Chat.listener = null;
        main.removeCallbacks(later);
        super.onPause();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) Starter.talk(this, () -> { });
        else Toast.makeText(this, "Talking needs the microphone. You can still type.", Toast.LENGTH_LONG).show();
    }

    private void changed() {
        draw();
        // Accessibility connects a moment after the app opens, and a session ends a moment after its last message.
        main.removeCallbacks(later);
        main.postDelayed(later, 900);
    }

    private String lastDrawn = "";

    private void draw() {
        chips();
        String talk = Chat.live;
        live.setVisibility(talk == null ? View.GONE : View.VISIBLE);
        if (talk != null) liveText.setText(talk);
        boolean ok = Starter.setUp(this);
        setup.removeAllViews();
        if (!ok) {
            LinearLayout c = ui.card();
            c.addView(ui.text(Starter.stopped(this) ? "Android stopped Handroid's accessibility service. If it does not come back within 15 seconds, finish setup again."
                : AgentService.instance == null ? "Handroid cannot see the screen yet." : "Add your API key to start.", 15, ui.text));
            c.addView(ui.button("Finish setup", true, () -> page("setup")), ui.wide(10));
            setup.addView(c);
        }
        JSONArray items = Chat.items();
        String now = Chat.id() + items + opened;
        if (now.equals(lastDrawn)) return;
        lastDrawn = now;
        title.setText(items.length() == 0 ? "" : Chat.title());
        title.setVisibility(items.length() == 0 ? View.GONE : View.VISIBLE);
        word.setVisibility(items.length() == 0 ? View.VISIBLE : View.GONE);
        boolean atEnd = !scroll.canScrollVertically(1);
        list.removeAllViews();
        if (items.length() == 0) empty();
        int from = Math.max(0, items.length() - SHOWN);
        if (from > 0) list.addView(ui.text(from + " older messages are not shown", 13, ui.soft));
        for (int i = from; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            switch (o.optString("t")) {
                case "user": bubble(o.optString("text"), true); break;
                case "agent": bubble(o.optString("text"), false); break;
                case "task": task(o); break;
                default:
                    TextView n = ui.text(o.optString("text"), 13, ui.soft);
                    n.setGravity(Gravity.CENTER);
                    list.addView(n, ui.wide(12));
            }
        }
        if (atEnd) scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void empty() {
        View space = new View(this);
        list.addView(space, new LinearLayout.LayoutParams(-1, 0, 1));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo_round);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(112), ui.dp(112));
        lp.bottomMargin = ui.dp(20);
        list.addView(logo, lp);
        TextView t = ui.text(Urdu.of(this, "What should I do on your phone?"), 24, ui.text);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        list.addView(t);
        list.addView(ui.text(Urdu.of(this, "Tap the microphone and talk, or type. Touch the screen at any time to take over."), 15, ui.soft), ui.wide(6));
        for (String s : IDEAS) {
            TextView b = ui.text(s, 15, ui.text);
            b.setPadding(ui.dp(16), ui.dp(13), ui.dp(16), ui.dp(13));
            b.setBackground(ui.pressable(ui.card, 16));
            b.setOnClickListener(v -> { box.setText(s); box.setSelection(s.length()); });
            list.addView(b, ui.wide(10));
        }
    }

    private void bubble(String s, boolean mine) {
        TextView t = ui.text(s, 16, mine ? ui.onMine : ui.text);
        t.setTextIsSelectable(true);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.topMargin = ui.dp(12);
        if (mine) {
            t.setBackground(ui.shape(ui.mine, 18));
            t.setPadding(ui.dp(15), ui.dp(10), ui.dp(15), ui.dp(10));
            p.gravity = Gravity.END;
            p.leftMargin = ui.dp(48);
        } else p.rightMargin = ui.dp(24);
        list.addView(t, p);
    }

    private static String time(long ms) { return ms < 60000 ? Math.max(1, ms / 1000) + " s" : ms / 60000 + " min " + ms / 1000 % 60 + " s"; }

    private void task(JSONObject o) {
        String status = o.optString("status"), result = o.optString("result"), id = o.optString("time");
        JSONArray steps = o.optJSONArray("steps"), todo = o.optJSONArray("todo");
        int n = steps == null ? 0 : steps.length();
        boolean running = status.equals("running"), good = status.equals("done") || status.equals("answered");
        LinearLayout c = ui.card();
        LinearLayout head = ui.row();
        TextView s = ui.text(running ? "Working…" : good ? "✓  Done" : status.equals("stopped") ? "Stopped" : status.equals("interrupted") ? "Interrupted" : "Not finished",
            15, running ? ui.accent : good ? ui.good : status.equals("failed") ? ui.bad : ui.soft);
        s.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(s, Ui.rest());
        head.addView(ui.text((n == 1 ? "1 step" : n + " steps") + (o.has("ms") ? "  ·  " + time(o.optLong("ms")) : ""), 13, ui.soft));
        c.addView(head);
        if (todo != null && todo.length() > 0) {
            int done = 0;
            for (int i = 0; i < todo.length(); i++) if (todo.optJSONObject(i).optString("status").equals("done")) done++;
            android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(todo.length());
            bar.setProgress(done);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.good));
            c.addView(bar, ui.wide(6));
            c.addView(ui.todo(todo));
        }
        if (!result.isEmpty()) {
            TextView r = ui.text(result, 16, ui.text);
            r.setTextIsSelectable(true);
            c.addView(r, ui.wide(6));
        }
        JSONArray files = o.optJSONArray("files");
        for (int i = 0; files != null && i < files.length(); i++) c.addView(FileCard.row(ui, new java.io.File(files.optString(i)), ui.raised), ui.wide(10));
        if (n > 0) {
            boolean open = opened.contains(id);
            TextView more = ui.text(open ? "Hide steps" : running ? steps.optString(n - 1) : "Show steps", 14, ui.accent);
            more.setMinHeight(ui.dp(40));
            more.setGravity(Gravity.CENTER_VERTICAL);
            more.setOnClickListener(v -> { if (!opened.remove(id)) opened.add(id); draw(); });
            c.addView(more, ui.wide(4));
            for (int i = 0; open && i < n; i++) {
                TextView t = ui.text(i + 1 + ".  " + steps.optString(i), 14, ui.soft);
                t.setPadding(0, ui.dp(3), 0, ui.dp(3));
                c.addView(t);
            }
        }
        LinearLayout act = ui.row();
        String request = o.optString("request");
        if (running) act.addView(ui.button("Stop", false, () -> { AgentService a = AgentService.instance; if (a != null) a.stopTask("Stop button in the app"); }));
        else {
            if (!good && n > 0) act.addView(ui.button("Continue", true, () -> Starter.run(this, request, null, soFar(o))));
            act.addView(ui.button(good ? "Do it again" : "Try again", false, () -> Starter.run(this, request, null, null)), ui.beside(!good && n > 0 ? 8 : 0));
        }
        if (!request.isEmpty() && (running || n > 0 || !good)) c.addView(act, ui.wide(8));
        list.addView(c, ui.wide(12));
    }

    /** What a cut-off task had done, for the AI. */
    private static String soFar(JSONObject o) {
        StringBuilder b = new StringBuilder("Steps already done: ");
        JSONArray steps = o.optJSONArray("steps"), todo = o.optJSONArray("todo");
        for (int i = Math.max(0, steps.length() - 15); i < steps.length(); i++) b.append(steps.optString(i)).append("; ");
        for (int i = 0; todo != null && i < todo.length(); i++) {
            JSONObject t = todo.optJSONObject(i);
            b.append(i == 0 ? "\nParts: " : "; ").append(t.optString("text")).append(" (").append(t.optString("status")).append(")");
        }
        return b.toString();
    }
}
