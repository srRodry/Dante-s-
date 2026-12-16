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
    static final PerformanceProfile[] COMPARISON = {
        new PerformanceProfile("540p direto", STABLE_SIZE, true, "-1", "Bilinear"),
        new PerformanceProfile("Equilíbrio", SIZES[3], true, "-1", "Bilinear"),
        new PerformanceProfile("HD direto", NATIVE_SIZE, true, "-1", "Bilinear")
    };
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
        SharedPreferences.Editor e = p.edit().putString("render_size", size)
                .putBoolean("lock_30fps", lock30).putString(workerKey(size), workers)
                .putString("upscaler", filter).putBoolean("upstream_native_10", true);
        resetExperiments(e);
        if (this != PRESETS[0]) e.putBoolean(displayKey(), false);
        if (this == PRESETS[3]) {
            // The stock reference must also recover from an old custom aspect or TU_DEBUG.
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
        if (!p.getBoolean("batch", false) && !(lock30 && p.getBoolean("vblank60", false))
                && !p.getBoolean("classic_render_passes", false) && !p.getBoolean("protection_shadow", false)) {
            for (PerformanceProfile preset : COMPARISON) {
                if (size.equals(preset.size) && lock30 == preset.lock30
                        && workers.equals(preset.workers) && filter.equals(preset.filter)) return preset;
            }
            for (PerformanceProfile preset : PRESETS) {
                if (preset == PRESETS[3] && (!GamePaths.ASPECT_AUTO.equals(p.getString("aspect", GamePaths.ASPECT_AUTO))
                        || !p.getString("tu_debug", "").isEmpty() || p.getBoolean("show_fps", false)
                        || p.getBoolean("gpu_timing", false) || p.getBoolean("profiler", false))) continue;
                if (size.equals(preset.size) && lock30 == preset.lock30
                        && workers.equals(preset.workers) && filter.equals(preset.filter)) return preset;
            }
        }
        return new PerformanceProfile("Personalizado", size, lock30, workers, filter);
    }

    String fps() { return lock30 ? "30" : "60"; }
    String summary() { return size.substring(size.indexOf('x') + 1) + "p   ·   " + fps() + " FPS"; }
}
