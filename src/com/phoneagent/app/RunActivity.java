package com.phoneagent.app;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;

/** An invisible screen that starts a conversation or a scheduled task, because Android allows the microphone only from a visible one. */
public class RunActivity extends Activity {
    private boolean started;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        started = b != null;
    }

    @Override protected void onResume() {
        super.onResume();
        if (started) return;
        started = true;
        String task = getIntent().getStringExtra("task");
        if ("run".equals(getIntent().getAction()) && task != null) {
            Starter.run(this, task, null, null);
            finish();
        } else if (!Starter.talk(this, this::finish)) finish();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED || !Starter.talk(this, this::finish)) finish();
    }
}
