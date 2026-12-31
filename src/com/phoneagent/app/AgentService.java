package com.phoneagent.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import android.view.Display;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** The app's eyes and hands: reads the screen and performs gestures. */
public class AgentService extends AccessibilityService {
    static volatile AgentService instance;
    private volatile AgentLoop loop;
    volatile long lastChange, lastWindowChange, lastClick;
    private final Object changeLock = new Object();
    private final java.util.Map<String, Boolean> moneyCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, String> appNameCache = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile String cachedAppNames;

    /** One look at the screen. */
    static final class Screen {
        String pkg = "";
        boolean hasPassword;
        boolean hasMoneyApp;
        /** A settings, permission or installer screen: nothing on it is read. */
        boolean hidden;
        /** Controls with a readable name, to judge whether the list describes the screen well. */
        int named;
        String jpeg;
        /** What a screenshot shows was added to the text. */
        boolean seen;
        final StringBuilder text = new StringBuilder();
        final List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        /** Numbers of the elements that can be on or off. */
        final Set<Integer> switches = new HashSet<>();
    }

    private Bubble bubble;
    /** The panel is on the screen, so the small logo is not needed. */
    volatile boolean panel;
    private final android.content.BroadcastReceiver screen = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_POWER_CONNECTED.equals(i.getAction())) { Rules.happened(c, "charger_connected", ""); return; }
            if (Intent.ACTION_POWER_DISCONNECTED.equals(i.getAction())) { Rules.happened(c, "charger_disconnected", ""); return; }
            bubble();
            WakeWord.changed();
        }
    };

    private int events, flags;

    /** Without a task Android need not report every change on the screen, nor pass on the volume keys. That saves power in all apps. */
    synchronized void awake(boolean on) {
        android.accessibilityservice.AccessibilityServiceInfo i = getServiceInfo();
        if (i == null) return;
        if (events == 0) { events = i.eventTypes; flags = i.flags; }
        int extra = android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS | android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        i.eventTypes = on ? events : 0;
        i.flags = on ? flags : flags & ~extra;
        setServiceInfo(i);
        // What it remembers of the screen is old by now.
        if (on && android.os.Build.VERSION.SDK_INT >= 33) clearCache();
    }

    /** A session has ended. A new one may already have begun. */
    synchronized void ended(AgentLoop l) { if (loop == l) awake(false); }

    void panel(boolean on) { panel = on; bubble(); }

    /** The panel has turned into the logo. Runs on the main thread. */
    void folded() { panel = false; if (bubble != null) bubble.now(); }
    boolean bubbleFits() { return bubble != null && bubble.fits(); }

    /** Stopped, but still putting things away for a moment. */
    boolean ending() { AgentLoop l = loop; return running() && l.ending(); }

    /** Shows or hides the small logo, whichever fits now. */
    void bubble() { Bubble b = bubble; if (b != null) b.refresh(); }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        bubble();
    }

    @Override protected void onServiceConnected() {
        instance = this;
        awake(running() && !resting());
        if (bubble == null) {
            bubble = new Bubble(this);
            android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_USER_PRESENT);
            f.addAction(Intent.ACTION_POWER_CONNECTED);
            f.addAction(Intent.ACTION_POWER_DISCONNECTED);
            registerReceiver(screen, f);
        }
        bubble();
        AlwaysService.start(this);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (getPackageName().contentEquals(String.valueOf(e.getPackageName()))) return;
        long now = SystemClock.uptimeMillis();
        int type = e.getEventType();
        lastChange = now;
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) lastWindowChange = now;
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED) { lastClick = now; if (record != null) taught(e); }
        synchronized (changeLock) { changeLock.notifyAll(); }
    }
    /** Taps the user shows, while a task is being taught. */
    volatile List<org.json.JSONObject> record;

    private void taught(AccessibilityEvent e) {
        List<org.json.JSONObject> r = record;
        String pkg = String.valueOf(e.getPackageName());
        AccessibilityNodeInfo n = r == null || systemSurface(pkg) || offLimits(pkg) ? null : e.getSource();
        if (n == null || n.isPassword()) return;
        String l = label(n), app = appName(pkg);
        if (l.isEmpty()) return;
        try {
            String last = "";
            for (org.json.JSONObject o : r) if (o.getString("tool").equals("open_app")) last = o.getString("name");
            if (!last.equals(app)) r.add(new org.json.JSONObject().put("tool", "open_app").put("name", app).put("nav", true));
            boolean risky = Gate.hit(l) != null, flips = n.isCheckable();
            // A tap into a text field only places the cursor.
            if (!n.isEditable()) r.add(new org.json.JSONObject().put("tool", "tap").put("name", l).put("label", l).put("nav", !risky && !flips).put("switch", flips).put("risky", risky));
        } catch (org.json.JSONException x) { /* Such a tap is left out. */ }
    }

    @Override public void onInterrupt() {}

    @Override public boolean onUnbind(Intent i) {
        stopTask("accessibility was turned off");
        instance = null;
        if (bubble != null) { bubble.remove(); bubble = null; unregisterReceiver(screen); }
        return super.onUnbind(i);
    }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        if (e.getKeyCode() != KeyEvent.KEYCODE_VOLUME_DOWN || !running() || !loop.working()) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) loop.stopRequest();
        return true;
    }

    boolean running() { AgentLoop l = loop; return l != null && l.isAlive(); }

    synchronized boolean startTask(AgentLoop.Options options) {
        settingsShown = false;
        if (running()) return false;
        reload();
        awake(true);
        loop = new AgentLoop(this, options);
        loop.start();
        return true;
    }

    /** True while a session only waits for a tap on the bubble. */
    boolean resting() { AgentLoop l = loop; return running() && l.resting; }

    /** True while a request is being worked on, not while a conversation only listens or rests. */
    boolean working() { AgentLoop l = loop; return running() && l.working(); }

    /** Wakes a resting conversation. False when there is none. */
    boolean wakeBubble() { AgentLoop l = loop; return resting() && l.wakeBubble(); }

    void inChat(boolean on) { AgentLoop l = loop; if (running()) l.inChat(on); }

    /** Gives typed words to a running conversation. False when there is none. */
    boolean tell(String text) { AgentLoop l = loop; return running() && l.tell(text); }

    void stopTask(String why) { AgentLoop l = loop; if (l != null) l.cancel(why); }

    Point size() {
        Rect r = getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
        return new Point(r.width(), r.height());
    }

    private boolean money(String pkg) {
        if (pkg == null) return false;
        Boolean cached = moneyCache.get(pkg);
        if (cached != null) return cached;
        String name = appName(pkg);
        boolean res = Gate.moneyApp(pkg + " " + name);
        moneyCache.put(pkg, res);
        return res;
    }

    /** True for apps the agent must never operate. */
    /** The agent opened a settings page itself in this task, so it may read it. Touching settings stays refused. */
    volatile boolean settingsShown;

    boolean offLimits(String pkg) { return Gate.blockedPackage(pkg) || never.contains(pkg) || money(pkg); }

    /** Apps the user has said the agent may not open. */
    private volatile Set<String> never = Set.of();

    void reload() {
        never = new Memory(this).neverOpen();
        moneyCache.clear();
        appNameCache.clear();
        cachedAppNames = null;
    }

    /** Installed apps with an icon: package to name, sorted by name. */
    static Map<String, String> apps(Context c) {
        Map<String, String> byName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER), out = new LinkedHashMap<>();
        for (ResolveInfo r : c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String pkg = r.activityInfo.packageName;
            if (!pkg.equals(c.getPackageName())) byName.put(r.loadLabel(c.getPackageManager()) + "\u0000" + pkg, pkg);
        }
        byName.forEach((k, pkg) -> out.putIfAbsent(pkg, k.substring(0, k.indexOf('\u0000'))));
        return out;
    }

    /** Names of the apps the agent may use. Banking apps and apps the user excluded are left out. */
    String appNames() {
        String c = cachedAppNames;
        if (c != null) return c;
        Set<String> names = new LinkedHashSet<>();
        apps(this).forEach((pkg, name) -> { if (!offLimits(pkg)) names.add(name.replaceAll("[,\\s]+", " ").trim()); });
        c = String.join(", ", names);
        cachedAppNames = c;
        return c;
    }

    /** The apps the user wants for certain tasks, as one line for the AI. */
    String taskApps() {
        Map<String, String> apps = apps(this);
        apps.keySet().removeIf(this::offLimits);
        return TaskApps.line(Prefs.taskApps(this), apps);
    }

    // ---- Seeing ----

    /** Where controls, texts and the keyboard are on the screen. Large areas such as a drawing page itself are left out. */
    List<int[]> controls() {
        List<int[]> out = new ArrayList<>();
        Point z = size();
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            Rect r = new Rect();
            w.getBoundsInScreen(r);
            if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) out.add(new int[] {r.left, r.top, r.right, r.bottom});
            else if (w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) boxes(w.getRoot(), out, 0, z);
        }
        return out;
    }

    private void boxes(AccessibilityNodeInfo n, List<int[]> out, int depth, Point z) {
        if (n == null || depth > 60 || out.size() >= 150 || !n.isVisibleToUser()) return;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (!r.isEmpty() && (long) r.width() * r.height() < (long) z.x * z.y / 5 && (n.isClickable() || n.isLongClickable() || has(n.getText()) || has(n.getContentDescription())))
            out.add(new int[] {r.left, r.top, r.right, r.bottom});
        for (int i = 0; i < n.getChildCount(); i++) boxes(n.getChild(i), out, depth + 1, z);
    }

    Screen look(Overlay overlay, boolean pictures) throws Exception {
        Screen s = new Screen();
        Point z = size();
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active != null && active.getPackageName() != null) s.pkg = active.getPackageName().toString();
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null) continue;
            String pkg = String.valueOf(root.getPackageName());
            if (money(pkg)) { s.hasMoneyApp = true; continue; }
            if (Gate.readable(pkg) && settingsShown && !never.contains(pkg)) s.text.append("(Android settings, to look at only: nothing here can be tapped. For another page use phone open_settings, for switches phone switch_on or switch_off.)\n");
            else if (Gate.blockedPackage(pkg) || never.contains(pkg)) { s.hidden = true; continue; }
            // Keyboard keys and the status bar would only add clutter.
            if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) { s.text.append("(keyboard is open)\n"); continue; }
            if (w.getType() == AccessibilityWindowInfo.TYPE_SYSTEM && !w.isActive()) continue;
            walk(root, s, 0, "", z);
        }
        // Screens with a password field are never photographed or uploaded.
        if (pictures && s.named < 4 && !s.hasPassword && !s.hasMoneyApp && !s.hidden) {
            overlay.visible(false);
            try { s.jpeg = screenshot(); } finally { overlay.visible(true); }
        }
        return s;
    }

    /** Lists what a screen reader would announce. "parent" is the name of the surrounding button, so its text is not listed twice. */
    private void walk(AccessibilityNodeInfo n, Screen s, int depth, String parent, Point z) {
        if (n == null || depth > 60 || !n.isVisibleToUser()) return;
        if (n.isPassword()) s.hasPassword = true;
        boolean control = n.isClickable() || n.isEditable() || n.isCheckable() || n.isLongClickable();
        boolean own = has(n.getText()) || has(n.getContentDescription());
        if (s.nodes.size() < 180 && (control || n.isScrollable() || own)) {
            String name = name(n, control ? 120 : 300);
            boolean repeated = !control && !n.isScrollable() && parent.contains(name);
            if (!repeated) {
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                s.text.append('[').append(s.nodes.size()).append("] ").append(kind(n));
                if (!name.isEmpty()) s.text.append(" \"").append(name).append('"');
                else if (n.getViewIdResourceName() != null) s.text.append(" #").append(id(n));
                s.text.append(" @").append(clamp(r.centerX() * 1000 / z.x)).append(',').append(clamp(r.centerY() * 1000 / z.y));
                if (n.isCheckable()) s.text.append(n.isChecked() ? " on" : " off");
                if (n.isSelected()) s.text.append(" selected");
                if (!n.isEnabled()) s.text.append(" disabled");
                s.text.append('\n');
                if (n.isCheckable()) s.switches.add(s.nodes.size());
                s.nodes.add(n);
                s.labels.add(label(n));
                if (!name.isEmpty()) s.named++;
            }
            if (n.isClickable() && !name.isEmpty()) parent = name;
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), s, depth + 1, parent, z);
    }

    private static boolean has(CharSequence c) { return c != null && !c.toString().trim().isEmpty(); }

    private static String kind(AccessibilityNodeInfo n) {
        return n.isPassword() ? "password field" : n.isEditable() ? "field" : n.isCheckable() ? "switch"
            : n.isClickable() || n.isLongClickable() ? "button" : n.isScrollable() ? "scroll area" : "text";
    }

    private static String id(AccessibilityNodeInfo n) {
        String id = n.getViewIdResourceName();
        return id.substring(id.indexOf('/') + 1);
    }

    /** What a screen reader would say for this element. */
    private static String name(AccessibilityNodeInfo n, int max) {
        if (n.isScrollable() && !n.isClickable() && !has(n.getText()) && !has(n.getContentDescription())) return "";
        StringBuilder b = new StringBuilder();
        collect(n, b, 0);
        String out = b.toString().replaceAll("[\\s\"]+", " ").trim();
        return out.length() > max ? out.substring(0, max) + "…" : out;
    }

    /** Waits until the screen changes and settles, waking immediately on window transitions. */
    void settle() throws InterruptedException {
        boolean fast = Prefs.fast(this);
        long start = SystemClock.uptimeMillis();
        long quietMs = fast ? 120 : 180;
        long maxMs = fast ? 800 : 1200;
        waitForChange(start - 1, fast ? 120 : 200);
        while (SystemClock.uptimeMillis() - start < maxMs) {
            long sinceChange = SystemClock.uptimeMillis() - lastChange;
            if (sinceChange >= quietMs) break;
            long wait = Math.min(quietMs - sinceChange, maxMs - (SystemClock.uptimeMillis() - start));
            if (wait <= 0) break;
            synchronized (changeLock) { changeLock.wait(wait); }
        }
    }

    /** Blocks until a window or content accessibility event occurs after "afterUptime", or until timeoutMs elapses. */
    boolean waitForChange(long afterUptime, long timeoutMs) throws InterruptedException {
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        synchronized (changeLock) {
            while (lastChange <= afterUptime && lastWindowChange <= afterUptime) {
                long left = deadline - SystemClock.uptimeMillis();
                if (left <= 0) return false;
                changeLock.wait(left);
            }
            return true;
        }
    }

    private static int clamp(int v) { return Math.max(0, Math.min(999, v)); }

    /** Readable name of a control: its own text, else its id, plus text inside it. Never includes password text. */
    static String label(AccessibilityNodeInfo n) {
        StringBuilder b = new StringBuilder();
        collect(n, b, 0);
        String id = n.getViewIdResourceName();
        if (id != null) b.append(" #").append(id.substring(id.indexOf('/') + 1));
        String out = b.toString().replaceAll("[\\s\"]+", " ").trim();
        return out.length() > 120 ? out.substring(0, 120) : out;
    }

    /** A tappable area around many separate things, such as a toolbar or a colour palette. It has no name of its own, so what is inside is listed one by one. */
    private static boolean group(AccessibilityNodeInfo n) {
        int[] found = new int[2];
        for (int i = 0; i < n.getChildCount(); i++) count(n.getChild(i), found, 1);
        return found[0] >= 3 || found[1] >= 8;
    }

    private static void count(AccessibilityNodeInfo n, int[] found, int depth) {
        if (n == null || depth > 6 || found[0] >= 3 || found[1] >= 8) return;
        if (n.isClickable() || n.isCheckable()) found[0]++;
        if (has(n.getText()) || has(n.getContentDescription())) found[1]++;
        for (int i = 0; i < n.getChildCount(); i++) count(n.getChild(i), found, depth + 1);
    }

    /** The innermost thing with its own name at a point, or null. */
    private static AccessibilityNodeInfo named(AccessibilityNodeInfo n, int x, int y, int depth) {
        if (n == null || depth > 60 || !n.isVisibleToUser()) return null;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (!r.contains(x, y)) return null;
        for (int i = n.getChildCount() - 1; i >= 0; i--) { AccessibilityNodeInfo c = named(n.getChild(i), x, y, depth + 1); if (c != null) return c; }
        return has(n.getText()) || has(n.getContentDescription()) ? n : null;
    }

    private static void collect(AccessibilityNodeInfo n, StringBuilder b, int depth) {
        if (n == null || depth > 4 || b.length() > 120) return;
        if (!n.isPassword()) {
            if (n.getText() != null) b.append(n.getText()).append(' ');
            if (n.getContentDescription() != null) b.append(n.getContentDescription()).append(' ');
        }
        if (depth == 0 && (b.length() > 0 || group(n))) return;
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), b, depth + 1);
    }

    /** Returns a base64 JPEG, or null when Android refuses (protected screens such as banking apps). */
    private String screenshot() throws Exception {
        Bitmap b = capture();
        if (b == null) return null;
        float k = Math.min(1f, 1280f / Math.max(b.getWidth(), b.getHeight()));
        Bitmap small = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, 75, o);
        return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }

    /** The screen as a picture, or null when Android refuses. */
    Bitmap capture() throws Exception {
        for (int attempt = 0; attempt < 3; attempt++) {
            CompletableFuture<Object> f = new CompletableFuture<>();
            takeScreenshot(Display.DEFAULT_DISPLAY, Runnable::run, new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult r) {
                    try (HardwareBuffer hb = r.getHardwareBuffer()) {
                        Bitmap hw = Bitmap.wrapHardwareBuffer(hb, r.getColorSpace());
                        f.complete(hw.copy(Bitmap.Config.ARGB_8888, false));
                    } catch (Throwable t) { f.complete(-1); }
                }
                @Override public void onFailure(int code) { f.complete(code); }
            });
            Object r = f.get(10, TimeUnit.SECONDS);
            if (r instanceof Bitmap) return (Bitmap) r;
            if ((Integer) r != ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) return null;
            Thread.sleep(attempt == 0 ? 350 : 1100);
        }
        return null;
    }

    /** What is at a point right now: {package, label}. */
    String[] at(int x, int y) {
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            Rect r = new Rect();
            w.getBoundsInScreen(r);
            AccessibilityNodeInfo root = w.getRoot();
            if (!r.contains(x, y) || root == null) continue;
            AccessibilityNodeInfo[] best = new AccessibilityNodeInfo[1];
            deepest(root, x, y, best, 0);
            String pkg = root.getPackageName() == null ? null : root.getPackageName().toString();
            // Inside a toolbar or palette the thing under the finger counts, not the whole group.
            if (best[0] != null && !has(best[0].getText()) && !has(best[0].getContentDescription()) && group(best[0])) best[0] = named(best[0], x, y, 0);
            return new String[] {pkg, best[0] == null ? "" : label(best[0])};
        }
        return new String[] {null, ""};
    }

    private void deepest(AccessibilityNodeInfo n, int x, int y, AccessibilityNodeInfo[] best, int depth) {
        if (n == null || depth > 60 || !n.isVisibleToUser()) return;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (!r.contains(x, y)) return;
        if (n.isClickable() || n.isEditable()) best[0] = n;
        for (int i = 0; i < n.getChildCount(); i++) deepest(n.getChild(i), x, y, best, depth + 1);
    }

    // ---- Acting ----

    private volatile long actedAt;

    /** True during and just after the agent's own gesture, so it is not mistaken for the user's finger. */
    boolean justActed() { return SystemClock.uptimeMillis() - actedAt < 500; }

    void openChat() { startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }

    /** Presses a button directly, without a finger. */
    boolean click(AccessibilityNodeInfo n) {
        actedAt = SystemClock.uptimeMillis();
        return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    /** Moves a finger along x,y pairs. With "hold" it first rests on the start, which picks things up. */
    boolean stroke(float[] at, long hold, long ms) throws Exception {
        Path p = new Path();
        p.moveTo(at[0], at[1]);
        for (int i = 2; i < at.length; i += 2) p.lineTo(at[i], at[i + 1]);
        if (at.length < 4) return send(new GestureDescription.StrokeDescription(p, 0, Math.max(hold, ms)), Math.max(hold, ms));
        if (hold <= 0) return send(new GestureDescription.StrokeDescription(p, 0, ms), ms);
        Path rest = new Path();
        rest.moveTo(at[0], at[1]);
        GestureDescription.StrokeDescription down = new GestureDescription.StrokeDescription(rest, 0, hold, true);
        return send(down, hold) && send(down.continueStroke(p, 0, ms, false), ms);
    }

    private boolean send(GestureDescription.StrokeDescription s, long ms) throws Exception {
        return send(new GestureDescription.Builder().addStroke(s).build(), ms);
    }

    private boolean send(GestureDescription g0, long ms) throws Exception {
        actedAt = SystemClock.uptimeMillis() + ms;
        CompletableFuture<Boolean> f = new CompletableFuture<>();
        boolean sent = dispatchGesture(g0, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) { f.complete(true); }
            @Override public void onCancelled(GestureDescription g) { f.complete(false); }
        }, null);
        try { return sent && f.get(ms + 5000, TimeUnit.MILLISECONDS); } finally { actedAt = SystemClock.uptimeMillis(); }
    }

    /** Several fingers at the same time, each along its own path. "taps" repeats the touch quickly, as in a double tap. */
    boolean touch(List<float[]> fingers, int taps, long ms) throws Exception {
        GestureDescription.Builder b = new GestureDescription.Builder();
        for (int k = 0; k < taps; k++) for (float[] at : fingers) {
            Path p = new Path();
            p.moveTo(at[0], at[1]);
            for (int i = 2; i < at.length; i += 2) p.lineTo(at[i], at[i + 1]);
            b.addStroke(new GestureDescription.StrokeDescription(p, k * (ms + 90), ms));
        }
        return send(b.build(), taps * (ms + 90));
    }

    /** Moves a slider to a part of its range, 0 to 1. False when the control does not support that. */
    static boolean slide(AccessibilityNodeInfo n, float part) {
        AccessibilityNodeInfo.RangeInfo r = n.getRangeInfo();
        if (r == null || !n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)) return false;
        Bundle b = new Bundle();
        b.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, r.getMin() + (r.getMax() - r.getMin()) * part);
        return n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), b);
    }

    boolean gesture(int x1, int y1, int x2, int y2, long ms) throws Exception {
        return stroke(x1 == x2 && y1 == y2 ? new float[] {x1, y1} : new float[] {x1, y1, x2, y2}, 0, ms);
    }

    static boolean setText(AccessibilityNodeInfo n, String text) {
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
    }

    /** Finds the installed app whose name matches best, or null. Off-limits apps are never returned. */
    ResolveInfo findApp(String name) {
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        ResolveInfo best = null;
        String want = name.trim().toLowerCase();
        for (ResolveInfo r : getPackageManager().queryIntentActivities(q, 0)) {
            String l = r.loadLabel(getPackageManager()).toString().toLowerCase();
            if (l.equals(want)) { best = r; break; }
            if (best == null && !want.isEmpty() && l.contains(want)) best = r;
        }
        return best == null || offLimits(best.activityInfo.packageName) ? null : best;
    }

    void launch(ResolveInfo r) {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(r.activityInfo.packageName, r.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    String appName(String pkg) {
        if (pkg == null) return "";
        String cached = appNameCache.get(pkg);
        if (cached != null) return cached;
        String name;
        try {
            name = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            name = pkg;
        }
        appNameCache.put(pkg, name);
        return name;
    }

    private final java.util.Map<String, Boolean> gameCache = new java.util.concurrent.ConcurrentHashMap<>();

    /** True for apps that call themselves a game. */
    boolean game(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return gameCache.computeIfAbsent(pkg, k -> {
            try { return getPackageManager().getApplicationInfo(k, 0).category == android.content.pm.ApplicationInfo.CATEGORY_GAME; }
            catch (android.content.pm.PackageManager.NameNotFoundException e) { return false; }
        });
    }

    /** Puts text on the clipboard. */
    void copy(String text) {
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("Handroid", text));
    }

    /** Package now in front, or an empty string. */
    String front() {
        AccessibilityNodeInfo r = getRootInActiveWindow();
        return r == null || r.getPackageName() == null ? "" : r.getPackageName().toString();
    }

    /** The home screen and basic system surfaces, which need no permission to be shown. */
    boolean systemSurface(String pkg) {
        ResolveInfo home = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
        return pkg.isEmpty() || pkg.equals("android") || pkg.equals("com.android.systemui") || pkg.equals(getPackageName())
            || home != null && pkg.equals(home.activityInfo.packageName);
    }
}
