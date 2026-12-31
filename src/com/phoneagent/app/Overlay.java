package com.phoneagent.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.json.JSONArray;

/** Floating panel, question cards and drawings shown above other apps. Public methods are called from the agent thread. */
final class Overlay {
    private final AccessibilityService service;
    private final WindowManager wm;
    private final Runnable onStop, onTouch;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Ui ui;
    static final int LISTENING = Color.rgb(162, 77, 255), THINKING = Color.rgb(160, 156, 178), ACTING = Color.rgb(64, 190, 120), PAUSED = Color.rgb(130, 126, 146);
    /** Rings and arrows that show the user a place. Orange stands out on every app. */
    private static final int MARK = Color.rgb(255, 122, 0);
    /** Kinds of question card. */
    static final int NONE = 0, CONFIRM = 1, ASK = 2, HAND_OVER = 3;
    private LinearLayout bar, parts;
    private Wave wave;
    private TextView status, captions, steps, type;
    private final List<String> done = new ArrayList<>();
    private volatile LinearLayout typing;
    private boolean closed;
    /** No panel while the work happens in the chat. Questions to the user still appear. */
    volatile boolean quiet;
    /** A spoken conversation: while there is no panel, its state is shown in the chat. */
    volatile boolean talk;
    private volatile String last = "Listening…";

    /** Moves a conversation between the chat and the panel. */
    void tuck(boolean in) {
        if (quiet == in) return;
        quiet = in;
        Chat.live(in ? last : null);
        main.post(() -> {
            if (!in) { if (!closed && bar == null) { build(); status.setText(last); } return; }
            closeTypeBox();
            if (bar != null) wm.removeView(bar);
            bar = null;
            ((AgentService) service).panel(false);
        });
    }
    private final Consumer<String> onTyped;
    private Runnable resume;
    volatile int kind = NONE;
    private volatile ArrayBlockingQueue<String> pending;
    private static final String CANCEL = "\u0000cancel";

    /** "onTouch" runs on the main thread when the user touches the screen outside the panel. */
    Overlay(AccessibilityService s, Runnable onStop, Consumer<String> onTyped, Runnable onTouch) {
        this.onTyped = onTyped;
        this.onTouch = onTouch;
        service = s;
        this.onStop = onStop;
        ui = new Ui(s);
        wm = s.getSystemService(WindowManager.class);
    }

    private int dp(int v) { return ui.dp(v); }

    private LinearLayout box() {
        LinearLayout l = ui.column();
        l.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable g = ui.shape(ui.card, 20);
        g.setStroke(dp(1), ui.line);
        l.setBackground(g);
        l.setElevation(dp(6));
        return l;
    }

