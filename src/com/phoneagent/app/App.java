package com.phoneagent.app;

import android.app.Application;

public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Chat.init(this);
    }
}
