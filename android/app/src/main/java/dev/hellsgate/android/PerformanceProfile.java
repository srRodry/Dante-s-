package dev.hellsgate.android;

import android.content.SharedPreferences;

/** Values passed through to ReXGlue. Profiles are snapshots, not a second source of truth. */
final class PerformanceProfile {
    static final String STABLE_SIZE = "960x540";
    static final String NATIVE_SIZE = "1280x720";
    static final String[] SIZES = {"640x360", "800x450", STABLE_SIZE, "1120x630", NATIVE_SIZE};
    static final String[] WORKERS = {"-1", "1", "2", "3", "4"};
    static final PerformanceProfile[] PRESETS = {
        new PerformanceProfile("Estável", STABLE_SIZE, true, "2", "Bilinear"),
        new PerformanceProfile("Desempenho", SIZES[1], false, "-1", "Bilinear"),
        new PerformanceProfile("Qualidade", NATIVE_SIZE, true, "-1", "SGSR"),
        new PerformanceProfile("Original", NATIVE_SIZE, false, "-1", "Bilinear")
    };
    static final PerformanceProfile EDGE=new PerformanceProfile("Edge 30 Ultra",STABLE_SIZE,true,"2","SGSR");
    static final PerformanceProfile EXP=new PerformanceProfile("Experimental",STABLE_SIZE,false,"-1","Bilinear");
    static boolean quick(android.content.Context c,int index){
        SharedPreferences p=GamePaths.prefs(c);
        if(index==2){
            java.io.File lib=GpuDriver.installed(c);
            if(lib==null)return false;
            String id=(lib.getName()+" "+GpuDriver.name(c)).toLowerCase(java.util.Locale.ROOT);
            if(!id.contains("turnip")&&!id.contains("freedreno"))return false;
        }
        (index==0?EDGE:index==1?PRESETS[2]:EXP).apply(p,true);
        return true;
    }
    static final PerformanceProfile[] COMPARISON = comparisons(true);
    static final PerformanceProfile[] COMPARISON_60 = comparisons(false);

    private static PerformanceProfile[] comparisons(boolean lock30) {
        PerformanceProfile[] choices = new PerformanceProfile[SIZES.length];
        for (int i = 0; i < SIZES.length; ++i) {
            String size = SIZES[i];
            String title = size.equals(NATIVE_SIZE) ? "HD direto" : size.equals("1120x630") ? "Equilíbrio" : "Direto";
            choices[i] = new PerformanceProfile(title, size, lock30, "-1", "Bilinear");
            if (!lock30 && size.equals(NATIVE_SIZE)) choices[i] = PRESETS[3];
            if (!lock30 && size.equals(PRESETS[1].size)) choices[i] = PRESETS[1];
        }
        return choices;
    }

    final String title, size, workers, filter;
    final boolean lock30;

    private PerformanceProfile(String title, String size, boolean lock30, String workers, String filter) {
        this.title = title;
        this.size = size;
        this.lock30 = lock30;
        this.workers = workers;
        this.filter = filter;
    }

    static String workerKey(String size) { return "workers_" + size; }

    String displayKey() { return this == PRESETS[0] ? "prefer60" : "prefer60_" + size; }

    boolean prefer60(SharedPreferences p) {
        return lock30 && p.getBoolean(displayKey(), this == PRESETS[0]);
    }

    static void initialize(SharedPreferences p) {
        if (!p.contains("render_size")) {
            if (p.contains("lock_30fps") || p.contains("upscaler") || p.contains("protection_shadow")
                    || p.contains("classic_render_passes")) {
                p.edit().putString("render_size", NATIVE_SIZE).apply();
            } else {
                PRESETS[0].apply(p);
            }
        }
        // The old global worker count may have come from another resolution. Only
        // migrate it for a previously active 540p profile. Keep the user's driver.
        if (!p.getBoolean("upstream_native_10", false)) {
            SharedPreferences.Editor e = p.edit().putBoolean("upstream_native_10", true);
            if (STABLE_SIZE.equals(p.getString("render_size", ""))) {
                e.putString(workerKey(STABLE_SIZE), valid(p.getString("workers", ""), WORKERS, "2"));
            } else {
                resetExperiments(e);
            }
            e.apply();
        }
    }

