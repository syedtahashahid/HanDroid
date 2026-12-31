package com.phoneagent.app;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.CancellationSignal;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** An invisible screen for a moment: Android gives the clipboard and the location only to an app the user can see. */
public class PeekActivity extends Activity {
    private static volatile CompletableFuture<Object> waiting;
    private final CancellationSignal stop = new CancellationSignal();
    private boolean asked;

    /** The clipboard's text or picture address as ClipData, or the Location. Null when there is none. */
    static Object get(Context c, String what) throws InterruptedException {
        CompletableFuture<Object> f = new CompletableFuture<>();
        waiting = f;
        c.startActivity(new Intent(c, PeekActivity.class).setAction(what).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        try { return f.get(what.equals("location") ? 15 : 4, TimeUnit.SECONDS); }
        catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) { return null; }
        finally { waiting = null; }
    }

    static boolean mayLocate(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void give(Object o) {
        CompletableFuture<Object> f = waiting;
        if (f != null) f.complete(o);
        finish();
        overridePendingTransition(0, 0);
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (!focus || asked) return;
        asked = true;
        if (waiting == null) { finish(); return; }
        if ("clipboard".equals(getIntent().getAction())) {
            ClipData d = null;
            try { d = getSystemService(ClipboardManager.class).getPrimaryClip(); } catch (RuntimeException e) { /* Treated as empty. */ }
            give(d);
            return;
        }
        LocationManager m = getSystemService(LocationManager.class);
        if (!mayLocate(this) || !m.isLocationEnabled()) { give(null); return; }
        String by = m.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER : LocationManager.GPS_PROVIDER;
        if (android.os.Build.VERSION.SDK_INT >= 31 && m.isProviderEnabled(LocationManager.FUSED_PROVIDER)) by = LocationManager.FUSED_PROVIDER;
        try {
            Location last = m.getLastKnownLocation(by);
            if (last != null && System.currentTimeMillis() - last.getTime() < 120000) { give(last); return; }
            m.getCurrentLocation(by, stop, getMainExecutor(), this::give);
        } catch (SecurityException | IllegalArgumentException e) { give(null); }
    }

    @Override protected void onDestroy() {
        stop.cancel();
        super.onDestroy();
    }

    @Override protected void onCreate(Bundle b) { super.onCreate(b); }
}
