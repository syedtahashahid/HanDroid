package com.phoneagent.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.pdf.PdfRenderer;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A file as a row with a small picture of it. A tap opens it in the app the user has chosen for that kind of file. */
final class FileCard {
    private FileCard() {}

    private static final int SIDE = 52;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> SEEN = new LruCache<>(40);

    static View row(Ui ui, File f, int back) {
        boolean there = f.isFile();
        String end = FileNames.ending(f.getName()).toUpperCase(Locale.ROOT);
        LinearLayout r = ui.row();
        r.setBackground(ui.pressable(back, 14));
        r.setPadding(ui.dp(8), ui.dp(8), ui.dp(14), ui.dp(8));
        r.setMinimumHeight(ui.dp(SIDE + 16));
        FrameLayout box = new FrameLayout(ui.c);
        box.setBackground(ui.shape(ui.mine, 10));
        box.setClipToOutline(true);
        TextView kind = ui.text(end.isEmpty() ? "FILE" : end.length() > 4 ? end.substring(0, 4) : end, 13, ui.onMine);
        kind.setTypeface(Typeface.DEFAULT_BOLD);
        kind.setGravity(Gravity.CENTER);
        box.addView(kind, new FrameLayout.LayoutParams(-1, -1));
        ImageView pic = new ImageView(ui.c);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        box.addView(pic, new FrameLayout.LayoutParams(-1, -1));
        r.addView(box, new LinearLayout.LayoutParams(ui.dp(SIDE), ui.dp(SIDE)));
        LinearLayout words = ui.column();
        TextView name = ui.text(f.getName(), 15, there ? ui.text : ui.soft);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        words.addView(name);
        words.addView(ui.text(there ? FileNames.size(f.length()) + "  ·  Tap to open" : "No longer on this phone", 13, ui.soft));
        LinearLayout.LayoutParams p = Ui.rest();
        p.leftMargin = ui.dp(12);
        r.addView(words, p);
        r.setContentDescription(f.getName() + (there ? ", open" : ", no longer on this phone"));
        if (!there) return r;
        r.setOnClickListener(v -> open(ui.c, f));
        String key = f.getPath() + f.lastModified();
        Bitmap b = SEEN.get(key);
        if (b != null) pic.setImageBitmap(b);
        else if (end.equals("PDF") || FileNames.kind(f.getName()).equals("photo")) WORK.execute(() -> {
            Bitmap made = small(f, end.equals("PDF"), ui.dp(SIDE));
            if (made == null) return;
            SEEN.put(key, made);
            MAIN.post(() -> pic.setImageBitmap(made));
        });
        return r;
    }

    private static Bitmap small(File f, boolean pdf, int side) {
        try {
            if (!pdf) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f), (d, info, s) -> {
                float k = Math.min(1f, 1.5f * side / Math.min(info.getSize().getWidth(), info.getSize().getHeight()));
                d.setTargetSize(Math.max(1, Math.round(info.getSize().getWidth() * k)), Math.max(1, Math.round(info.getSize().getHeight() * k)));
            });
            try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer r = new PdfRenderer(fd); PdfRenderer.Page p = r.openPage(0)) {
                // The top of the page, where the title is.
                Bitmap b = Bitmap.createBitmap(side * 2, side * 2, Bitmap.Config.ARGB_8888);
                b.eraseColor(Color.WHITE);
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.setScale(side * 2f / p.getWidth(), side * 2f / p.getWidth());
                p.render(b, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return b;
            }
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) { return null; }
    }

    /** Other apps cannot see the workspace, so a file from there is first copied to Download/Handroid. */
    private static void open(Context c, File f) {
        WORK.execute(() -> {
            String said;
            try {
                File g = f;
                if (WorkspacePack.file(c, f.getPath()) != null) {
                    if (!Files.access()) throw new java.io.IOException("Allow file access under Settings, Background and access");
                    g = Files.publish(f);
                }
                said = Files.open(c, g, null);
            } catch (Exception e) { said = "It could not be opened" + (e.getMessage() == null ? "" : ": " + e.getMessage()); }
            String s = said;
            if (!s.startsWith("Opened")) MAIN.post(() -> Toast.makeText(c, s, Toast.LENGTH_LONG).show());
        });
    }
}
