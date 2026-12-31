package com.phoneagent.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.app.TimePickerDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The screens behind the chat. The intent's action names the page. */
public class PageActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private Ui ui;
    private LinearLayout body;
    private String page, search = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        page = String.valueOf(getIntent().getAction());
        LinearLayout v = ui.column();
        v.setBackgroundColor(ui.back);
        v.setFocusableInTouchMode(true);
        LinearLayout h = ui.row();
        h.setPadding(ui.dp(8), ui.dp(6), ui.dp(16), ui.dp(6));
        h.addView(ui.icon(R.drawable.ic_back, "Back", ui.text, ui.back, 48, this::finish));
        TextView t = ui.text(name(), 20, ui.text);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setAccessibilityHeading(true);
        h.addView(t, ui.beside(6));
        v.addView(h);
        if (page.equals("chats")) v.addView(searchBox());
        body = ui.column();
        body.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(32));
        ScrollView s = new ScrollView(this);
        s.addView(body);
        v.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(v);
        MainActivity.colourBars(this, ui);
    }

    private String name() {
        switch (page) {
            case "chats": return "Chats";
            case "setup": return "Set up Handroid";
            case "memory": return "Memory";
            case "schedules": return "Scheduled tasks";
            case "voice": return "My voice";
            case "access": return "Background and access";
            case "workspace": return "Workspace";
            case "stats": return "Statistics";
            case "log": return "Technical log";
            case "deeds": return "Done without asking";
            default: return "Settings";
        }
    }

    @Override protected void onResume() {
        super.onResume();
        // Chats are written in the background, so wait for the last one before listing them.
        if (page.equals("chats")) Chat.afterSaving(this::draw); else draw();
    }

    private void open(String p) { startActivity(new Intent(this, PageActivity.class).setAction(p)); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void draw() {
        body.removeAllViews();
        try {
            switch (page) {
                case "chats": chats(); break;
                case "setup": setup(); break;
                case "memory": memory(); break;
                case "schedules": schedules(); break;
                case "voice": voice(); break;
                case "access": access(); break;
                case "workspace": workspace(); break;
                case "stats": stats(); break;
                case "deeds": deeds(); break;
                case "log":
                    TextView t = ui.text(Chat.logText(), 12, ui.soft);
                    t.setTypeface(Typeface.MONOSPACE);
                    t.setTextIsSelectable(true);
                    body.addView(t);
                    break;
                default: settings();
            }
        } catch (JSONException e) { body.addView(ui.text("This page could not be read: " + e.getMessage(), 15, ui.bad)); }
    }

    // ---- Parts ----

    /** A tappable line with a title and a smaller line under it. */
    private LinearLayout item(String title, String below, Runnable tap) {
        LinearLayout l = ui.column();
        l.setBackground(ui.pressable(ui.card, 16));
        l.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        l.addView(ui.text(Urdu.of(this, title), 16, ui.text));
        if (below != null && !below.isEmpty()) {
            TextView t = ui.text(below, 14, ui.soft);
            t.setMaxLines(4);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            l.addView(t, ui.wide(2));
        }
        if (tap != null) l.setOnClickListener(v -> tap.run());
        body.addView(l, ui.wide(8));
        return l;
    }

    private void toggle(String title, String below, boolean on, Consumer<Boolean> set) {
        LinearLayout r = ui.row();
        r.setBackground(ui.pressable(ui.card, 16));
        r.setPadding(ui.dp(16), ui.dp(12), ui.dp(12), ui.dp(12));
        LinearLayout words = ui.column();
        words.addView(ui.text(Urdu.of(this, title), 16, ui.text));
        words.addView(ui.text(below, 14, ui.soft), ui.wide(2));
        r.addView(words, Ui.rest());
        Switch s = new Switch(this);
        s.setChecked(on);
        s.setContentDescription(title);
        s.setOnCheckedChangeListener((x, v) -> set.accept(v));
        r.addView(s, ui.beside(8));
        r.setOnClickListener(v -> s.toggle());
        body.addView(r, ui.wide(8));
    }

    private void choose(String title, String[] names, int now, Consumer<Integer> set) {
        new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(names, now, (d, i) -> { d.dismiss(); set.accept(i); draw(); })
            .setNegativeButton("Cancel", null).show();
    }

    private void sure(String title, String text, String yes, Runnable go) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton(yes, (d, w) -> { go.run(); draw(); }).setNegativeButton("Cancel", null).show();
    }

    private void edit(String title, String now, String hint, int type, Consumer<String> save) {
        EditText e = new EditText(this);
        e.setInputType(type);
        e.setText(now);
        e.setHint(hint);
        LinearLayout l = ui.column();
        l.setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0);
        l.addView(e);
        new AlertDialog.Builder(this).setTitle(title).setView(l).setPositiveButton("Save", (d, w) -> { save.accept(e.getText().toString().trim()); draw(); })
            .setNegativeButton("Cancel", null).show();
    }

    // ---- Chats ----

    private View searchBox() {
        EditText e = new EditText(this);
        e.setHint("Search chats");
        e.setHintTextColor(ui.soft);
        e.setTextColor(ui.text);
        e.setSingleLine();
        e.setBackground(ui.shape(ui.card, 24));
        e.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable t) { search = t.toString(); draw(); }
        });
        LinearLayout l = ui.column();
        l.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(6));
        l.addView(e);
        return l;
    }

    private void chats() {
        java.util.List<Chats.Summary> all = Chat.store().list(search);
        if (all.isEmpty()) body.addView(ui.text(search.isEmpty() ? "No chats yet. What you ask appears here." : "No chat contains \"" + search + "\".", 15, ui.soft), ui.wide(16));
        for (Chats.Summary c : all) {
            LinearLayout r = ui.row();
            r.setBackground(ui.pressable(ui.card, 16));
            r.setPadding(ui.dp(16), ui.dp(8), ui.dp(4), ui.dp(8));
            LinearLayout w = ui.column();
            TextView t = ui.text(c.title, 16, ui.text), last = ui.text(c.last, 14, ui.soft);
            for (TextView x : new TextView[] {t, last}) { x.setSingleLine(); x.setEllipsize(android.text.TextUtils.TruncateAt.END); }
            w.addView(t);
            w.addView(last);
            w.addView(ui.text(DateUtils.getRelativeTimeSpanString(c.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(), 12, ui.soft));
            r.addView(w, Ui.rest());
            r.addView(ui.icon(R.drawable.ic_more, "Options for " + c.title, ui.soft, ui.card, 44, () -> new AlertDialog.Builder(this).setTitle(c.title)
                .setItems(new String[] {"Rename", "Delete"}, (d, i) -> {
                    if (i == 0) edit("Rename chat", c.title, "Name", InputType.TYPE_CLASS_TEXT, n -> { Chat.rename(c.id, n); Chat.afterSaving(this::draw); });
                    else sure("Delete this chat?", "It cannot be brought back.", "Delete", () -> {
                        if (!Chat.delete(c.id)) toast("Stop the running task first");
                        Chat.afterSaving(this::draw);
                    });
                }).show()));
            r.setOnClickListener(v -> { if (c.id.equals(Chat.id()) || Chat.open(c.id)) finish(); else toast("Stop the running task first"); });
            body.addView(r, ui.wide(8));
        }
    }

    // ---- Setup ----

    private void step(int n, boolean ok, String title, String text, String button, Runnable go) {
        LinearLayout c = ui.card();
        TextView t = ui.text((ok ? "✓  " : n + ".  ") + Urdu.of(this, title), 17, ok ? ui.good : ui.text);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(t);
        c.addView(ui.text(text, 15, ui.soft), ui.wide(4));
        if (!ok) c.addView(ui.button(button, true, go), ui.wide(12));
        body.addView(c, ui.wide(12));
    }

    private boolean speechApp() {
        for (ResolveInfo r : getPackageManager().queryIntentServices(new Intent("android.speech.RecognitionService"), 0))
            if (r.serviceInfo.packageName.startsWith("com.google.android.")) return true;
        return false;
    }

    private void setup() {
        Provider p = Prefs.provider(this);
        boolean screen = AgentService.instance != null, ear = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
            speech = speechApp(), key = KeyStoreBox.load(this, p) != null;
        step(1, screen, "See and control the screen", Starter.stopped(this)
            ? "It is switched on, but Android stopped it. If it does not come back within 15 seconds, switch Handroid off and on again under Accessibility, then allow auto launch."
            : "Turn on Handroid under Accessibility. It reads the screen only while a task runs.", "Open accessibility settings",
            () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        step(2, ear, "Hear you", "The microphone is used only while you talk with it.", "Allow microphone",
            () -> requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 1));
        step(3, speech, "Understand speech", "Needs the free app \"Speech Recognition & Synthesis\" by Google.", "Get it from the Play Store", () -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.tts"))); }
            catch (android.content.ActivityNotFoundException e) { toast("The Play Store is not available"); }
        });
        step(4, Ear.enrolled(this), "Learn your voice", "Optional, but worth it: it then ignores other people and the TV.", "Record my voice", () -> open("voice"));
        step(5, key, "Connect the AI", "Add your " + p.company + " API key. It is stored encrypted on this phone.", "Add key", this::key);
        step(6, missing() == 0, "Stay ready in the background", "Battery, notifications, exact times and files, each with its own switch.", "Show them", () -> open("access"));
        if (Starter.limitsAutoLaunch()) {
            LinearLayout c = item("Allow auto launch", null, null);
            c.addView(ui.text("Important on this phone. Without it, swiping Handroid away in the list of recent apps stops its accessibility service, and Android then calls it malfunctioning. "
                + "Open the phone's Settings, then Apps, then Auto launch, and switch on Handroid. Handroid cannot check this for you.", 14, ui.soft), ui.wide(4));
            c.addView(ui.button("Open Settings", false, () -> startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))), ui.wide(10));
        }
        if (screen && key) body.addView(ui.button(ear && speech ? "Start using Handroid" : "Continue with typing only", ear && speech, this::finish), ui.wide(20));
        body.addView(ui.text(privacy(p), 13, ui.soft), ui.wide(20));
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (names.length > 0 && results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED && !shouldShowRequestPermissionRationale(names[0]))
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    private static String privacy(Provider p) {
        return "While a task runs, the names of your apps, your saved preferences, recent messages of the open chat, text on the screen, names of files you ask about, and pictures if switched on, are sent to "
            + p.company + "." + " When it is busy, the same goes to the backup services you added a key for. Pictures of screens may go to the picture service." + (p == Provider.GEMINI ? " On the free tier, Google may use them to improve its products." : "")
            + " So is the text of files you ask it to read. Web searches go to DuckDuckGo."
            + " When you talk, the phone's speech service may send your voice to its provider. With \"My voice\", speech is read on the phone instead."
            + " With \"Hey Handroid\" on, the phone itself listens for the name while the screen is on. That sound is not stored or sent."
            + " Close anything private first.";
    }

    private void key() {
        key(Prefs.provider(this));
    }

    private void key(Provider p) {
        if (p == Provider.CLOUDFLARE) {
            // Its address needs the account as well, so both are asked for and saved together.
            edit("Cloudflare account ID", "", "32 letters and digits", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, id -> {
                if (id.isEmpty()) return;
                main.post(() -> edit("Cloudflare API token", "", "Paste your token", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, k -> saveKey(p, id.trim().toLowerCase(java.util.Locale.ROOT) + ":" + k.trim())));
            });
            return;
        }
        edit(p.company + " API key", "", "Paste your key", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, k -> { if (!k.isEmpty()) saveKey(p, k.trim()); });
    }

    private void saveKey(Provider p, String k) {
        if (!p.accepts(k)) { toast("That does not look like a " + p.company + " key"); return; }
        try { KeyStoreBox.save(this, p, k); toast("Key saved"); draw(); } catch (Exception e) { toast("The key could not be saved"); }
    }

    /** What else the settings offer for each extra service. */
    private void helpers() {
        body.addView(ui.heading("Backup services"));
        toggle("Use them when the main one is busy", "Asked one after the other, inside their free limits", Prefs.of(this).getBoolean("helpers", true), v -> Prefs.of(this).edit().putBoolean("helpers", v).apply());
        for (Provider p : new Provider[] {Provider.GROQ, Provider.CLOUDFLARE, Provider.OPENROUTER}) {
            boolean has = KeyStoreBox.load(this, p) != null;
            String use = p == Provider.GROQ ? "Fastest, for short tasks" : p == Provider.CLOUDFLARE ? "Text and pictures" : "Pictures of games";
            item(p.toString(), use + ". " + (has ? Quota.book.left(p, System.currentTimeMillis()) + ". Key saved, tap to replace it." : "No key yet. Tap to add it."), () -> key(p));
        }
        toggle("OpenRouter for text too", "Its free models may learn from what they get, so this is off unless you want it", Prefs.of(this).getBoolean("router_text", false), v -> Prefs.of(this).edit().putBoolean("router_text", v).apply());
    }

    /** What was done in no-questions mode. */
    private void deeds() {
        JSONArray a = Deeds.all(this);
        body.addView(ui.text(a.length() == 0 ? "Nothing yet. Steps that would normally need your tap are listed here while Safety is set to never ask." : "The newest is at the top. This list stays on your phone.", 14, ui.soft), ui.wide(8));
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.ENGLISH);
        for (int i = a.length() - 1; i >= 0; i--) item(a.optJSONObject(i).optString("s"), f.format(new java.util.Date(a.optJSONObject(i).optLong("t"))), null);
        if (a.length() > 0) body.addView(ui.button("Clear the list", false, () -> sure("Clear this list?", "", "Clear", () -> Deeds.clear(this))), ui.wide(16));
    }

    /** Saves the technical log as a file the user can look at and send. */
    private void report() {
        new AlertDialog.Builder(this).setTitle("Report a problem").setMessage("Makes a text file with the steps since the app was started, including what you asked for. It contains no keys. Nothing is sent: you choose what to do with the file.")
            .setPositiveButton("Make the file", (d, w) -> {
                try {
                    java.io.File dir = Files.access() ? new java.io.File(Files.root(), "Download/Handroid") : getExternalFilesDir(null);
                    dir.mkdirs();
                    java.io.File f = new java.io.File(dir, "problem-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT).format(new java.util.Date()) + ".txt");
                    String head = "Handroid " + getPackageManager().getPackageInfo(getPackageName(), 0).versionName + ", " + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE
                        + "\nAI: " + Prefs.provider(this) + ", language " + Prefs.LANGUAGES[Prefs.language(this)][0] + ", safety: " + Prefs.SAFETY[Prefs.safety(this)] + "\n\n";
                    java.nio.file.Files.write(f.toPath(), (head + Chat.logText()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    toast("Saved as " + f.getName() + (Files.access() ? " in Download/Handroid" : ""));
                } catch (Exception e) { toast("The file could not be saved"); }
            }).setNegativeButton("Cancel", null).show();
    }

    // ---- Settings ----

    private void settings() {
        android.content.SharedPreferences s = Prefs.of(this);
        Provider p = Prefs.provider(this);
        body.addView(ui.heading("AI"));
        String[] companies = new String[Provider.values().length];
        for (int i = 0; i < companies.length; i++) companies[i] = Provider.values()[i].toString();
        item("AI service", p.toString(), () -> choose("AI service", companies, p.ordinal(), i -> s.edit().putInt("provider", i).apply()));
        item(p.company + " API key", KeyStoreBox.load(this, p) == null ? "Not added yet" : "Saved, encrypted on this phone. Tap to replace it.", this::key);
        item("Test the models", "Finds the fastest one that works. Takes up to 45 seconds.", () -> test(false));
        item("Test with a picture", ModelTest.pictureModel(this, p) == null ? KeyStoreBox.load(this, Provider.CLOUDFLARE) != null ? "Pictures go to Cloudflare" : "No model has passed yet" : "Passed: " + ModelTest.pictureModel(this, p), () -> test(true));
        helpers();
        body.addView(ui.heading("Talking"));
        toggle("Menus in Urdu", "Titles and buttons of this app", Urdu.on(this), v -> { s.edit().putBoolean("menus_urdu", v).apply(); main.post(this::recreate); });
        item("My words", Prefs.words(this).isEmpty() ? "Names and words it often gets wrong. It then recognises them better." : Prefs.words(this), () -> edit("My words", Prefs.words(this), "Ali, Keep Notes, naat", InputType.TYPE_CLASS_TEXT, w -> { s.edit().putString("words", w.length() > 600 ? w.substring(0, 600) : w.trim()).apply(); draw(); }));
        String[] names = new String[Prefs.LANGUAGES.length];
        for (int i = 0; i < names.length; i++) names[i] = Prefs.LANGUAGES[i][0];
        item("I speak", names[Prefs.language(this)], () -> choose("I speak", names, Prefs.language(this), i -> s.edit().putInt("language", i).apply()));
        item("My voice", !Ear.enrolled(this) ? "Not recorded yet. It may react to other people's voices." : !Ear.on(this) ? "Recorded, but switched off"
            : Ear.ready(this, Prefs.LANGUAGES[Prefs.language(this)][1]) ? "On. It listens only to you." : "Recorded. The download is not finished.", () -> open("voice"));
        toggle("\"Hey Handroid\"", !WakeWord.on(this) ? "Experimental. Starts when you call its name while the screen is on. Uses more battery, and Android shows the microphone light."
            : VoicePack.has(this, VoicePack.WAKE) ? "On while the screen is on and unlocked. After a restart, open Handroid once." : "Getting 18 MB. It starts by itself when that is done.", WakeWord.on(this), v -> {
            s.edit().putBoolean("wake", v).apply();
            if (v && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 1);
            if (v) AlwaysService.set(this, true); else AlwaysService.start(this);
            main.postDelayed(this::draw, 300);
        });
        if (Build.VERSION.SDK_INT >= 33) item("Quick Settings button", "Start talking from any app", () -> getSystemService(StatusBarManager.class).requestAddTileService(
            new ComponentName(this, TalkTile.class), getString(R.string.tile), Icon.createWithResource(this, R.drawable.ic_mic), getMainExecutor(), r -> { }));
        toggle("Listen when I open it", "A tap on the Handroid icon starts listening at once", Prefs.of(this).getBoolean("listen", true), v -> s.edit().putBoolean("listen", v).apply());
        toggle("Floating logo", "Stays at the edge of the screen in other apps. Tap it to talk, drag it to move or hide it.", Bubble.on(this), v -> s.edit().putBoolean("bubble", v).apply());
        body.addView(ui.heading("Safety and control"));
        item("Safety", Prefs.SAFETY[Prefs.safety(this)], () -> choose("Safety", Prefs.SAFETY, Prefs.safety(this), i -> Prefs.setSafety(this, i, this::draw)));
        if (Prefs.safety(this) == Prefs.NEVER) {
            toggle("Still ask before paying and deleting", "Everything else goes on without questions", Prefs.keepAsking(this), v -> s.edit().putBoolean("keep_asking", v).apply());
            int[] limits = {5, 20, 50, 0};
            String[] names2 = {"5 a day", "20 a day", "50 a day", "No limit"};
            int now = 1;
            for (int i = 0; i < limits.length; i++) if (limits[i] == Prefs.contactLimit(this)) now = i;
            int at = now;
            item("Messages and calls per day", names2[at] + " without asking. " + Deeds.contacts(this) + " today.", () -> choose("Messages and calls per day", names2, at, i -> s.edit().putInt("contact_limit", limits[i]).apply()));
        }
        item("Done without asking", Deeds.all(this).length() == 0 ? "Nothing yet" : Deeds.all(this).length() + " steps", () -> open("deeds"));
        toggle("Plan first", "Shows its plan and waits for your OK", Prefs.plan(this), v -> s.edit().putBoolean("plan", v).apply());
        toggle("Fast", "Shorter pauses. Slow apps may need more tries.", Prefs.fast(this), v -> s.edit().putBoolean("fast", v).apply());
        Provider eyes = Prefs.eyes(this);
        Provider[] can = {null, Provider.CLOUDFLARE, Provider.GEMINI, Provider.OPENROUTER, Provider.NVIDIA};
        String[] looks = new String[can.length];
        int looking = 0;
        for (int i = 0; i < can.length; i++) { looks[i] = can[i] == null ? "Automatic" : can[i].toString(); if (can[i] == eyes) looking = i; }
        int seeing = looking;
        item("AI for pictures", looks[seeing] + (eyes != null && KeyStoreBox.load(this, eyes) == null ? ". Its key is missing." : "") + ". For games, drawings and screens without readable buttons. Automatic uses Cloudflare, which does not keep them, and OpenRouter only for games. Never for passwords or banking.",
            () -> choose("AI for pictures", looks, seeing, i -> {
                s.edit().putString("eyes", can[i] == null ? "" : can[i].name()).apply();
                if (can[i] != null && KeyStoreBox.load(this, can[i]) == null) key(can[i]);
            }));
        toggle("Screenshot as backup", "For games and screens with few readable buttons", Prefs.pictures(this), v -> s.edit().putBoolean("pictures", v).apply());
        int never = new Memory(this).neverOpen().size();
        item("Apps it may not open", never == 0 ? "None chosen. Banking and payment apps are always blocked." : never + " chosen, plus banking and payment apps", this::apps);
        int free = new Memory(this).alwaysAllowed().size();
        item("Allowed apps", (free == 0 ? "None yet. It asks the first time it uses an app." : free + " allowed.") + (Prefs.safety(this) == Prefs.NEVER ? " Not used now: Safety is set to never ask." : " Inside them it asks only before something serious, like sending, paying or deleting."), this::allowed);
        item("Apps for tasks", "Drawing, notes, music and more: choose which app it uses", this::taskApps);
        body.addView(ui.heading("Your things"));
        item("Memory", "Preferences and learned tasks", () -> open("memory"));
        item("Workspace", "Shell and document tools ready", () -> open("workspace"));
        item("Scheduled tasks", Schedules.all(this).length() == 0 ? "None" : Schedules.all(this).length() + " saved", () -> open("schedules"));
        item("Statistics", "Speed and size of AI replies", () -> open("stats"));
        body.addView(ui.heading("Help"));
        item("Background and access", missing() == 0 ? extras() == 0 ? "Always on. Everything is allowed." : "Always on. " + extras() + " of 5 permissions for calls, contacts, notifications, location and brightness are still off." : missing() + " not allowed yet: battery, files, notifications or exact times", () -> open("access"));
        item("Setup", Starter.setUp(this) ? "Everything needed is on" : "Something is missing", () -> open("setup"));
        item("Report a problem", "Makes a file with the last steps, for finding faults", this::report);
        item("Technical log", "Since the app was last started. Never includes your key.", () -> open("log"));
        body.addView(ui.text(privacy(p), 13, ui.soft), ui.wide(20));
    }

    private void workspace() {
        body.addView(ui.text("A private folder where Handroid runs shell and Python scripts and works on documents, without opening other apps. Python runs in a sandbox: it has no internet and only sees the files of the task. Files you share from here are copied to Download/Handroid.", 14, ui.soft));
        TextView st = ui.text(WorkspacePack.status(this), 13, ui.text);
        st.setTypeface(Typeface.MONOSPACE);
        body.addView(st, ui.wide(12));
        TextView out = ui.text("", 12, ui.soft);
        out.setTypeface(Typeface.MONOSPACE);
        body.addView(ui.button("Run workspace self-test", true, () -> {
            out.setText("Running…");
            new Thread(() -> {
                String res = WorkspacePack.selfTest(this);
                main.post(() -> { out.setText(res); st.setText(WorkspacePack.status(this)); });
            }).start();
        }), ui.wide(12));
        body.addView(ui.button("Clear workspace files", false, () ->
            new AlertDialog.Builder(this).setTitle("Clear workspace?").setMessage("Deletes the files Handroid made here. Copies in Download/Handroid stay.")
                .setPositiveButton("Clear", (d, w) -> { int n = WorkspacePack.clearWork(this); toast("Removed " + n + " item(s)"); })
                .setNegativeButton("Cancel", null).show()), ui.wide(8));
        body.addView(out, ui.wide(12));
    }

    private void test(boolean picture) {
        Provider p = Prefs.provider(this);
        String k = KeyStoreBox.load(this, p);
        if (k == null) { key(); return; }
        TextView t = ui.text("", 14, ui.text);
        t.setPadding(ui.dp(22), ui.dp(12), ui.dp(22), 0);
        new AlertDialog.Builder(this).setTitle(picture ? "Picture test" : "Model test").setView(t).setPositiveButton("Close", (d, w) -> draw()).show();
        ModelTest.run(getApplicationContext(), p, k, picture, line -> main.post(() -> t.append(line + "\n\n")));
    }

    /** First the kind of task, then the app for it. */
    private void taskApps() {
        Map<String, String> apps = new java.util.LinkedHashMap<>(AgentService.apps(this)), chosen = Prefs.taskApps(this);
        Set<String> never = new Memory(this).neverOpen();
        apps.entrySet().removeIf(e -> never.contains(e.getKey()) || Gate.blockedPackage(e.getKey()) || Gate.moneyApp(e.getKey() + " " + e.getValue()));
        String[] rows = new String[TaskApps.TASKS.size()];
        for (int i = 0; i < rows.length; i++) {
            String t = TaskApps.TASKS.get(i), p = TaskApps.pick(t, chosen.get(t), apps);
            rows[i] = t + ": " + (p == null ? "automatic" : apps.get(p));
        }
        new AlertDialog.Builder(this).setTitle("Apps for tasks").setItems(rows, (d, i) -> {
            String t = TaskApps.TASKS.get(i);
            java.util.List<String> packages = new java.util.ArrayList<>(apps.keySet()), names = new java.util.ArrayList<>(apps.values());
            packages.add(0, "");
            names.add(0, "Automatic");
            choose(t, names.toArray(new String[0]), Math.max(0, packages.indexOf(chosen.getOrDefault(t, ""))), k -> {
                if (k == 0) Prefs.of(this).edit().remove("app_" + t).apply(); else Prefs.of(this).edit().putString("app_" + t, packages.get(k)).apply();
                main.post(this::taskApps);
            });
        }).setNegativeButton("Close", null).show();
    }

    private void allowed() {
        Memory m = new Memory(this);
        Map<String, String> apps = new java.util.LinkedHashMap<>(AgentService.apps(this));
        Set<String> never = m.neverOpen(), now = m.alwaysAllowed();
        // Apps it can never use are not offered here.
        apps.entrySet().removeIf(e -> never.contains(e.getKey()) || Gate.blockedPackage(e.getKey()) || Gate.moneyApp(e.getKey() + " " + e.getValue()));
        String[] packages = apps.keySet().toArray(new String[0]), names = apps.values().toArray(new String[0]);
        boolean[] on = new boolean[packages.length];
        for (int i = 0; i < on.length; i++) on[i] = now.contains(packages[i]);
        new AlertDialog.Builder(this).setTitle("Use without asking").setMultiChoiceItems(names, on, (d, i, c) -> on[i] = c)
            .setPositiveButton("Save", (d, w) -> {
                Set<String> s = new HashSet<>();
                for (int i = 0; i < on.length; i++) if (on[i]) s.add(packages[i]);
                m.setAllowed(s);
                draw();
            }).setNegativeButton("Cancel", null).show();
    }

    private void apps() {
        Memory m = new Memory(this);
        Map<String, String> apps = AgentService.apps(this);
        String[] packages = apps.keySet().toArray(new String[0]), names = apps.values().toArray(new String[0]);
        Set<String> never = m.neverOpen();
        boolean[] on = new boolean[packages.length];
        for (int i = 0; i < on.length; i++) on[i] = never.contains(packages[i]);
        new AlertDialog.Builder(this).setTitle("Never open these").setMultiChoiceItems(names, on, (d, i, c) -> on[i] = c)
            .setPositiveButton("Save", (d, w) -> {
                Set<String> s = new HashSet<>();
                for (int i = 0; i < on.length; i++) if (on[i]) s.add(packages[i]);
                m.setNeverOpen(s);
                if (AgentService.instance != null) AgentService.instance.reload();
                draw();
            }).setNegativeButton("Cancel", null).show();
    }

    // ---- Background and access ----

    private boolean battery() { return getSystemService(android.os.PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()); }

    private int missing() { return (AlwaysService.on(this) ? 0 : 1) + (battery() ? 0 : 1) + (Files.access() ? 0 : 1) + (Schedules.canNotify(this) ? 0 : 1) + (Schedules.exact(this) ? 0 : 1); }

    /** Permissions for actions in one step that are off. The app works without them. */
    private int extras() {
        int n = (Notices.allowed(this) ? 0 : 1) + (Settings.System.canWrite(this) ? 0 : 1);
        for (String p : new String[] {Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.ACCESS_FINE_LOCATION}) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) n++;
        return n;
    }

    /** Opens a system screen, or the app's own details page when this phone does not have it. */
    private void system(String action) {
        Uri me = Uri.parse("package:" + getPackageName());
        try { startActivity(new Intent(action, me)); }
        catch (RuntimeException e) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me)); }
    }

    private void access() {
        toggle("Always on", "Stays ready with a quiet notification, also after a restart. The microphone stays off until you tap Talk, unless \"Hey Handroid\" is on.", AlwaysService.on(this), v -> {
            AlwaysService.set(this, v);
            main.postDelayed(this::draw, 300);
        });
        step(1, battery(), "No battery limits", "Lets it keep running when the screen is off. It may use a little more battery.", "Allow", () -> system(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS));
        step(2, Schedules.canNotify(this), "Notifications", "For the Talk button and scheduled tasks.", "Allow", () -> {
            try { startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())); }
            catch (RuntimeException e) { system(Settings.ACTION_APPLICATION_DETAILS_SETTINGS); }
        });
        step(3, Schedules.exact(this), "Exact times", "Scheduled tasks remind you on the minute.", "Allow", () -> system("android.settings.REQUEST_SCHEDULE_EXACT_ALARM"));
        step(4, Files.access(), "Files and media", "Lets it find, open, share, move and delete your files. Deleting needs your tap, unless Safety is set to never ask. Names of files it finds are sent to "
            + Prefs.provider(this).company + ".", "Allow", () -> system(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION));
        body.addView(ui.heading("For actions in one step"));
        int[] no = {0};
        permission(++no[0], "Contacts", "To call or message people by name. Only matching names go to the AI.", Manifest.permission.READ_CONTACTS);
        permission(++no[0], "Phone calls", "Starts a call by itself. Without it, the dialler opens with the number.", Manifest.permission.CALL_PHONE);
        permission(++no[0], "Location", "For \"where am I\" and sharing your place, only when you ask", Manifest.permission.ACCESS_FINE_LOCATION);
        step(++no[0], Notices.allowed(this), "Read notifications", "To read and answer notifications, show what is playing, and switch do not disturb. Banking apps and one-time codes are left out.", "Allow", () -> {
            try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } catch (RuntimeException e) { system(Settings.ACTION_APPLICATION_DETAILS_SETTINGS); }
        });
        step(++no[0], Settings.System.canWrite(this), "Brightness", "Lets it change the brightness of the screen", "Allow", () -> system(Settings.ACTION_MANAGE_WRITE_SETTINGS));
        body.addView(ui.heading("On OnePlus, Oppo, Xiaomi and similar phones"));
        LinearLayout c = ui.card();
        body.addView(c);
        c.addView(ui.text("These phones have their own limits that apps cannot see or change. Open App info, then Battery usage, and switch on \"Allow background activity\" and "
            + "\"Allow auto launch\". In the list of recent apps, open the menu on Handroid and tap Lock.", 15, ui.soft));
        c.addView(ui.button("Open App info", false, () -> system(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)), ui.wide(12));
    }

    private void permission(int n, String title, String text, String name) {
        step(n, checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED, title, text, "Allow", () ->
            requestPermissions(name.equals(Manifest.permission.ACCESS_FINE_LOCATION) ? new String[] {name, Manifest.permission.ACCESS_COARSE_LOCATION} : new String[] {name}, 1));
    }

    // ---- My voice ----

    private static final String[] SAY = {"Open YouTube and play the latest news", "Set an alarm for seven in the morning",
        "Send a message to my brother that I am on the way", "What is on my calendar for tomorrow afternoon", "Scroll down and open the second picture, please"};
    private final java.util.List<float[]> takes = new java.util.ArrayList<>();
    private volatile boolean recording, stopRecording;
    private String voiceNote = "";
    private TextView live;
    private boolean voiceReady;
    private final Runnable watch = this::watchDownload;

    private void watchDownload() {
        if (!page.equals("voice") || isFinishing()) return;
        if (live != null && !recording) live.setText(downloadText());
        if (VoicePack.busy() && voiceReady == VoicePack.has(this, VoicePack.VOICES)) main.postDelayed(watch, 500); else draw();
    }

    private String downloadText() {
        int[] a = VoicePack.progress(this, VoicePack.VOICES), b = VoicePack.progress(this, pack());
        boolean both = pack() != VoicePack.VOICES;
        int got = a[1] + (both ? b[1] : 0), all = a[0] + (both ? b[0] : 0);
        return VoicePack.checking ? "Unpacking and checking. This takes a minute or two…" : "Downloading: " + got + " of " + all + " MB (" + 100 * got / all + "%)";
    }

    /** The recogniser for the chosen language. */
    private int pack() { return Ear.pack(Prefs.LANGUAGES[Prefs.language(this)][1]); }

    private void voice() {
        boolean own = pack() != VoicePack.VOICES, voice = VoicePack.has(this, VoicePack.VOICES), words = VoicePack.has(this, pack()), known = Ear.enrolled(this);
        voiceReady = voice;
        body.addView(ui.text("Handroid learns the sound of your voice from five sentences. After that it follows only you, even when others talk or a TV is on. "
            + "The sample stays on this phone and is never sent anywhere.", 15, ui.soft), ui.wide(4));

        body.addView(ui.heading("1. Speech models"));
        LinearLayout c = ui.card();
        body.addView(c);
        if (voice && words) c.addView(ui.text("✓  On this phone", 16, ui.good));
        else if (VoicePack.busy()) {
            live = ui.text(downloadText(), 16, ui.text);
            c.addView(live);
            c.addView(ui.text(known ? "It listens only to you as soon as this is done. You can leave this page." : voice ? "You can already record your voice below." : "You can record your voice as soon as the first 28 MB are here.", 14, ui.soft), ui.wide(4));
            main.removeCallbacks(watch);
            main.postDelayed(watch, 500);
        } else {
            int[] a = VoicePack.progress(this, VoicePack.VOICES), b = VoicePack.progress(this, pack());
            int left = a[0] - a[1] + (own ? b[0] - b[1] : 0);
            c.addView(ui.text("Download once: " + left + " MB. Use Wi-Fi.", 16, ui.text));
            c.addView(ui.text(own ? "Recognises you, and turns " + (pack() == VoicePack.WORDS_ENGLISH ? "your English" : "Urdu, Hindi, Arabic and English") + " into text on the phone itself, without Google."
                : "Recognises you. The words are still read by the phone's speech service, but it gets only your voice.", 14, ui.soft), ui.wide(4));
            if (VoicePack.problem != null) c.addView(ui.text(VoicePack.problem, 14, ui.bad), ui.wide(6));
            c.addView(ui.button(a[1] < a[0] - 1 && a[1] > 0 || own && b[1] > 0 ? "Continue download" : "Download", true, () -> { VoicePack.download(this, pack()); draw(); }), ui.wide(12));
        }

        body.addView(ui.heading("2. Your voice"));
        c = ui.card();
        body.addView(c);
        if (!voice) c.addView(ui.text("Download the models first.", 15, ui.soft));
        else if (recording) {
            c.addView(ui.text(takes.size() < Ear.SAMPLES && !known ? "Say: \"" + SAY[takes.size()] + "\"" : "Say anything", 18, ui.text));
            live = ui.text("Listening…", 15, ui.good);
            c.addView(live, ui.wide(8));
            c.addView(ui.button("Cancel", false, () -> stopRecording = true), ui.wide(12));
        } else if (!known) {
            c.addView(ui.text("Sentence " + (takes.size() + 1) + " of " + Ear.SAMPLES, 14, ui.soft));
            c.addView(ui.text("\"" + SAY[takes.size()] + "\"", 18, ui.text), ui.wide(4));
            c.addView(ui.text("Speak as you normally would, in a quiet room and with the phone where you usually hold it. You can also say it in your own language.", 14, ui.soft), ui.wide(6));
            if (!voiceNote.isEmpty()) c.addView(ui.text(voiceNote, 14, ui.accent), ui.wide(8));
            c.addView(ui.button("Record", true, this::record), ui.wide(12));
        } else {
            c.addView(ui.text("✓  Your voice is saved", 16, ui.good));
            if (!voiceNote.isEmpty()) c.addView(ui.text(voiceNote, 16, ui.text), ui.wide(8));
            LinearLayout r = ui.row();
            r.addView(ui.button("Try it", true, this::record));
            r.addView(ui.button("Record again", false, () -> sure("Record your voice again?", "The old sample is deleted.", "Record again", () -> { Ear.forget(this); takes.clear(); voiceNote = ""; })), ui.beside(8));
            c.addView(r, ui.wide(12));
        }

        if (!known) return;
        body.addView(ui.heading("3. Options"));
        toggle("Only listen to me", "When this is off, anyone nearby can give it commands", Ear.on(this), v -> Ear.setOn(this, v));
        item("How strict", Ear.STRICT[Ear.strict(this)], () -> choose("How strict", Ear.STRICT, Ear.strict(this), i -> Ear.setStrict(this, i)));
        body.addView(ui.button("Delete my voice sample", false, () -> sure("Delete your voice sample?", "It then reacts to any voice again.", "Delete", () -> {
            Ear.forget(this);
            takes.clear();
            voiceNote = "";
        })), ui.wide(16));
    }

    /** Records a sentence for the sample, or tries the saved one. */
    private void record() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 1); return; }
        if (recording) return;
        AgentService s = AgentService.instance;
        if (s != null && s.running() && !s.resting()) { toast("Stop the running task first"); return; }
        Starter.afterResting(this::startRecording);
    }

    private void startRecording() {
        recording = true;
        stopRecording = false;
        voiceNote = "";
        draw();
        android.content.Context app = getApplicationContext();
        new Thread(() -> {
            Ear.Take t = Ear.take(app, l -> { if (live != null && recording) live.setText("Listening " + "▮".repeat(1 + Math.round(l * 14))); }, () -> stopRecording || isFinishing());
            main.post(() -> taken(t));
        }, "voice sample").start();
    }

    private void taken(Ear.Take t) {
        recording = false;
        if (isFinishing()) return;
        if (t.problem != null) voiceNote = t.problem;
        else if (Ear.enrolled(this)) {
            double m = VoiceGate.alike(t.print, VoiceGate.average(Ear.prints(this)));
            String who = (m >= Ear.LIMITS[Ear.strict(this)] ? "That is you" : "That is not your voice") + " (match " + Math.max(0, Math.round(m * 100)) + ", needed " + Math.round(Ear.LIMITS[Ear.strict(this)] * 100) + ").";
            voiceNote = who;
            if (pack() != VoicePack.VOICES && VoicePack.has(this, pack())) {
                voiceNote = who + " Reading the words…";
                Ear.recognise(getApplicationContext(), pack(), t.sound, x -> { String s = pack() == VoicePack.WORDS_MIXED && Prefs.LANGUAGES[Prefs.language(this)][1].equals(Roman.MIXED) ? Roman.write(x) : x; voiceNote = who + (s.isEmpty() ? "" : "\nI heard: \"" + s + "\""); if (!isFinishing()) draw(); });
            }
        } else if (!takes.isEmpty() && VoiceGate.alike(t.print, VoiceGate.average(takes)) < 0.45) {
            // A second person or loud noise in the sample would spoil it.
            voiceNote = "That sounded different from before. Please say it again, without others talking.";
        } else {
            takes.add(t.print);
            voiceNote = "Good.";
            if (takes.size() == Ear.SAMPLES) { Ear.savePrints(this, takes); voiceNote = "Tap \"Try it\" and then let someone else try too."; }
        }
        draw();
    }

    @Override protected void onPause() {
        stopRecording = true;
        main.removeCallbacks(watch);
        super.onPause();
    }

    // ---- Memory ----

    private void memory() throws JSONException {
        Memory m = new Memory(this);
        body.addView(ui.heading("Preferences"));
        String[] notes = m.notes().isEmpty() ? new String[0] : m.notes().split("\n");
        for (int i = 0; i < notes.length; i++) {
            int at = i;
            item(notes[i], null, () -> edit("Preference", notes[at], "Leave empty to delete", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, n -> {
                notes[at] = n;
                m.setNotes(String.join("\n", notes).replaceAll("\n{2,}", "\n"));
            }));
        }
        body.addView(ui.text(notes.length == 0 ? "Nothing saved yet. Say \"remember that I use YouTube Music for songs\", or add it here."
            : "Tap one to change or delete it. They are sent to the AI with each task.", 14, ui.soft), ui.wide(8));
        body.addView(ui.button("Add a preference", false, () -> edit("New preference", "", "Example: use YouTube Music for songs",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, n -> { if (!n.isEmpty()) m.addNote(n); })), ui.wide(12));
        body.addView(ui.heading("Learned tasks"));
        JSONArray learned = m.learned();
        if (learned.length() == 0) body.addView(ui.text("After a task succeeds, the way it was done is kept here. Similar requests, like another file or contact, then run as a sequence with far fewer AI calls.", 14, ui.soft));
        for (int i = 0; i < learned.length(); i++) {
            String task = learned.getJSONObject(i).getString("task");
            JSONObject seq = learned.getJSONObject(i).optJSONObject("seq");
            boolean blanks = seq != null && seq.getJSONArray("slots").length() > 0;
            LinearLayout c = item(blanks ? "Sequence: " + seq.getString("template") : task, Memory.describe(learned.getJSONObject(i).getJSONArray("steps")), null);
            LinearLayout r = ui.row();
            r.addView(ui.button("Run", true, () -> {
                if (!blanks) { if (Starter.run(this, task, null, null)) finish(); return; }
                edit("Change what is different", task, "What to do", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, n -> { if (!n.isEmpty() && Starter.run(this, n, null, null)) finish(); });
            }));
            r.addView(ui.button("Rename", false, () -> edit("Rename task", task, "What you will ask for", InputType.TYPE_CLASS_TEXT, n -> {
                try { if (!n.isEmpty()) m.renameTask(task, n); } catch (JSONException e) { toast("Not renamed"); }
            })), ui.beside(8));
            r.addView(ui.button("Delete", false, () -> sure("Forget this task?", task, "Forget", () -> {
                try { m.forgetTask(task); } catch (JSONException e) { toast("Not deleted"); }
            })), ui.beside(8));
            c.addView(r, ui.wide(10));
        }
        if (learned.length() > 1) body.addView(ui.button("Forget all learned tasks", false, () -> sure("Forget all learned tasks?", "Your preferences stay.", "Forget", m::clearTasks)), ui.wide(16));
    }

    // ---- Schedules ----

    private void schedules() throws JSONException {
        if (!Schedules.canNotify(this)) {
            LinearLayout c = item("Notifications are off", "Scheduled tasks remind you with a notification.", null);
            c.addView(ui.button("Allow notifications", true, () -> {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 2);
                else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            }), ui.wide(10));
        }
        JSONArray all = Schedules.all(this);
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.getJSONObject(i);
            LinearLayout c = item(o.getString("task"), "Next: " + Schedules.describe(o), null);
            c.addView(ui.button("Delete", false, () -> sure("Delete this scheduled task?", o.optString("task"), "Delete", () -> {
                try { Schedules.remove(this, o.getInt("id")); } catch (JSONException e) { toast("Not deleted"); }
            })), ui.wide(10));
        }
        body.addView(ui.text(all.length() == 0 ? "Nothing scheduled. When a task is due, a notification appears and you tap it to start, because the phone must be unlocked."
            : "A notification appears when a task is due. Tap it to start.", 14, ui.soft), ui.wide(12));
        JSONArray rules = Rules.all(this);
        if (rules.length() > 0) body.addView(ui.heading("When something happens"));
        for (int i = 0; i < rules.length(); i++) {
            JSONObject o = rules.getJSONObject(i);
            LinearLayout c = item(o.getString("task"), Rules.describe(o), null);
            c.addView(ui.button("Delete", false, () -> sure("Delete this rule?", o.optString("task"), "Delete", () -> {
                try { Rules.remove(this, o.getInt("id")); } catch (JSONException e) { toast("Not deleted"); }
            })), ui.wide(10));
        }
        body.addView(ui.text("You can also say: when Ali messages me, open WhatsApp.", 14, ui.soft), ui.wide(8));
        body.addView(ui.button("Add a scheduled task", true, () -> edit("What should it do?", "", "Example: tell me today's weather",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, t -> { if (!t.isEmpty()) when(t); })), ui.wide(16));
    }

    private void when(String task) {
        new TimePickerDialog(this, (p, h, m) -> {
            String[] kinds = {Times.ONCE, Times.DAILY, Times.WEEKDAYS, Times.WEEKLY};
            new AlertDialog.Builder(this).setTitle("How often?").setItems(new String[] {"Once", "Every day", "Monday to Friday", "Every week on this day"}, (d, i) -> {
                try { toast("Next: " + Schedules.add(this, task, LocalTime.of(h, m), kinds[i], null)); } catch (JSONException e) { toast("Not saved"); }
                draw();
            }).show();
        }, 8, 0, android.text.format.DateFormat.is24HourFormat(this)).show();
    }

    // ---- Statistics ----

    private void stats() {
        Map<String, long[]> models = Stats.byModel(this);
        if (models.isEmpty()) { body.addView(ui.text("No AI replies yet.", 15, ui.soft), ui.wide(16)); return; }
        long calls = 0, time = 0, in = 0, out = 0;
        for (long[] v : models.values()) { calls += v[0]; time += v[0] * v[1]; in += v[3]; out += v[4]; }
        item(calls + " AI replies", "Average " + secs(time / calls) + " each. About " + (in + out) / 1000 + "k tokens in total, " + in / calls + " sent per reply.", null);
        body.addView(ui.heading("By model"));
        models.forEach((m, v) -> item(m, v[0] + " replies, average " + secs(v[1]) + ", slowest " + secs(v[2]) + "\n" + v[3] / 1000 + "k tokens sent, " + v[4] / 1000.0 + "k received", null));
        body.addView(ui.heading("Latest replies"));
        JSONArray a = Stats.all(this);
        long slow = 1;
        for (int i = Math.max(0, a.length() - 20); i < a.length(); i++) slow = Math.max(slow, a.optJSONObject(i).optLong("ms"));
        LinearLayout c = ui.card();
        for (int i = a.length() - 1; i >= Math.max(0, a.length() - 20); i--) {
            JSONObject o = a.optJSONObject(i);
            LinearLayout r = ui.row();
            TextView n = ui.text(secs(o.optLong("ms")), 13, ui.text);
            n.setGravity(Gravity.END);
            r.addView(n, new LinearLayout.LayoutParams(ui.dp(52), -2));
            LinearLayout track = ui.row();
            View bar = new View(this);
            bar.setBackground(ui.shape(ui.accent, 4));
            float k = Math.max(0.02f, o.optLong("ms") / (float) slow);
            track.addView(bar, new LinearLayout.LayoutParams(0, ui.dp(10), k));
            track.addView(new View(this), new LinearLayout.LayoutParams(0, ui.dp(10), 1 - k));
            LinearLayout.LayoutParams p = Ui.rest();
            p.leftMargin = ui.dp(10);
            r.addView(track, p);
            TextView in1 = ui.text(o.optLong("in") + " tokens", 13, ui.soft);
            in1.setGravity(Gravity.END);
            r.addView(in1, new LinearLayout.LayoutParams(ui.dp(96), -2));
            c.addView(r, ui.wide(6));
        }
        body.addView(c);
        body.addView(ui.text("The newest is at the top. Some services do not report tokens; those are estimated.", 13, ui.soft), ui.wide(10));
        body.addView(ui.button("Clear statistics", false, () -> sure("Clear statistics?", "Chats and memory stay.", "Clear", () -> Stats.clear(this))), ui.wide(16));
    }

    private static String secs(long ms) { return ms / 100 / 10.0 + " s"; }
}
