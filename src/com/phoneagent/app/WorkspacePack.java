package com.phoneagent.app;

import android.content.Context;
import android.os.Environment;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Termux-like native workspace inside the app's private directory.
 * Pre-seeds helper tools and shared-storage links, runs /system/bin/sh + toybox + awk/sed/grep/curl
 * immediately, and supports an optional arm64 BusyBox/Python runtime in bin/.
 */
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

    static boolean hasBusyBox(Context c) {
        File b = new File(binDir(c), "busybox");
        return b.isFile() && b.canExecute();
    }

    static boolean hasPython(Context c) {
        File p = new File(binDir(c), "python3");
        return p.isFile() && p.canExecute();
    }

    /** Seeds preinstalled helper scripts and media storage links inside the workspace. */
    static void ensureReady(Context c) {
        File bin = binDir(c);
        File work = workDir(c);
        writeTool(new File(bin, "media-ls"),
            "#!/system/bin/sh\n"
            + "for d in /sdcard/Download /sdcard/Documents /sdcard/Pictures /sdcard/DCIM; do\n"
            + "  if [ -d \"$d\" ]; then echo \"=== $d ===\"; ls -lt \"$d\" 2>/dev/null | head -n 15; fi\n"
            + "done\n");
        writeTool(new File(bin, "csv-info"),
            "#!/system/bin/sh\n"
            + "[ -f \"$1\" ] || { echo 'Usage: csv-info <file.csv>'; exit 1; }\n"
            + "echo \"rows=$(wc -l < \"$1\")\"\n"
            + "head -n 5 \"$1\"\n");
        writeTool(new File(bin, "doc-append"),
            "#!/system/bin/sh\n"
            + "[ $# -ge 2 ] || { echo 'Usage: doc-append <file> <text>'; exit 1; }\n"
            + "f=\"$1\"; shift; printf '%s\\n' \"$*\" >> \"$f\"\n");
        writeTool(new File(bin, "docx-text"),
            "#!/system/bin/sh\n"
            + "[ -f \"$1\" ] || { echo 'Usage: docx-text <file.docx>'; exit 1; }\n"
            + "unzip -p \"$1\" word/document.xml | sed 's/<\\/w:p>/\\n/g; s/<[^>]*>//g' | sed '/^$/d'\n");
        writeTool(new File(bin, "json-pretty"),
            "#!/system/bin/sh\n"
            + "[ -f \"$1\" ] || { echo 'Usage: json-pretty <file.json>'; exit 1; }\n"
            + "if command -v python3 >/dev/null 2>&1; then python3 -m json.tool \"$1\"; else cat \"$1\"; fi\n");
        if (Files.access()) {
            File storage = new File(work, "storage");
            if (!storage.exists()) storage.mkdirs();
            linkIfMissing(new File(storage, "Download"), Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
            linkIfMissing(new File(storage, "Documents"), Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS));
            linkIfMissing(new File(storage, "Pictures"), Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES));
        }
    }

    private static void writeTool(File f, String body) {
        try {
            if (!f.exists()) {
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            f.setExecutable(true, false);
        } catch (Exception ignored) {}
    }

    private static void linkIfMissing(File link, File target) {
        try {
            if (target != null && target.exists() && !link.exists()) {
                android.system.Os.symlink(target.getAbsolutePath(), link.getAbsolutePath());
            }
        } catch (Exception ignored) {}
    }

    static String status(Context c) {
        ensureReady(c);
        return "shell=ready (/system/bin/sh, toybox, awk, sed, grep, find, tar, unzip, curl, media-ls, csv-info, doc-append, docx-text, json-pretty)"
            + ", media_access=" + (Files.access() ? "granted (/sdcard, storage/Download, storage/Documents, storage/Pictures)" : "not granted")
            + ", busybox=" + (hasBusyBox(c) ? "installed" : "not downloaded")
            + ", python3=" + (hasPython(c) ? "installed" : "not downloaded")
            + ", cwd=" + workDir(c).getAbsolutePath();
    }

    /** Imports a local arm64 tar/tar.gz/tar.bz2 runtime archive into workspace root (extracting bin/ and lib/). */
    static String importRuntime(Context c, File archive) {
        if (archive == null || !archive.isFile()) return "Archive not found: " + (archive == null ? "null" : archive.getAbsolutePath());
        ensureReady(c);
        Result r = run(c, "tar -xf \"" + archive.getAbsolutePath().replace("\"", "\\\"") + "\" -C \"" + root(c).getAbsolutePath() + "\" && chmod 755 \"" + binDir(c).getAbsolutePath() + "\"/* 2>/dev/null || true", 60);
        return r.code == 0 ? "Imported runtime from " + archive.getName() + ".\n" + status(c) : "Import failed:\n" + r.summary();
    }

    /** Runs a quick built-in sanity check of shell, toybox, awk, and optional python3. */
    static String selfTest(Context c) {
        String cmd = "echo \"sh=ok\"; toybox --version 2>/dev/null || echo \"toybox=ok\"; "
            + "awk 'BEGIN{print \"awk=ok\"}'; "
            + "if command -v python3 >/dev/null 2>&1; then python3 --version; else echo \"python3=not installed\"; fi";
        return run(c, cmd, 10).summary();
    }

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
        if (block != null) return new Result(126, "", block, false);
        ensureReady(c);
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
            if (hasPython(c)) {
                env.put("PYTHONHOME", root(c).getAbsolutePath());
                env.put("PYTHONPATH", workDir(c).getAbsolutePath());
            }
            Process p = pb.start();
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
