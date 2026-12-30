package com.phoneagent.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Sends a script and its files to the sandbox, and stores what it wrote in the workspace. */
final class PyBox {
    private PyBox() {}

    static final int DEFAULT_S = 60, MAX_S = 240;
    static final long MAX_IN = 60L << 20;
    private static final long MAX_BACK = 100L << 20;
    private static int runs;

    interface Check { void run() throws InterruptedException; }

    static final class Result {
        int status = -1;
        String output = "", problem = "";
        final List<String> files = new ArrayList<>();
    }

    /** "files" maps the names in the script's folder to real files. "check" throws when the user stops the task. */
    static Result run(Context c, String code, Map<String, File> files, int seconds, Check check) throws IOException, InterruptedException {
        Result r = new Result();
        int limit = Math.max(1, Math.min(MAX_S, seconds)) * 1000;
        IBinder[] box = new IBinder[1];
        CountDownLatch bound = new CountDownLatch(1);
        ServiceConnection link = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName n, IBinder b) { box[0] = b; bound.countDown(); }
            @Override public void onServiceDisconnected(ComponentName n) {}
        };
        String name;
        synchronized (PyBox.class) { name = "py" + ++runs; }
        // A name of its own gives every script a new process.
        boolean ok = c.bindIsolatedService(new Intent(c, PyService.class), Context.BIND_AUTO_CREATE, name, Runnable::run, link);
        ParcelFileDescriptor[] in = ParcelFileDescriptor.createPipe(), out = ParcelFileDescriptor.createPipe(), back = ParcelFileDescriptor.createPipe();
        try {
            for (long end = SystemClock.uptimeMillis() + 15000; ok && !bound.await(100, TimeUnit.MILLISECONDS); ) {
                check.run();
                if (SystemClock.uptimeMillis() > end) ok = false;
            }
            if (!ok || box[0] == null) { r.problem = "Android did not start the Python sandbox."; return r; }
            Parcel p = Parcel.obtain();
            try {
                p.writeFileDescriptor(in[0].getFileDescriptor());
                p.writeFileDescriptor(out[1].getFileDescriptor());
                p.writeFileDescriptor(back[1].getFileDescriptor());
                p.writeLong(limit);
                if (!box[0].transact(1, p, null, IBinder.FLAG_ONEWAY)) { r.problem = "The Python sandbox did not answer."; return r; }
            } catch (android.os.RemoteException e) { r.problem = "The Python sandbox ended early."; return r; }
            finally { p.recycle(); }
            in[0].close(); out[1].close(); back[1].close();
            Thread send = new Thread(() -> {
                try (DataOutputStream d = new DataOutputStream(new BufferedOutputStream(new ParcelFileDescriptor.AutoCloseOutputStream(in[1]), 1 << 16))) {
                    text(d, code);
                    for (Map.Entry<String, File> f : files.entrySet()) try (InputStream s = new FileInputStream(f.getValue())) {
                        long n = f.getValue().length();
                        text(d, f.getKey());
                        d.writeLong(n);
                        copy(s, d, n);
                    }
                    d.writeInt(0);
                } catch (IOException | RuntimeException e) { /* The script has ended. */ }
            });
            ByteArrayOutputStream said = new ByteArrayOutputStream();
            Thread read = new Thread(() -> {
                try (InputStream s = new ParcelFileDescriptor.AutoCloseInputStream(out[0])) {
                    byte[] b = new byte[8192];
                    for (int n; (n = s.read(b)) > 0; ) synchronized (said) { if (said.size() < ShellGuard.MAX_OUTPUT_BYTES + 1024) said.write(b, 0, n); }
                } catch (IOException | RuntimeException e) { /* The sandbox has ended. */ }
            });
            Thread keep = new Thread(() -> {
                try (DataInputStream d = new DataInputStream(new java.io.BufferedInputStream(new ParcelFileDescriptor.AutoCloseInputStream(back[0]), 1 << 16))) {
                    int status = d.readInt();
                    store(c, d, r);
                    r.status = status;
                } catch (EOFException e) { /* Ended without a result. */ }
                catch (IOException | RuntimeException e) { r.problem = "The results could not be stored: " + e.getMessage(); }
            });
            long began = SystemClock.uptimeMillis();
            send.start(); read.start(); keep.start();
            while (keep.isAlive()) {
                check.run();
                keep.join(100);
                if (SystemClock.uptimeMillis() - began > limit + 20000) break;
            }
            read.join(1000);
            synchronized (said) { r.output = ShellGuard.trimOutput(said.toString(StandardCharsets.UTF_8)); }
            if (r.status == -1 && r.problem.isEmpty()) r.problem = SystemClock.uptimeMillis() - began >= limit ? "Stopped after " + limit / 1000 + " s. Make the script faster or give it more time."
                : "Python ended suddenly, probably because it ran out of memory.";
            return r;
        } finally {
            try { c.unbindService(link); } catch (IllegalArgumentException e) { /* Never bound. */ }
            for (ParcelFileDescriptor[] pair : new ParcelFileDescriptor[][] {in, out, back}) for (ParcelFileDescriptor f : pair) try { f.close(); } catch (IOException e) { /* Closed before. */ }
        }
    }

    private static void text(DataOutputStream d, String s) throws IOException {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        d.writeInt(b.length);
        d.write(b);
    }

    private static void copy(InputStream in, OutputStream out, long n) throws IOException {
        byte[] b = new byte[1 << 16];
        while (n > 0) {
            int k = in.read(b, 0, (int) Math.min(b.length, n));
            if (k < 0) throw new EOFException();
            out.write(b, 0, k);
            n -= k;
        }
    }

    /** What comes from the sandbox is not trusted: names must stay in the workspace, and sizes are limited. */
    private static void store(Context c, DataInputStream d, Result r) throws IOException {
        long left = MAX_BACK;
        for (int n; (n = d.readInt()) != 0; ) {
            if (n < 0 || n > 1000 || r.files.size() >= 200) throw new IOException("too many files");
            byte[] b = new byte[n];
            d.readFully(b);
            String name = new String(b, StandardCharsets.UTF_8);
            long size = d.readLong();
            if (size < 0 || (left -= size) < 0) throw new IOException("more than 100 MB");
            File f = name.startsWith("/") ? null : WorkspacePack.file(c, name);
            if (f == null || f.isDirectory()) throw new IOException("bad name " + name);
            f.getParentFile().mkdirs();
            File part = File.createTempFile("python", null, c.getCacheDir());
            try {
                try (FileOutputStream o = new FileOutputStream(part)) { copy(d, o, size); }
                if (!part.renameTo(f)) throw new IOException(name);
            } finally { part.delete(); }
            r.files.add(name);
        }
    }
}