    private static void resetExperiments(SharedPreferences.Editor e) {
        e.putBoolean("batch", false).putBoolean("vblank60", false)
                .putBoolean("protection_shadow", false).putBoolean("classic_render_passes", false);
    }

    void apply(SharedPreferences p) {
        apply(p, this == PRESETS[3]);
    }

    void applyComparison(SharedPreferences p) {
        apply(p, true);
    }

    private void apply(SharedPreferences p, boolean cleanVideo) {
        SharedPreferences.Editor e = p.edit().putString("render_size", size)
                .putBoolean("lock_30fps", lock30).putString(workerKey(size), workers)
                .putString("upscaler", filter).putBoolean("upstream_native_10", true);
        resetExperiments(e);
        if(this==EDGE)e.putBoolean("system_driver",true);
        if(this==EXP)e.putBoolean("system_driver",false).putBoolean("classic_render_passes",true);
        if (this != PRESETS[0]) e.putBoolean(displayKey(), false);
        if (cleanVideo) {
            // A controlled resolution change must not inherit aspect, debug or profiling overrides.
            e.putString("aspect", GamePaths.ASPECT_AUTO).putString("tu_debug", "")
                    .putString("sgsr_sharpness", GamePaths.SHARPNESS_DEFAULT)
                    .putBoolean("show_fps", false).putBoolean("gpu_timing", false)
                    .putBoolean("profiler", false);
        }
        e.apply();
    }

    private static String valid(String value, String[] options, String fallback) {
        for (String allowed : options) if (allowed.equals(value)) return allowed;
        return fallback;
    }

    static PerformanceProfile read(SharedPreferences p) {
        String size = valid(p.getString("render_size", ""), SIZES, STABLE_SIZE);
        String workers = valid(p.getString(workerKey(size), ""), WORKERS, size.equals(STABLE_SIZE) ? "2" : "-1");
        boolean lock30 = p.getBoolean("lock_30fps", !p.contains("render_size"));
        String filter = valid(p.getString("upscaler", ""), GamePaths.UPSCALER_OPTIONS, "Bilinear");
        if(size.equals(STABLE_SIZE)&&!p.getBoolean("batch",false)&&!p.getBoolean("protection_shadow",false)){
            if(lock30&&workers.equals("2")&&filter.equals("SGSR")&&p.getBoolean("system_driver",false)&&cleanOptions(p))return EDGE;
            if(!lock30&&workers.equals("-1")&&filter.equals("Bilinear")&&!p.getBoolean("system_driver",false)
                    &&p.getBoolean("classic_render_passes",false)&&p.contains("gpu_driver_library"))return EXP;
        }
        if (!p.getBoolean("batch", false) && !(lock30 && p.getBoolean("vblank60", false))
                && !p.getBoolean("classic_render_passes", false) && !p.getBoolean("protection_shadow", false)) {
            if (cleanOptions(p) && workers.equals("-1") && filter.equals("Bilinear")) {
                for (PerformanceProfile preset : lock30 ? COMPARISON : COMPARISON_60) {
                    if (size.equals(preset.size) && !preset.prefer60(p)) return preset;
                }
            }
            for (PerformanceProfile preset : PRESETS) {
                if (preset == PRESETS[3] && !cleanOptions(p)) continue;
                if (size.equals(preset.size) && lock30 == preset.lock30
                        && workers.equals(preset.workers) && filter.equals(preset.filter)) return preset;
            }
        }
        return new PerformanceProfile("Personalizado", size, lock30, workers, filter);
    }

    static boolean cleanOptions(SharedPreferences p) {
        return GamePaths.ASPECT_AUTO.equals(p.getString("aspect", GamePaths.ASPECT_AUTO))
                && p.getString("tu_debug", "").isEmpty() && !p.getBoolean("show_fps", false)
                && !p.getBoolean("gpu_timing", false) && !p.getBoolean("profiler", false)
                && !p.getBoolean("batch", false) && !p.getBoolean("protection_shadow", false)
                && !p.getBoolean("classic_render_passes", false) && !p.getBoolean("vblank60", false)
                && GamePaths.SHARPNESS_DEFAULT.equals(p.getString("sgsr_sharpness", GamePaths.SHARPNESS_DEFAULT));
    }

    String fps() { return lock30 ? "30" : "60"; }
    String summary() { return size.substring(size.indexOf('x') + 1) + "p   ·   " + fps() + " FPS"; }
}
