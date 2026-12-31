package com.phoneagent.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The app's look in one place: colours for light and dark, and the few parts every screen uses. */
final class Ui {
    final Context c;
    final int back, card, raised, text, soft, accent, onAccent, mine, onMine, good, bad, line;

    Ui(Context c) {
        this.c = c;
        boolean dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        // Matte black, silver and violet, like the logo.
        back = dark ? 0xFF08080B : 0xFFF6F5F9;
        card = dark ? 0xFF15141B : 0xFFFFFFFF;
        raised = dark ? 0xFF25232F : 0xFFE9E6F1;
        text = dark ? 0xFFF1EFF6 : 0xFF17131F;
        soft = dark ? 0xFFABA7B9 : 0xFF5D5869;
        accent = dark ? 0xFFB07CFF : 0xFF6B1FD1;
        onAccent = dark ? 0xFF160029 : Color.WHITE;
        mine = dark ? 0xFF3A2168 : 0xFFE7DBFB;
        onMine = dark ? 0xFFF6F0FF : 0xFF24103F;
        good = dark ? 0xFF5FD08F : 0xFF187A45;
        bad = dark ? 0xFFFF8A78 : 0xFFB3341F;
        line = dark ? 0xFF343142 : 0xFFD9D5E3;
    }

    int dp(float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    GradientDrawable shape(int colour, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(colour);
        g.setCornerRadius(dp(radius));
        return g;
    }

    Drawable pressable(int colour, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x33888888), shape(colour, radius), shape(Color.WHITE, radius));
    }

    TextView text(String s, float size, int colour) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(colour);
        t.setLineSpacing(0, 1.12f);
        return t;
    }

    TextView heading(String s) {
        TextView t = text(Urdu.of(c, s), 14, soft);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(4), dp(20), dp(4), dp(8));
        t.setAccessibilityHeading(true);
        return t;
    }

    /** A button. The main one of a group is filled with the accent colour. */
    TextView button(String s, boolean primary, Runnable go) {
        TextView t = text(Urdu.of(c, s), 15, primary ? onAccent : text);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(44));
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        t.setBackground(pressable(primary ? accent : raised, 22));
        t.setOnClickListener(v -> go.run());
        t.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo n) {
                super.onInitializeAccessibilityNodeInfo(v, n);
                n.setClassName("android.widget.Button");
            }
        });
        return t;
    }

    ImageView icon(int drawable, String name, int tint, int background, int size, Runnable go) {
        ImageView i = new ImageView(c);
        i.setImageResource(drawable);
        i.setColorFilter(tint);
        i.setContentDescription(name);
        i.setBackground(pressable(background, size / 2f));
        int pad = dp((size - 24) / 2f * 0.9f);
        i.setPadding(pad, pad, pad, pad);
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        i.setOnClickListener(v -> go.run());
        return i;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout card() {
        LinearLayout l = column();
        l.setBackground(shape(card, 16));
        l.setPadding(dp(16), dp(12), dp(16), dp(12));
        return l;
    }

    LinearLayout.LayoutParams wide(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        return p;
    }

    static LinearLayout.LayoutParams rest() { return new LinearLayout.LayoutParams(0, -2, 1); }

    LinearLayout.LayoutParams beside(int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.leftMargin = dp(left);
        return p;
    }

    /** The parts of a longer task with a mark for each state. */
    LinearLayout todo(org.json.JSONArray items) {
        LinearLayout l = column();
        for (int i = 0; i < items.length(); i++) {
            org.json.JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            String s = o.optString("status");
            boolean done = s.equals("done"), doing = s.equals("doing");
            TextView t = text((done ? "✓  " : doing ? "▸  " : "○  ") + o.optString("text"), 14, done ? good : doing ? text : soft);
            if (doing) t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setPadding(0, dp(3), 0, dp(3));
            t.setContentDescription(o.optString("text") + (done ? ", done" : doing ? ", in progress" : ", not started"));
            l.addView(t);
        }
        return l;
    }
}
