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

    static boolean hasBusyBox(Context c) {
        File b = new File(binDir(c), "busybox");
        return b.isFile() && b.canExecute();
    }

    static boolean hasPython(Context c) {
        File p = new File(binDir(c), "python3");
        return p.isFile() && p.canExecute();
    }

    private static Boolean runs;

    /** Android usually forbids apps to start programs from their own folder. Tried once, with a tiny script. */
    static synchronized boolean canRunOwn(Context c) {
        if (runs != null) return runs;
        File f = new File(binDir(c), "probe");
        try {
            try (FileOutputStream out = new FileOutputStream(f)) { out.write("#!/system/bin/sh\nexit 0\n".getBytes(StandardCharsets.UTF_8)); }
            f.setExecutable(true, true);
            runs = new ProcessBuilder(f.getPath()).start().waitFor() == 0;
        } catch (java.io.IOException e) { runs = false; }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        finally { f.delete(); }
        return runs;
    }

    /** A file in the workspace, or null when the path is not one. "path" is relative. */
    static File file(Context c, String path) {
        try {
            File work = workDir(c).getCanonicalFile(), f = (path.startsWith("/") ? new File(path) : new File(work, path)).getCanonicalFile();
            return f.getPath().startsWith(work.getPath() + "/") ? f : null;
        } catch (java.io.IOException e) { return null; }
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
        boolean own = canRunOwn(c);
        return "Shell ready: sh, awk, sed, grep, sort, cut, tr, bc, find, tar, unzip, gzip, curl\n"
            + "Python: " + (own && hasPython(c) ? "ready" : own ? "not installed" : "not available, Android does not let apps run downloaded programs. Use awk or bc") + "\n"
            + "Phone storage: " + (Files.access() ? "/sdcard" : "not allowed yet") + "\n"
            + "Workspace files: " + (files.isEmpty() ? "none" : files);
    }

    /** Imports a local arm64 tar/tar.gz/tar.bz2 runtime archive into workspace root (extracting bin/ and lib/). */
    static String importRuntime(Context c, File archive) {
        if (archive == null || !archive.isFile()) return "Archive not found: " + (archive == null ? "null" : archive.getAbsolutePath());
        binDir(c);
        Result r = exec(c, "tar -xf \"" + archive.getAbsolutePath().replace("\"", "\\\"") + "\" -C \"" + root(c).getAbsolutePath() + "\" && chmod 755 \"" + binDir(c).getAbsolutePath() + "\"/* 2>/dev/null || true", 60);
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
            if (hasPython(c)) {
                env.put("PYTHONHOME", root(c).getAbsolutePath());
                env.put("PYTHONPATH", workDir(c).getAbsolutePath());
            }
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
