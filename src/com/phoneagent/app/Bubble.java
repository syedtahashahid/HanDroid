package com.phoneagent.app;

import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/** The small logo at the edge of the screen. It stays while Handroid is not in use; a tap starts listening, a drag moves it or puts it away. */
final class Bubble {
    static final int SIZE = 48, EDGE = 8;
    private final AgentService service;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable check = this::check;
    private ImageView logo;
    private TextView away;
    private WindowManager.LayoutParams at;

    Bubble(AgentService s) {
        service = s;
        wm = s.getSystemService(WindowManager.class);
    }

    static boolean on(android.content.Context c) { return Prefs.of(c).getBoolean("bubble", true); }

    // The place is shared with the small panel, so one turns into the other on the spot.
    static boolean left(android.content.Context c) { return Prefs.of(c).getBoolean("bubbleLeft", false); }
    static void keep(android.content.Context c, boolean left, float y) { Prefs.of(c).edit().putBoolean("bubbleLeft", left).putFloat("bubbleY", y).apply(); }
    static int top(AgentService s) {
        float d = s.getResources().getDisplayMetrics().density;
        int h = s.size().y;
        return FileNames.between(Math.round(h * Prefs.of(s).getFloat("bubbleY", 0.6f)), Math.round(40 * d), h - Math.round((SIZE + 72) * d));
    }

    /** Looks again whether the logo should be there. It goes at once, but comes only when things have settled. */
    void refresh() {
        main.post(() -> {
            main.removeCallbacks(check);
            if (logo != null && !wanted()) remove(); else main.postDelayed(check, 350);
        });
    }

    private boolean wanted() { return !service.panel && fits(); }

    /** Shows the logo without the usual pause, because the panel is just turning into it. */
    void now() {
        main.removeCallbacks(check);
        check();
    }

    /** True when the logo belongs on the screen once the panel is gone. */
    boolean fits() {
        if (App.shown() || service.getSystemService(KeyguardManager.class).isKeyguardLocked()) return false;
        // A resting conversation always needs it, because a tap is the way back.
        return service.resting() || on(service) && !Prefs.of(service).getBoolean("bubbleAway", false);
    }

    private void check() {
        if (AgentService.instance != service || !wanted()) { remove(); return; }
        if (logo == null) add(); else place();
    }

    void remove() {
        main.removeCallbacks(check);
        if (logo != null) wm.removeViewImmediate(logo);
        logo = null;
        target(false);
    }

    private int dp(int v) { return Math.round(v * service.getResources().getDisplayMetrics().density); }

    private static WindowManager.LayoutParams window(int w, int h) {
        return new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
    }

    /** At its side, as high as the user left it. Also right after the screen was turned. */
    private void place() {
        android.graphics.Point z = service.size();
        at.x = left(service) ? dp(EDGE) : z.x - dp(SIZE + EDGE);
        at.y = top(service);
        wm.updateViewLayout(logo, at);
    }

    /** The round logo. The small panel shows the same one, in the same place. */
    static ImageView face(android.content.Context c) {
        ImageView v = new ImageView(c);
        v.setImageResource(R.drawable.logo_round);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(Math.max(1, Math.round(c.getResources().getDisplayMetrics().density)), Color.rgb(122, 60, 200));
        v.setForeground(ring);
        return v;
    }

    private void add() {
        ImageView v = face(service);
        v.setContentDescription("Talk to Handroid");
        v.setOnClickListener(x -> tap());
        at = window(dp(SIZE), dp(SIZE));
        at.gravity = Gravity.TOP | Gravity.START;
        float[] from = new float[4];
        boolean[] moved = new boolean[1];
        v.setOnTouchListener((x, e) -> {
            float dx = e.getRawX() - from[0], dy = e.getRawY() - from[1];
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    from[0] = e.getRawX(); from[1] = e.getRawY(); from[2] = at.x; from[3] = at.y;
                    moved[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!moved[0] && Math.hypot(dx, dy) < dp(8)) return true;
                    if (!moved[0]) target(true);
                    moved[0] = true;
                    at.x = Math.round(from[2] + dx);
                    at.y = Math.round(from[3] + dy);
                    wm.updateViewLayout(v, at);
                    if (away != null) away.setAlpha(onTarget() ? 1f : 0.75f);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved[0]) x.performClick(); else drop();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    target(false);
                    place();
                    return true;
                default: return true;
            }
        });
        logo = v;
        wm.addView(v, at);
        place();
    }

    private boolean onTarget() {
        android.graphics.Point z = service.size();
        return at.y > z.y - dp(180) && Math.abs(at.x + dp(SIZE) / 2 - z.x / 2) < dp(90);
    }

    private void drop() {
        android.graphics.Point z = service.size();
        boolean gone = onTarget();
        target(false);
        if (gone) {
            Prefs.of(service).edit().putBoolean("bubbleAway", true).apply();
            if (service.resting()) service.stopTask("the logo was put away");
            remove();
            Toast.makeText(service, "The logo comes back when you open Handroid", Toast.LENGTH_SHORT).show();
            return;
        }
        keep(service, at.x + dp(SIZE) / 2 < z.x / 2, at.y / (float) z.y);
        place();
    }

    /** The place at the bottom to drop the logo on to hide it. */
    private void target(boolean on) {
        if (away != null) wm.removeViewImmediate(away);
        away = null;
        if (!on) return;
        Ui ui = new Ui(service);
        away = ui.text("✕  Hide", 16, ui.text);
        away.setGravity(Gravity.CENTER);
        away.setBackground(ui.shape(ui.raised, 28));
        WindowManager.LayoutParams p = window(dp(140), dp(56));
        p.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        p.y = dp(72);
        wm.addView(away, p);
    }

    private void tap() {
        if (service.wakeBubble()) return;
        // A typed task is at work in the chat: show it.
        if (service.working()) { service.openChat(); return; }
        service.startActivity(new Intent(service, RunActivity.class).setAction("talk").putExtra("stay", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
