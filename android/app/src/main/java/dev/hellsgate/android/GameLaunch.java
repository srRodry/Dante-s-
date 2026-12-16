package dev.hellsgate.android;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/** Snapshot the complete launch request, including when re-launching in a clean process. */
final class GameLaunch {
    private GameLaunch() {}

    static Intent intent(Context context) {
        return intent(context, false);
    }

    /** Use stock settings once, leaving the next regular launch and all stored options untouched. */
    static Intent intent(Context context, boolean reference) {
        SharedPreferences prefs = GamePaths.prefs(context);
        PerformanceProfile profile = reference ? PerformanceProfile.PRESETS[3] : PerformanceProfile.read(prefs);
        // The upstream Vulkan loader caches a single handle with std::call_once.
        // Start in the same process as the launcher on cold boot, like upstream.
        Class<?> target = App.needsFreshRuntime(context) ? FreshGameActivity.class : HellsGateActivity.class;
        return new Intent(context, target)
                .putExtra("arguments", arguments(context, profile, reference))
                .putExtra("audio_backend", audioBackend(prefs,reference))
                .putExtra("reference", reference)
                .putExtra("seed_cache", !reference && !PerformanceProfile.NATIVE_SIZE.equals(profile.size)
                        && prefs.getBoolean("seed_cache", true) && PerformanceProfile.cleanOptions(prefs)
                        && profile.workers.equals("-1") && profile.filter.equals(GamePaths.UPSCALER_OFF))
                .putExtra("profile", profile.title)
                .putExtra("size", profile.size)
                .putExtra("driver", GpuDriver.describe(context))
                .putExtra("profiler", !reference && prefs.getBoolean("profiler", false))
                .putExtra("prefer60", !reference && profile.prefer60(prefs));
    }

    static String audioBackend(SharedPreferences prefs,boolean reference){
        if(reference)return "auto";
        String value=prefs.getString("game_audio_backend","auto");
        return "AAudio".equals(value)||"openslES".equals(value)?value:"auto";
    }
    static String audioQueue(SharedPreferences prefs,boolean reference){
        if(reference)return "32";
        String value=prefs.getString("game_audio_queue","32");
        return "48".equals(value)||"64".equals(value)?value:"32";
    }
    static String[] arguments(Context context) {
        return arguments(context, PerformanceProfile.read(GamePaths.prefs(context)), false);
    }

    private static String[] arguments(Context context, PerformanceProfile profile, boolean reference) {
        SharedPreferences prefs = GamePaths.prefs(context);
        File driver = GpuDriver.library(context);
        boolean classic = !reference && prefs.getBoolean("classic_render_passes", false);
        String key = driver == null ? "system" : "custom-" + driver.length() + "-" + driver.lastModified();
        // Never reuse pipelines written by the experimental Pixel plugin.
        File cache = new File(GamePaths.cache(context),
                (reference ? "reference-088/" : "upstream-088/") + profile.size + "/" + key + (classic ? "-classic" : "-dynamic"));
        cache.mkdirs();
        GamePaths.userData(context).mkdirs();
        File logs = new File(GamePaths.root(context), "logs");
        logs.mkdirs();

        double aspect = reference ? GamePaths.targetAspect(context, GamePaths.ASPECT_AUTO)
                : GamePaths.targetAspect(context);
        // Keep the argument set and order of the upstream 0.8.8-beta Android launcher.
        ArrayList<String> args = new ArrayList<>(Arrays.asList(
                "--game_data_root=" + GamePaths.game(context).getAbsolutePath(),
                "--user_data_root=" + GamePaths.userData(context).getAbsolutePath(),
                "--cache_root=" + cache.getAbsolutePath(),
                "--log_file=" + new File(logs, "dantes_inferno.log").getAbsolutePath(),
                "--gpu_plugin=xenos",
                "--vfetch_oob_trace=false",
                "--vulkan_sparse_shared_memory=false",
                "--protection_shadow=" + (!reference && prefs.getBoolean("protection_shadow", false)),
                "--audio_maxqframes=" + audioQueue(prefs,reference),
                "--video_mode_refresh_rate=" + profile.fps(),
                "--vulkan_dynamic_rendering=" + !classic,
                "--show_fps_overlay=" + (!reference && prefs.getBoolean("show_fps", false)),
                "--gpu_timing=" + (!reference && prefs.getBoolean("gpu_timing", false)),
                "--ultrawide_target_aspect=" + String.format(Locale.ROOT, "%.4f", aspect),
                "--present_effect=" + (reference ? "bilinear" : GamePaths.presentEffect(context)),
                "--present_sgsr_edge_sharpness=" + (reference ? "2.0" : GamePaths.sgsrSharpness(context))));
        if (driver != null) {
            args.add("--vulkan_custom_driver=" + driver.getAbsolutePath());
            String tuDebug = reference ? "" : prefs.getString("tu_debug", "");
            if (!tuDebug.isEmpty()) args.add("--vulkan_custom_driver_tu_debug=" + tuDebug);
        }
        // HD is the game's native mode. Only lower resolutions need the upstream size hook.
        if (!PerformanceProfile.NATIVE_SIZE.equals(profile.size)) args.add("--render_resolution=" + profile.size);
        if (!profile.workers.equals("-1")) args.add("--vulkan_pipeline_creation_threads=" + profile.workers);
        if (!reference && profile.lock30 && prefs.getBoolean("vblank60", false)) args.add("--target_fps=60");
        if (!reference && prefs.getBoolean("batch", false)) args.add("--vulkan_submit_on_primary_buffer_end=false");
        if (!reference && prefs.getBoolean("game_audio_mute",false)) args.add("--audio_mute=true");
        return args.toArray(new String[0]);
    }
}
