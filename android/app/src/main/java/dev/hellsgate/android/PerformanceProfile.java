package dev.hellsgate.android;

import android.content.SharedPreferences;

/** Values passed through to ReXGlue. Profiles are snapshots, not a second source of truth. */
final class PerformanceProfile {
    static final String[] SIZES = {"640x360", "800x450", "960x540", "1280x720", "1120x630"};
    static final String[] WORKERS = {"-1", "1", "2", "3", "4"};
    static final PerformanceProfile[] PRESETS = {
        new PerformanceProfile("Estável", SIZES[2], true, "2", "Bilinear"),
        new PerformanceProfile("Desempenho", SIZES[1], false, "3", "Bilinear"),
        new PerformanceProfile("Qualidade", SIZES[3], true, "3", "SGSR"),
        new PerformanceProfile("Original", SIZES[3], false, "-1", "Bilinear")
    };
    static final PerformanceProfile[] COMPARISON = {
        PRESETS[0],
        new PerformanceProfile("Equilíbrio", SIZES[4], true, "2", "Bilinear"),
        new PerformanceProfile("HD direto", SIZES[3], true, "2", "Bilinear")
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

    static void initialize(SharedPreferences p) {
        if (p.contains("render_size")) return;
        if (p.contains("lock_30fps") || p.contains("upscaler") || p.contains("protection_shadow")
                || p.contains("classic_render_passes")) {
            p.edit().putString("render_size", SIZES[3]).putString("workers", "-1").apply();
        } else {
            PRESETS[0].apply(p);
        }
    }

    void apply(SharedPreferences p) {
        p.edit().putString("render_size", size).putBoolean("lock_30fps", lock30)
                .putString("workers", workers).putString("upscaler", filter)
                .putBoolean("batch", false).putBoolean("vblank60", false).putBoolean("stereo", false)
                .putBoolean("dynamic_720", false).putBoolean("protection_shadow", false).putBoolean("classic_render_passes", false)
                .apply();
    }

    private static String valid(String value, String[] options, String fallback) {
        for (String allowed : options) if (allowed.equals(value)) return allowed;
        return fallback;
    }

    static PerformanceProfile read(SharedPreferences p) {
        String size = valid(p.getString("render_size", ""), SIZES, SIZES[2]);
        String workers = valid(p.getString("workers", ""), WORKERS, "2");
        boolean lock30 = p.getBoolean("lock_30fps", !p.contains("render_size"));
        String filter = valid(p.getString("upscaler", ""), GamePaths.UPSCALER_OPTIONS, "Bilinear");
        if (!p.getBoolean("batch", false) && !p.getBoolean("stereo", false)
                && !(lock30 && p.getBoolean("vblank60", false)) && !p.getBoolean(size.equals("1280x720") ? "dynamic_720" : "classic_render_passes", false) && !p.getBoolean("protection_shadow", false)) {
            for (PerformanceProfile preset : COMPARISON) {
                if (size.equals(preset.size) && lock30 == preset.lock30
                        && workers.equals(preset.workers) && filter.equals(preset.filter)) return preset;
            }
            for (PerformanceProfile preset : PRESETS) {
                if (size.equals(preset.size) && lock30 == preset.lock30
                        && workers.equals(preset.workers) && filter.equals(preset.filter)) return preset;
            }
        }
        return new PerformanceProfile("Personalizado", size, lock30, workers, filter);
    }

    String fps() { return lock30 ? "30" : "60"; }
    String summary() { return size.substring(size.indexOf('x') + 1) + "p   ·   " + fps() + " FPS"; }
}
