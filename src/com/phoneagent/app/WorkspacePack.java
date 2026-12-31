package com.phoneagent.app;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** A private folder with a shell, for the AI's own files and calculations. */
final class WorkspacePack {
    private static final String DIR = "workspace";
    private static final String BIN = "bin";
    private static final String WORK = "work";

    private WorkspacePack() {}

    static File root(Context c) {
        File f = new File(c.getFilesDir(), DIR);
        if (!f.exists()) f.mkdirs();
        return f;
    }

    static File binDir(Context c) {
        File f = new File(root(c), BIN);
        if (!f.exists()) f.mkdirs();
        return f;
    }

    static File workDir(Context c) {
        File f = new File(root(c), WORK);
        if (!f.exists()) f.mkdirs();
        return f;
    }

    /** A file in the workspace, or null when the path is not one. "path" is relative. */
    static File file(Context c, String path) {
        try {
            File work = workDir(c).getCanonicalFile(), f = (path.startsWith("/") ? new File(path) : new File(work, path)).getCanonicalFile();
            return f.getPath().startsWith(work.getPath() + "/") ? f : null;
        } catch (java.io.IOException e) { return null; }
    }

    /** Files directly in the workspace, newest first. */
    static File[] all(Context c) {
        File[] all = workDir(c).listFiles(File::isFile);
        if (all == null) return new File[0];
        java.util.Arrays.sort(all, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        return all;
    }

    /** The user's own results, newest first. */
    static String files(Context c, String words) {
        File[] all = workDir(c).listFiles(f -> f.isFile() && FileNames.matches(f.getName(), words));
        if (all == null || all.length == 0) return "";
        java.util.Arrays.sort(all, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(12, all.length); i++) b.append(i == 0 ? "" : ", ").append(all[i].getName()).append(" (").append(FileNames.size(all[i].length())).append(")");
        return b.toString();
    }

    static String status(Context c) {
        String files = files(c, "");
        return "Shell ready: sh, awk, sed, grep, sort, cut, tr, bc, find, tar, unzip, gzip, curl\n"
            + "Python: ready through run_python, with numpy, pandas, matplotlib, openpyxl, docx, pptx, pypdf, fpdf and PIL\n"
            + "Phone storage: " + (Files.access() ? "/sdcard" : "not allowed yet") + "\n"
            + "Workspace files: " + (files.isEmpty() ? "none" : files);
    }

    /** Tries the shell and the main Python libraries. */
    static String selfTest(Context c) {
        String shell = run(c, "echo shell ok", 10).summary();
        try {
            long began = android.os.SystemClock.uptimeMillis();
            PyBox.Result r = PyBox.run(c, TEST, new java.util.HashMap<>(), 120, () -> {});
            for (String f : r.files) if (f.startsWith("selftest")) new File(workDir(c), f).delete();
            String seen;
            File pic = new File(c.getCacheDir(), "selftest-ocr.png");
            try {
                android.graphics.Bitmap m = android.graphics.Bitmap.createBitmap(900, 200, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                p.setTextSize(64);
                m.eraseColor(android.graphics.Color.WHITE);
                new android.graphics.Canvas(m).drawText("Invoice total 4520", 60, 120, p);
                try (FileOutputStream o = new FileOutputStream(pic)) { m.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); }
                long t = android.os.SystemClock.uptimeMillis();
                seen = (Ocr.read(c, pic, "both", 1, () -> {}).contains("4520") ? "ok" : "FAIL") + " (" + (android.os.SystemClock.uptimeMillis() - t) + " ms)";
            } catch (java.io.IOException | RuntimeException | UnsatisfiedLinkError e) { seen = "FAIL " + e; }
            finally { pic.delete(); }
            Web web = new Web();
            shell += "\nText recognition " + seen + "\nWeb search " + (web.search("Android").startsWith("Results") ? "ok" : "FAIL");
            return shell + "\nPython exit=" + r.status + " after " + (android.os.SystemClock.uptimeMillis() - began) + " ms\n" + r.output + r.problem + "\nFiles: " + r.files;
        } catch (java.io.IOException | InterruptedException e) { return shell + "\nPython: " + e; }
    }

    private static final String TEST = String.join("\n",
        "import sys, time, os; t = time.time()",
        "def ok(name, f):",
        "    global t",
        "    try: r = f()",
        "    except BaseException as e: r = 'FAIL %s: %s' % (type(e).__name__, str(e)[:200])",
        "    print('%s %s (%d ms)' % (name, r or 'ok', (time.time() - t) * 1000)); t = time.time()",
        "def data():",
        "    import pandas as pd",
        "    d = pd.DataFrame({'fruit': ['apple', 'mango'], 'price': [2.5, 4]}); d.to_csv('selftest.csv', index=False)",
        "    assert pd.read_csv('selftest.csv').price.mean() == 3.25",
        "    d.to_excel('selftest.xlsx', index=False); assert len(pd.read_excel('selftest.xlsx')) == 2",
        "def chart():",
        "    import matplotlib.pyplot as plt",
        "    plt.bar(['a', 'b'], [1, 2]); plt.title('Test'); plt.savefig('selftest.png'); plt.close(); assert os.path.getsize('selftest.png') > 3000",
        "    plt.figure().add_subplot(projection='3d'); plt.close()",
        "def word():",
        "    import docx",
        "    d = docx.Document(); d.add_heading('Test'); d.save('selftest.docx'); assert docx.Document('selftest.docx').paragraphs[0].text == 'Test'",
        "def slides():",
        "    import pptx",
        "    p = pptx.Presentation(); p.slides.add_slide(p.slide_layouts[0]); p.save('selftest.pptx')",
        "def pdf():",
        "    import fpdf, pypdf",
        "    p = fpdf.FPDF(); p.add_page(); p.set_font('Helvetica', size=16); p.cell(text='Hello'); p.output('selftest.pdf')",
        "    import handdocs; assert handdocs.invoice('selftest-invoice.pdf', 'A', 'B', [('x', 2, 5)], tax_percent=10) == '11.00'; assert '11.00' in handdocs.describe('selftest-invoice.pdf')",
        "    assert 'Hello' in pypdf.PdfReader('selftest.pdf').pages[0].extract_text()",
        "def picture():",
        "    from PIL import Image",
        "    Image.new('RGB', (50, 50), 'red').save('selftest.jpg'); assert Image.open('selftest.jpg').size == (50, 50)",
        "def solve():",
        "    import numpy as np",
        "    assert np.allclose(np.linalg.solve([[2., 0], [0, 4]], [2, 4]), 1)",
        "def closed():",
        "    import socket",
        "    try: socket.create_connection(('1.1.1.1', 443), 3); return 'FAIL: internet is open'",
        "    except OSError: pass",
        "    for p in ('/data/data/com.phoneagent.app', '/data/user/0/com.phoneagent.app/shared_prefs', '/sdcard/Download'):",
        "        try: os.listdir(p); return 'FAIL: can read ' + p",
        "        except OSError: pass",
        "print('Python', sys.version.split()[0])",
        "for f in (solve, data, chart, word, slides, pdf, picture, closed): ok(f.__name__, f)");

    /** Deletes user-created files inside workspace/work (preserving storage symlinks). */
    static int clearWork(Context c) {
        File work = workDir(c);
        File[] list = work.listFiles();
        if (list == null) return 0;
        int removed = 0;
        for (File f : list) {
            if ("storage".equals(f.getName())) continue;
            if (deleteTree(f)) removed++;
        }
        return removed;
    }

    private static boolean deleteTree(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        return f.delete();
    }

    /** Executes a guarded shell command inside the private workspace. */
    static Result run(Context c, String cmd, int timeoutSeconds) {
        String block = ShellGuard.blocked(cmd);
        return block != null ? new Result(126, "", block, false) : exec(c, cmd, timeoutSeconds);
    }

    private static Result exec(Context c, String cmd, int timeoutSeconds) {
        int limit = ShellGuard.clampTimeout(timeoutSeconds);
        File bin = binDir(c);
        File cwd = workDir(c);
        try {
            ProcessBuilder pb = new ProcessBuilder("/system/bin/sh", "-c", cmd);
            pb.directory(cwd);
            pb.redirectErrorStream(true);
            Map<String, String> env = pb.environment();
            String oldPath = env.getOrDefault("PATH", "/system/bin:/system/xbin");
            env.put("PATH", bin.getAbsolutePath() + ":" + oldPath);
            env.put("HOME", cwd.getAbsolutePath());
            env.put("TMPDIR", c.getCacheDir().getAbsolutePath());
            env.put("SDCARD", "/sdcard");
            env.put("DOWNLOADS", "/sdcard/Download");
            env.put("DOCUMENTS", "/sdcard/Documents");
            env.put("PICTURES", "/sdcard/Pictures");
            Process p = pb.start();
            p.getOutputStream().close(); // A command that waits for typing ends at once.
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            Thread reader = new Thread(() -> {
                try (InputStream in = p.getInputStream()) {
                    byte[] chunk = new byte[4096];
                    int n;
                    while ((n = in.read(chunk)) != -1) {
                        if (buf.size() < ShellGuard.MAX_OUTPUT_BYTES + 1024) buf.write(chunk, 0, n);
                    }
                } catch (Exception ignored) {}
            });
            reader.start();
            boolean finished = p.waitFor(limit, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                reader.join(500);
                return new Result(124, ShellGuard.trimOutput(buf.toString(StandardCharsets.UTF_8)),
                    "Timed out after " + limit + " s.", true);
            }
            reader.join(1000);
            return new Result(p.exitValue(), ShellGuard.trimOutput(buf.toString(StandardCharsets.UTF_8)), "", false);
        } catch (Exception e) {
            return new Result(1, "", "Error: " + e.getMessage(), false);
        }
    }

    static final class Result {
        final int code;
        final String output;
        final String error;
        final boolean timedOut;

        Result(int code, String output, String error, boolean timedOut) {
            this.code = code;
            this.output = output;
            this.error = error;
            this.timedOut = timedOut;
        }

        String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append("exit=").append(code);
            if (timedOut) sb.append(" (timed out)");
            if (!error.isEmpty()) sb.append("\n").append(error);
            if (!output.isEmpty()) sb.append("\n").append(output);
            return sb.toString();
        }
    }
}
