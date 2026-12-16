package dev.hellsgate.android;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/** Snapshot preferences in the launcher, before crossing the process boundary. */
final class GameLaunch {
    private GameLaunch() {}

    static Intent intent(Context context) {
        SharedPreferences prefs = GamePaths.prefs(context);
        PerformanceProfile profile = PerformanceProfile.read(prefs);
        return new Intent(context, HellsGateActivity.class)
                .putExtra("arguments", arguments(context, profile))
                .putExtra("profile", profile.title)
                .putExtra("size", profile.size)
                .putExtra("driver", GpuDriver.describe(context))
                .putExtra("profiler", prefs.getBoolean("profiler", false))
                .putExtra("prefer60", profile.prefer60(prefs));
    }

    static String[] arguments(Context context) {
        return arguments(context, PerformanceProfile.read(GamePaths.prefs(context)));
    }

    private static String[] arguments(Context context, PerformanceProfile profile) {
        SharedPreferences prefs = GamePaths.prefs(context);
        File driver = GpuDriver.library(context);
        boolean classic = prefs.getBoolean("classic_render_passes", false);
        String key = driver == null ? "system" : "custom-" + driver.length() + "-" + driver.lastModified();
        // Never reuse pipelines written by the experimental Pixel plugin.
        File cache = new File(GamePaths.cache(context),
                "upstream-088/" + profile.size + "/" + key + (classic ? "-classic" : "-dynamic"));
        cache.mkdirs();
        GamePaths.userData(context).mkdirs();
        File logs = new File(GamePaths.root(context), "logs");
        logs.mkdirs();

        // Keep the argument set and order of the upstream 0.8.8-beta Android launcher.
        ArrayList<String> args = new ArrayList<>(Arrays.asList(
                "--game_data_root=" + GamePaths.game(context).getAbsolutePath(),
                "--user_data_root=" + GamePaths.userData(context).getAbsolutePath(),
                "--cache_root=" + cache.getAbsolutePath(),
                "--log_file=" + new File(logs, "dantes_inferno.log").getAbsolutePath(),
                "--gpu_plugin=xenos",
                "--vfetch_oob_trace=false",
                "--vulkan_sparse_shared_memory=false",
                "--protection_shadow=" + prefs.getBoolean("protection_shadow", false),
                "--audio_maxqframes=32",
                "--video_mode_refresh_rate=" + profile.fps(),
                "--vulkan_dynamic_rendering=" + !classic,
                "--show_fps_overlay=" + prefs.getBoolean("show_fps", false),
                "--gpu_timing=" + prefs.getBoolean("gpu_timing", false),
                "--ultrawide_target_aspect=" + String.format(Locale.ROOT, "%.4f", GamePaths.targetAspect(context)),
                "--present_effect=" + GamePaths.presentEffect(context),
                "--present_sgsr_edge_sharpness=" + GamePaths.sgsrSharpness(context)));
        if (driver != null) {
            args.add("--vulkan_custom_driver=" + driver.getAbsolutePath());
            String tuDebug = prefs.getString("tu_debug", "");
            if (!tuDebug.isEmpty()) args.add("--vulkan_custom_driver_tu_debug=" + tuDebug);
        }
        // HD is the game's native mode. Only lower resolutions need the upstream size hook.
        if (!PerformanceProfile.NATIVE_SIZE.equals(profile.size)) args.add("--render_resolution=" + profile.size);
        if (!profile.workers.equals("-1")) args.add("--vulkan_pipeline_creation_threads=" + profile.workers);
        if (profile.lock30 && prefs.getBoolean("vblank60", false)) args.add("--target_fps=60");
        if (prefs.getBoolean("batch", false)) args.add("--vulkan_submit_on_primary_buffer_end=false");
        return args.toArray(new String[0]);
    }
}
