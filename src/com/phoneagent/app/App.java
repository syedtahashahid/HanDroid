package com.phoneagent.app;

import android.app.Application;

public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        // The Python sandbox runs in a process that may not open any of the app's files.
        if (!android.os.Process.isIsolated()) Chat.init(this);
    }
}
