package dev.hellsgate.android;

import android.content.Intent;
import android.os.Bundle;

import org.libsdl.app.SDLActivity;

/**
 * Hosts the recompiled game. SDLActivity loads libSDL3.so and libmain.so and calls the exported
 * SDL_main, which runs the ReXGlue windowed app with the arguments below.
 */
public class HellsGateActivity extends SDLActivity {
    private boolean monitoring;
    private int peak=Integer.MIN_VALUE;
    private final android.content.BroadcastReceiver battery=new android.content.BroadcastReceiver(){
        public void onReceive(android.content.Context c,Intent data){
            int value=data.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE,Integer.MIN_VALUE);
            if(value>peak){
                peak=value;
                SessionRecord.peak(c,value);
            }
        }
    };
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (!GamePaths.isGameImported(this)) {
            // Nothing to run yet: go back to the launcher instead of starting the runtime.
            startActivity(new Intent(this, LauncherActivity.class));
            finish();
            super.onCreate(savedInstanceState);
            return;
        }
        App.markRuntimeStarted(this);
        SessionReport.rotate(this);
        SessionRecord.start(this, getIntent());
        try {
            registerReceiver(battery,new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            monitoring=true;
        } catch(RuntimeException ignored) {}
        DiagLog.init(getApplicationContext());
        DiagLog.line("PIXEL test=" + SessionRecord.TEST_NUMBER + " host=" + android.app.Application.getProcessName()
                + " pid=" + android.os.Process.myPid() + " stage=before_sdl");
        DiagLog.startSession(getIntent().getBooleanExtra("profiler", false));
        configureAudio();
        super.onCreate(savedInstanceState);
        DiagLog.line("PIXEL stage=sdl_created");
        if (getIntent().getBooleanExtra("prefer60", false)) {
            // A hint only. Never force a different physical panel resolution.
            android.view.Display display = getWindowManager().getDefaultDisplay();
            android.view.Display.Mode current = display.getMode();
            for (android.view.Display.Mode mode : display.getSupportedModes()) {
                if (mode.getPhysicalWidth() == current.getPhysicalWidth()
                        && mode.getPhysicalHeight() == current.getPhysicalHeight()
                        && Math.abs(mode.getRefreshRate() - 60f) < 1f) {
                    android.view.WindowManager.LayoutParams params = getWindow().getAttributes();
                    params.preferredRefreshRate = mode.getRefreshRate();
                    getWindow().setAttributes(params);
                    DiagLog.line("PIXEL preferred display Hz=" + params.preferredRefreshRate);
                    break;
                }
            }
        }
        if (mLayout != null) {
            touchControls = new TouchControlsView(this);
            mLayout.addView(touchControls, new android.widget.RelativeLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
            // Register the virtual pad once SDL is running so the game sees it from the start.
            touchControls.postDelayed(registerPad, 3000);
        }
    }

    private void configureAudio(){
        String backend=getIntent().getStringExtra("audio_backend");
        if(backend==null)backend="auto";
        try{
            // Before SDL initialization; use exact backend names from pinned SDL3.
            if("AAudio".equals(backend)||"openslES".equals(backend))
                android.system.Os.setenv("SDL_AUDIO_DRIVER",backend,true);
            else android.system.Os.unsetenv("SDL_AUDIO_DRIVER");
            DiagLog.line("PIXEL audio requested_backend="+backend);
        }catch(android.system.ErrnoException|RuntimeException ex){
            DiagLog.line("PIXEL audio environment failed="+ex.getClass().getSimpleName());
        }
        try{
            android.media.AudioManager am=getSystemService(android.media.AudioManager.class);
            if(am!=null){
                DiagLog.line("PIXEL audio output_rate="+am.getProperty(android.media.AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
                    +" frames_per_buffer="+am.getProperty(android.media.AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER));
                for(android.media.AudioDeviceInfo device:am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS))
                    DiagLog.line("PIXEL audio output_type="+device.getType()+" rates="+java.util.Arrays.toString(device.getSampleRates())
                        +" channels="+java.util.Arrays.toString(device.getChannelCounts()));
            }
        }catch(RuntimeException ex){DiagLog.line("PIXEL audio output info unavailable");}
    }

    private TouchControlsView touchControls;
    private final Runnable registerPad = TouchControlsView::registerGamepad;

    @Override
    protected void onPause() {
        if (touchControls != null) touchControls.releaseAll();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        DiagLog.line("PIXEL stage=activity_destroy finishing=" + isFinishing());
        if (touchControls != null) touchControls.removeCallbacks(registerPad);
        super.onDestroy();
        TouchControlsView.resetRegistration();
        if(monitoring)unregisterReceiver(battery);
        DiagLog.stopSession();
        if (isFinishing()) SessionRecord.finished(this);
        // Never exit the launcher's process. Only retire a dedicated game process.
        if (isFinishing() && android.app.Application.getProcessName().equals(getPackageName() + ":game")) {
            getMainExecutor().execute(() -> System.exit(0));
        }
    }

    // SDL requests "full user" rotation for a resizable window, which overrides the manifest and
    // let the game window turn portrait. Keep it landscape.
    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    @Override
    protected String[] getArguments() {
        String[] args = getIntent().getStringArrayExtra("arguments");
        if (args == null) args = GameLaunch.arguments(this);
        String size = getIntent().getStringExtra("size");
        if (size == null) size = PerformanceProfile.read(GamePaths.prefs(this)).size;
        DiagLog.line("PIXEL stage=arguments native=upstream-0.8.8-beta requested_size=" + size
                + " native_size=" + PerformanceProfile.NATIVE_SIZE.equals(size));
        DiagLog.line("PIXEL launch: " + getIntent().getStringExtra("profile")
                + " requestedDriver=" + getIntent().getStringExtra("driver"));
        for (String option : args) {
            if (!option.contains("/")) DiagLog.line("PIXEL " + option);
        }
        PipelineCache.prepare(this, getIntent(), args);
        return args;
    }
}
