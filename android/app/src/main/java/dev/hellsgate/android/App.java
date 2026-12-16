package dev.hellsgate.android;

import android.app.Application;
import android.content.Context;

/** Native libraries and the selected Vulkan driver live for the lifetime of one process. */
public class App extends Application {
    private boolean runtimeStarted;

    static boolean needsFreshRuntime(Context context) {
        Context app = context.getApplicationContext();
        return app instanceof App && ((App) app).runtimeStarted;
    }

    static void markRuntimeStarted(Context context) {
        Context app = context.getApplicationContext();
        if (app instanceof App) ((App) app).runtimeStarted = true;
    }
}