    private WindowManager.LayoutParams params(int gravity, boolean focusable) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            | (focusable ? 0 : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
            Math.min(service.getResources().getDisplayMetrics().widthPixels - dp(24), dp(420)), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT);
        p.gravity = gravity | Gravity.CENTER_HORIZONTAL;
        p.y = dp(36);
        return p;
    }

    /** Shows what is happening now. Tap the panel to make it larger or smaller, drag it to move it. */
    void show(String s) {
        if (quiet && talk) { last = s; Chat.live(s); }
        main.post(() -> {
            if (closed || quiet || resume != null) return;
            if (bar == null) build();
            status.setText(s);
        });
    }

    /** Listening, thinking or acting. */
    void state(int colour) { main.post(() -> { if (wave != null && resume == null) wave.state(colour); }); }

    /** Microphone level from 0 to 1. Called on the main thread. */
    void level(float v) { if (wave != null) wave.level(v); }

    /** Live captions of both sides of the conversation. */
    void caption(String who, String text) {
        if (quiet && talk) Chat.live(who.equals("You") ? "You: " + text : last);
        main.post(() -> {
            if (bar == null) return;
            captions.setText(who + ": " + text);
            captions.setVisibility(View.VISIBLE);
        });
    }

    void step(String text) {
        main.post(() -> {
            if (bar == null) return;
            done.add(text);
            steps.setText(String.join("\n", done.subList(Math.max(0, done.size() - 8), done.size())));
        });
    }

    void clearSteps() {
        main.post(() -> {
            done.clear();
            if (bar == null) return;
            steps.setText("No steps yet");
            parts.removeAllViews();
        });
    }

    /** The parts of a longer task. */
    void todo(JSONArray items) {
        main.post(() -> {
            if (bar == null) return;
            parts.removeAllViews();
            if (items.length() > 0) parts.addView(ui.todo(items));
        });
    }

    private void build() {
        bar = box();
        row = ui.row();
        logo = Bubble.face(service);
        logo.setLayoutParams(new LinearLayout.LayoutParams(dp(Bubble.SIZE), dp(Bubble.SIZE)));
        wave = new Wave(service, ui);
        wave.setLayoutParams(new LinearLayout.LayoutParams(dp(28), dp(24)));
        status = ui.text("", 15, ui.text);
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams rest = Ui.rest();
        rest.leftMargin = dp(12);
        status.setLayoutParams(rest);
        type = ui.button("Type", false, () -> { if (resume != null) goOn(); else typeBox(); });
        type.setLayoutParams(ui.beside(8));
        // The panel goes at once; the task needs a moment to end.
        stop = ui.icon(R.drawable.ic_stop, "Stop", ui.bad, ui.raised, 44, () -> { onStop.run(); closed = true; closeTypeBox(); fold(); });
        bar.addView(row);
        details = ui.column();
        captions = ui.text("", 14, ui.soft);
        captions.setMaxLines(3);
        captions.setEllipsize(TextUtils.TruncateAt.START);
        captions.setVisibility(View.GONE);
        details.addView(captions, ui.wide(8));
        parts = ui.column();
        details.addView(parts);
        steps = ui.text("No steps yet", 13, ui.soft);
        details.addView(steps, ui.wide(8));
        bar.addView(details);
        place = params(Gravity.TOP, false);
        place.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        float[] from = new float[4];
        boolean[] moved = new boolean[1];
        bar.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_OUTSIDE) { onTouch.run(); return false; }
            if (e.getAction() == MotionEvent.ACTION_DOWN) { from[0] = e.getRawX(); from[1] = e.getRawY(); from[2] = place.x; from[3] = place.y; moved[0] = false; }
            float dx = e.getRawX() - from[0], dy = e.getRawY() - from[1];
            if (e.getAction() == MotionEvent.ACTION_MOVE && (moved[0] || Math.hypot(dx, dy) > dp(8))) {
                moved[0] = true;
                // The small form is placed from its own side of the screen.
                if (!large) place.x = Math.round(from[2] + (Bubble.left(service) ? dx : -dx));
                place.y = Math.max(0, Math.round(from[3] + dy));
                wm.updateViewLayout(bar, place);
            }
            if (e.getAction() == MotionEvent.ACTION_UP) {
                if (!moved[0]) size(!large, 8000);
                else if (!large) {
                    android.graphics.Point z = ((AgentService) service).size();
                    int middle = place.x + bar.getWidth() / 2;
                    Bubble.keep(service, (Bubble.left(service) ? middle : z.x - middle) < z.x / 2, place.y / (float) z.y);
                    size(false, 0);
                }
            }
            return true;
        });
        large = false;
        arrange();
        wm.addView(bar, place);
        ((AgentService) service).panel(true);
    }

    /** Turns the panel into the small logo: everything but the logo fades, and the logo stays where it is. */
    private void fold() {
        main.removeCallbacks(shrink);
        if (bar == null) return;
        View old = bar;
        AgentService s = (AgentService) service;
        bar = null;
        resume = null;
        if (large || old.getVisibility() != View.VISIBLE || !s.bubbleFits()) { s.folded(); wm.removeView(old); return; }
        fade(old, () -> { s.folded(); main.postDelayed(() -> wm.removeView(old), 60); });
    }

    private void fade(View panel, Runnable then) {
        panel.setElevation(0);
        wave.animate().alpha(0).setDuration(160).start();
        stop.animate().alpha(0).setDuration(160).start();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(255, 0).setDuration(160);
        a.addUpdateListener(x -> panel.getBackground().setAlpha((Integer) x.getAnimatedValue()));
        a.start();
        // Not tied to the animation, which phones can switch off.
        main.postDelayed(then, 170);
    }

    private void unfade() {
        bar.setElevation(dp(6));
        bar.getBackground().setAlpha(255);
        for (View v : new View[] {wave, stop}) { v.animate().cancel(); v.setAlpha(1); }
    }

    private LinearLayout row;
    private ImageView logo, stop;
    private LinearLayout details;
    private WindowManager.LayoutParams place;
    /** The full panel with words and buttons. Otherwise only the logo, the voice bars and Stop are shown. */
    private boolean large;
    private final Runnable shrink = () -> size(false, 0);

    /** Opens the panel, for good when "ms" is 0, or makes it small again. Runs on the main thread. */
    private void size(boolean big, long ms) {
        main.removeCallbacks(shrink);
        if (bar == null) return;
        // While the user has control, Continue has to stay in reach.
        large = big || resume != null;
        arrange();
        wm.updateViewLayout(bar, place);
        if (big && ms > 0) main.postDelayed(shrink, ms);
    }

    private void arrange() {
        int words = large ? View.VISIBLE : View.GONE;
        status.setVisibility(words);
        type.setVisibility(words);
        details.setVisibility(words);
        bar.setContentDescription(large ? null : "Handroid is at work. Tap for details.");
        // The logo is on the side of the screen edge, exactly where it floats when nothing happens.
        View[] order = large ? new View[] {wave, status, type, stop} : Bubble.left(service) ? new View[] {logo, wave, stop} : new View[] {stop, wave, logo};
        row.removeAllViews();
        for (View v : order) row.addView(v);
        LinearLayout.LayoutParams w = (LinearLayout.LayoutParams) wave.getLayoutParams(), e = (LinearLayout.LayoutParams) stop.getLayoutParams();
        w.leftMargin = w.rightMargin = dp(large ? 0 : 10);
        e.leftMargin = dp(large ? 8 : 0);
        int side = dp(large ? 16 : 4), top = dp(large ? 12 : 4);
        bar.setPadding(side, top, side, top);
        ((GradientDrawable) bar.getBackground()).setCornerRadius(dp(large ? 20 : 28));
        WindowManager.LayoutParams p = params(Gravity.TOP, false);
        place.width = large ? p.width : WindowManager.LayoutParams.WRAP_CONTENT;
        place.gravity = large ? p.gravity : Gravity.TOP | (Bubble.left(service) ? Gravity.LEFT : Gravity.RIGHT);
        place.x = large ? 0 : dp(Bubble.EDGE - 4);
        // The small form sits where the idle logo was.
        place.y = large ? p.y : Math.max(0, Bubble.top(((AgentService) service)) - dp(4));
    }

    /** The files of the last request, to open with a tap. */
    void files(List<String> paths) {
        main.post(() -> { if (bar != null && !paths.isEmpty()) { rows(parts, paths); size(true, 15000); } });
    }

    private void rows(LinearLayout l, List<String> paths) {
        for (int i = 0; i < Math.min(3, paths.size()); i++) l.addView(FileCard.row(ui, new java.io.File(paths.get(i)), ui.raised), ui.wide(8));
        if (paths.size() > 3) l.addView(ui.text(paths.size() - 3 + " more in the chat", 13, ui.soft), ui.wide(6));
    }

    /** Shows that the user has control, with a Continue button. Called on the main thread. */
    void hold(Runnable onContinue) {
        if (bar == null) return;
        status.setText("Paused, you have control");
        wave.state(PAUSED);
        type.setText("Continue");
        type.setTextColor(ui.onAccent);
        type.setBackground(ui.pressable(ui.accent, 22));
        resume = onContinue;
        size(true, 0);
    }

    private void goOn() {
        Runnable r = resume;
        unhold();
        if (r != null) r.run();
    }

    private void unhold() {
        if (resume == null || bar == null) return;
        resume = null;
        status.setText("Continuing…");
        type.setText("Type");
        type.setTextColor(ui.text);
        type.setBackground(ui.pressable(ui.raised, 22));
        size(false, 0);
    }

    /** Ends the pause because the user spoke or stopped the task. */
    void release() { main.post(this::unhold); }

    /** Shows how a typed task ended for a few seconds. Tap it to open the chat. */
    void finish(String result, boolean good, List<String> files) {
        main.post(() -> {
            if (bar == null) { closed = true; return; }
            closed = true;
            ((AgentService) service).panel(false);
            closeTypeBox();
            View old = bar;
            wm.removeView(old);
            bar = null;
            LinearLayout l = box();
            TextView head = ui.text(good ? "✓  Done" : "Not finished", 15, good ? ui.good : ui.bad);
            l.addView(head);
            TextView t = ui.text(result, 15, ui.text);
            t.setMaxLines(6);
            t.setEllipsize(TextUtils.TruncateAt.END);
            l.addView(t, ui.wide(4));
            rows(l, files);
            l.addView(ui.text("Tap to open the chat", 13, ui.soft), ui.wide(6));
            Runnable gone = () -> { if (l.isAttachedToWindow()) wm.removeView(l); };
            l.setOnClickListener(v -> { gone.run(); ((AgentService) service).openChat(); });
            wm.addView(l, params(Gravity.TOP, false));
            main.postDelayed(gone, files.isEmpty() ? 8000 : 15000);
        });
    }

    /** Lets the user type to the agent instead of speaking. */
    private void typeBox() {
        if (typing != null || closed) return;
        LinearLayout l = box();
        EditText field = field("Type to Handroid");
        l.addView(field);
        LinearLayout row = ui.row();
        row.setGravity(Gravity.END);
        row.addView(ui.button("Cancel", false, this::closeTypeBox));
        row.addView(ui.button("Send", true, () -> {
            String t = field.getText().toString().trim();
            closeTypeBox();
            if (!t.isEmpty()) onTyped.accept(t);
        }), ui.beside(8));
        l.addView(row, ui.wide(12));
        typing = l;
        wm.addView(l, params(Gravity.CENTER_VERTICAL, true));
        field.requestFocus();
    }

    private EditText field(String hint) {
        EditText f = new EditText(service);
        f.setTextColor(ui.text);
        f.setHintTextColor(ui.soft);
        f.setHint(hint);
        f.setTextSize(16);
        f.setBackground(ui.shape(ui.raised, 14));
        f.setPadding(dp(14), dp(12), dp(14), dp(12));
        return f;
    }

    private void closeTypeBox() {
        if (typing != null) wm.removeViewImmediate(typing);
        typing = null;
    }

    /** True while the type box is open. The agent waits, so it does not act under the user's hands. */
    boolean userTyping() { return typing != null; }

    // ---- Drawing on the screen ----

    /** Draws a ring at a point for a moment. Touches pass through it. */
    void ring(int x, int y, long ms) { draw(() -> new Marks(service, x, y, -1, -1, ""), ms); }

    /** Shows the user where to tap, or with a second point where to swipe, with a label. */
    void point(int x, int y, int toX, int toY, String label, long ms) { draw(() -> new Marks(service, x, y, toX, toY, label), ms); }

    private void draw(Supplier<View> make, long ms) {
        main.post(() -> {
            if (closed) return;
            View v = make.get();
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
            p.gravity = Gravity.TOP | Gravity.START;
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            p.setFitInsetsTypes(0);
            wm.addView(v, p);
            main.postDelayed(() -> wm.removeView(v), ms);
        });
    }

    /** A ring or arrow with a label that stays inside the screen. */
    private static final class Marks extends View {
        private final int x, y, toX, toY;
        private final String label;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint words = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final float d;

        Marks(Context c, int x, int y, int toX, int toY, String label) {
            super(c);
            this.x = x; this.y = y; this.toX = toX; this.toY = toY; this.label = label;
            d = c.getResources().getDisplayMetrics().density;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(5 * d);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setColor(MARK);
            fill.setColor(Color.rgb(24, 32, 36));
            words.setColor(Color.WHITE);
            words.setTextSize(17 * c.getResources().getDisplayMetrics().scaledDensity);
        }

        private void arrow(Canvas c, float x1, float y1, float x2, float y2) {
            c.drawLine(x1, y1, x2, y2, line);
            double a = Math.atan2(y2 - y1, x2 - x1);
            Path p = new Path();
            p.moveTo((float) (x2 - 18 * d * Math.cos(a - 0.5)), (float) (y2 - 18 * d * Math.sin(a - 0.5)));
            p.lineTo(x2, y2);
            p.lineTo((float) (x2 - 18 * d * Math.cos(a + 0.5)), (float) (y2 - 18 * d * Math.sin(a + 0.5)));
            c.drawPath(p, line);
        }

        @Override protected void onDraw(Canvas c) {
            float r = 34 * d;
            if (toX >= 0) arrow(c, x, y, toX, toY); else c.drawCircle(x, y, r, line);
            if (label.isEmpty()) return;
            int room = (int) Math.min(getWidth() - 56 * d, 300 * d);
            StaticLayout t = StaticLayout.Builder.obtain(label, 0, label.length(), words, room).setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(4)
                .setEllipsize(TextUtils.TruncateAt.END).build();
            float w = 0;
            for (int i = 0; i < t.getLineCount(); i++) w = Math.max(w, t.getLineWidth(i));
            float pad = 12 * d, gap = 34 * d;
            float high = Math.min(y, toX >= 0 ? toY : y) - r, low = Math.max(y, toX >= 0 ? toY : y) + r;
            // Below the target when there is room, otherwise above it.
            boolean below = low + gap + t.getHeight() + 2 * pad < getHeight() - 60 * d;
            float top = below ? low + gap : Math.max(40 * d, high - gap - t.getHeight() - 2 * pad);
            float left = Math.max(12 * d, Math.min(getWidth() - w - 2 * pad - 12 * d, x - w / 2 - pad));
            if (toX < 0) arrow(c, x, below ? top : top + t.getHeight() + 2 * pad, x, below ? low + 6 * d : high - 6 * d);
            c.drawRoundRect(left, top, left + w + 2 * pad, top + t.getHeight() + 2 * pad, 14 * d, 14 * d, fill);
            c.save();
            // Right-to-left text is laid out from the right edge of its box.
            c.translate(left + pad - (t.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT ? room - w : 0), top + pad);
            t.draw(c);
            c.restore();
        }
    }

    /** Bars that follow the voice while listening, move while thinking and stand still otherwise. */
    private static final class Wave extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private int state = THINKING;
        private float level;

        Wave(Context c, Ui ui) {
            super(c);
            d = ui.dp(1);
            state(THINKING);
        }

        void state(int colour) {
            state = colour;
            level = 0;
            paint.setColor(colour);
            setContentDescription(colour == LISTENING ? "Listening" : colour == THINKING ? "Thinking" : colour == ACTING ? "Working" : "Paused");
            invalidate();
        }

        void level(float v) {
            level = Math.max(v, level * 0.7f);
            if (state == LISTENING) invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth() / 5f, mid = getHeight() / 2f;
            double now = SystemClock.uptimeMillis() / 180.0;
            for (int i = 0; i < 5; i++) {
                float k = state == LISTENING ? 0.18f + level * (i % 2 == 0 ? 0.55f : 0.82f) : state == THINKING ? 0.3f + 0.25f * (float) Math.sin(now + i)
                    : state == ACTING ? (i % 2 == 0 ? 0.35f : 0.7f) : 0.18f;
                float h = Math.max(2 * d, Math.min(1, k) * mid);
                c.drawRoundRect(i * w + w * 0.2f, mid - h, i * w + w * 0.75f, mid + h, w, w, paint);
            }
            if (state == THINKING) postInvalidateDelayed(60);
        }
    }

    /** Leaves only the small logo. Returns true when it was tapped, or false when the time is up. */
    boolean rest(long ms) throws InterruptedException {
        ArrayBlockingQueue<Boolean> tapped = new ArrayBlockingQueue<>(1);
        bubble = tapped;
        main.post(() -> {
            AgentService s = (AgentService) service;
            Runnable gone = () -> {
                // Tapped again or stopped meanwhile.
                if (bubble != tapped) return;
                s.folded();
                main.postDelayed(() -> { if (bubble == tapped && bar != null) bar.setVisibility(View.GONE); }, 60);
            };
            if (bar == null || large) { if (bar != null) { size(false, 0); bar.setVisibility(View.GONE); } gone.run(); } else fade(bar, gone);
        });
        try {
            return tapped.poll(ms, TimeUnit.MILLISECONDS) != null;
        } finally {
            bubble = null;
            main.post(() -> {
                if (bar != null) { size(false, 0); unfade(); bar.setVisibility(View.VISIBLE); captions.setVisibility(View.GONE); }
                ((AgentService) service).panel(bar != null);
            });
        }
    }

    private volatile ArrayBlockingQueue<Boolean> bubble;

    /** Does what a tap on the bubble does. False when there is no bubble. */
    boolean wakeBubble() { ArrayBlockingQueue<Boolean> b = bubble; return b != null && b.offer(true); }

    /** Hides or shows the bar and waits, so it is never in a screenshot or under a tap. */
    void visible(boolean on) throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        main.post(() -> {
            if (bar != null) bar.setVisibility(on ? View.VISIBLE : View.GONE);
            done.countDown();
        });
        done.await(2, TimeUnit.SECONDS);
        if (!on) Thread.sleep(150);
    }

    void close() {
        if (talk) Chat.live(null);
        ArrayBlockingQueue<String> q = pending;
        if (q != null) q.offer(CANCEL);
        main.post(() -> {
            closed = true;
            closeTypeBox();
            fold();
        });
    }

    /** Answers the open card for the user: "no" to refuse, or "text:" and a spoken answer. Never "yes". */
    void answer(String a) {
        ArrayBlockingQueue<String> q = pending;
        if (q != null && !a.equals("yes") && !a.equals("extra")) q.offer(a);
    }

    /** True only if the user tapped Allow within two minutes. */
    boolean confirm(String message) throws InterruptedException {
        return "yes".equals(card(message, "Allow", "Don't allow", false, 120, CONFIRM));
    }

    /** Asks to use an app. Returns "yes" for good, "extra" for this time only, or something else when not allowed. */
    String confirmApp(String message) throws InterruptedException {
        third = "Only now";
        try { return String.valueOf(card(message, "Allow", "Don't allow", false, 120, CONFIRM)); } finally { third = null; }
    }

    /** Shows a plan. Returns "yes", "extra" when the user wants a change, or something else when refused. */
    String plan(String text) throws InterruptedException {
        third = "Change";
        try { return String.valueOf(card(text, "Go ahead", "Cancel", false, 600, CONFIRM)); } finally { third = null; }
    }

    /** Label of a third button that answers "extra". */
    private volatile String third;

    /** Waits while the user does something themselves, such as entering a password. */
    boolean handOver(String message) throws InterruptedException {
        return "yes".equals(card(message, "Done", "Cancel", false, 600, HAND_OVER));
    }

    /** Returns the typed answer, or null if the user cancelled or did not answer. */
    String ask(String question) throws InterruptedException {
        String r = card(question, "Reply", "Cancel", true, 600, ASK);
        return r != null && r.startsWith("text:") ? r.substring(5) : null;
    }

    private String card(String message, String yes, String no, boolean input, int seconds, int what) throws InterruptedException {
        ArrayBlockingQueue<String> q = new ArrayBlockingQueue<>(1);
        pending = q;
        kind = what;
        String extra = third;
        LinearLayout[] view = new LinearLayout[1];
        main.post(() -> {
            LinearLayout l = box();
            // Long plans scroll, so the buttons always stay on the screen.
            ScrollView scroll = new ScrollView(service) {
                @Override protected void onMeasure(int w, int h) {
                    super.onMeasure(w, MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().heightPixels / 2, MeasureSpec.AT_MOST));
                }
            };
            scroll.addView(ui.text(message, 16, ui.text));
            l.addView(scroll);
            EditText f = input ? field("Your answer") : null;
            if (f != null) l.addView(f, ui.wide(12));
            LinearLayout row = ui.row();
            row.setGravity(Gravity.END);
            row.addView(ui.button(no, false, () -> q.offer("no")));
            if (extra != null) row.addView(ui.button(extra, false, () -> q.offer("extra")), ui.beside(8));
            row.addView(ui.button(yes, true, () -> q.offer(f == null ? "yes" : "text:" + f.getText())), ui.beside(8));
            l.addView(row, ui.wide(14));
            view[0] = l;
            wm.addView(l, params(input ? Gravity.CENTER_VERTICAL : Gravity.BOTTOM, input));
        });
        try {
            String r = q.poll(seconds, TimeUnit.SECONDS);
            if (CANCEL.equals(r)) throw new InterruptedException();
            return r;
        } finally {
            pending = null;
            kind = NONE;
            CountDownLatch gone = new CountDownLatch(1);
            main.post(() -> {
                if (view[0] != null) wm.removeViewImmediate(view[0]);
                gone.countDown();
            });
            try { gone.await(2, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }
}
