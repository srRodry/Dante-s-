package dev.hellsgate.android;

import android.app.Application;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // The launcher doesn't need the native signal handler or a log file.
        if (getProcessName().equals(getPackageName() + ":game")) DiagLog.init(this);
    }
}
