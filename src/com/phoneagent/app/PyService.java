package com.phoneagent.app;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Process;

/**
 * Runs one Python script. Android starts this in an isolated process: no internet, no permissions, and no way to open the app's or the user's
 * files. The script only gets what PyBox sends through a pipe. The process ends with the script.
 */
public class PyService extends Service {
    static native int run(String libs, int in, int out, int result);

    private final Binder binder = new Binder() {
        private boolean used;

        @Override protected synchronized boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code != 1 || used || !Process.isIsolated()) return false;
            used = true;
            ParcelFileDescriptor in = data.readFileDescriptor(), out = data.readFileDescriptor(), result = data.readFileDescriptor();
            long limit = data.readLong();
            String libs = getApplicationInfo().nativeLibraryDir;
            // Python's own compiler needs a deep stack.
            new Thread(null, () -> {
                try {
                    System.loadLibrary("pybox");
                    run(libs, in.detachFd(), out.detachFd(), result.detachFd());
                } finally { Process.killProcess(Process.myPid()); }
            }, "python", 64 << 20).start();
            Thread clock = new Thread(() -> {
                try { Thread.sleep(limit); } catch (InterruptedException e) { return; }
                Process.killProcess(Process.myPid());
            });
            clock.setDaemon(true);
            clock.start();
            return true;
        }
    };

    @Override public IBinder onBind(Intent i) { return binder; }

    @Override public boolean onUnbind(Intent i) {
        Process.killProcess(Process.myPid());
        return false;
    }
}
